import hashlib
import json
import os
import subprocess
import tempfile
import time

import imageio_ffmpeg
import numpy as np
import soundfile as sf
from django.contrib.auth import get_user_model
from django.core.files.uploadedfile import SimpleUploadedFile
from django.db import connections
from django.test import TransactionTestCase, override_settings
from rest_framework.test import APIClient

from .audio_engine import (
    _verify_cached_htdemucs_if_present,
    analyze_audio,
    get_music_studio_root,
    safe_join_studio_root,
    validate_and_probe_audio,
)
from .models import MusicStudioJob
from .worker import _EXECUTOR, recover_interrupted_jobs, recover_interrupted_jobs_once


def _generate_test_audio(path: str, fmt: str = 'mp3', duration_sec: float = 4.0):
    sr = 44100
    t = np.linspace(0, duration_sec, int(sr * duration_sec), endpoint=False)
    # C Major triad + 120 BPM drum pulse + 440Hz vocal vibrato
    inst = 0.25 * (
        np.sin(2 * np.pi * 261.63 * t)
        + np.sin(2 * np.pi * 329.63 * t)
        + np.sin(2 * np.pi * 392.00 * t)
    )
    for beat_t in np.arange(0, duration_sec, 0.5):
        idx = int(beat_t * sr)
        if idx + 800 < len(t):
            inst[idx : idx + 800] += 0.5 * np.exp(-np.linspace(0, 8, 800)) * np.sin(
                2 * np.pi * 100 * np.linspace(0, 0.02, 800)
            )
    vocals = 0.30 * np.sin(2 * np.pi * (440.0 + 4.0 * np.sin(2 * np.pi * 5 * t)) * t)
    mix = np.stack([inst + vocals, inst + vocals], axis=1).astype(np.float32)

    with tempfile.TemporaryDirectory() as tmp:
        wav_tmp = os.path.join(tmp, 'src.wav')
        sf.write(wav_tmp, mix, sr)
        if fmt == 'wav':
            with open(wav_tmp, 'rb') as src, open(path, 'wb') as dst:
                dst.write(src.read())
        else:
            ffmpeg = imageio_ffmpeg.get_ffmpeg_exe()
            subprocess.run(
                [ffmpeg, '-y', '-i', wav_tmp, '-b:a', '192k', path],
                check=True,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
            )


class MusicStudioEndToEndTests(TransactionTestCase):
    def setUp(self):
        recover_interrupted_jobs_once()
        self.client = APIClient()
        User = get_user_model()
        self.user_a = User.objects.create_user(
            username='studio_user_a',
            email='a@deckknob.test',
            password='TestPassword123!',
        )
        self.user_b = User.objects.create_user(
            username='studio_user_b',
            email='b@deckknob.test',
            password='TestPassword123!',
        )
        self.temp_media = tempfile.TemporaryDirectory()
        self.override = override_settings(MEDIA_ROOT=self.temp_media.name)
        self.override.enable()

    def tearDown(self):
        from .worker import drain_workers_and_close_connections
        drain_workers_and_close_connections(timeout_sec=15.0)
        self.override.disable()
        self.temp_media.cleanup()

    def _poll_job(self, job_id: str, timeout_sec: float = 120.0):
        deadline = time.time() + timeout_sec
        last_data = None
        while time.time() < deadline:
            resp = self.client.get(f'/api/music-studio/jobs/{job_id}/')
            self.assertEqual(resp.status_code, 200)
            data = resp.json()
            last_data = data
            if data['status'] in ('completed', 'failed', 'cancelled'):
                return data
            time.sleep(0.5)
        self.fail(f'Job {job_id} did not finish within {timeout_sec}s. Last state: {last_data}')

    def test_unauthenticated_rejected(self):
        resp = self.client.get('/api/music-studio/jobs/')
        self.assertEqual(resp.status_code, 401)

    def test_rejects_unsupported_and_corrupted_files(self):
        self.client.force_authenticate(user=self.user_a)

        bad_ext = SimpleUploadedFile('notes.txt', b'hello world', content_type='text/plain')
        r1 = self.client.post('/api/music-studio/jobs/', {'audio': bad_ext}, format='multipart')
        self.assertEqual(r1.status_code, 400)

        corrupt_mp3 = SimpleUploadedFile('corrupt.mp3', b'not_real_mp3_bytes_12345', content_type='audio/mpeg')
        r2 = self.client.post('/api/music-studio/jobs/', {'audio': corrupt_mp3}, format='multipart')
        self.assertEqual(r2.status_code, 400)

    def test_full_mp3_analysis_vocal_and_instrumental_separation_and_ownership(self):
        self.client.force_authenticate(user=self.user_a)

        with tempfile.TemporaryDirectory() as tmp:
            mp3_path = os.path.join(tmp, 'c_major_120.mp3')
            _generate_test_audio(mp3_path, fmt='mp3', duration_sec=4.0)
            with open(mp3_path, 'rb') as f:
                mp3_bytes = f.read()

        upload = SimpleUploadedFile('c_major_120.mp3', mp3_bytes, content_type='audio/mpeg')
        create_resp = self.client.post('/api/music-studio/jobs/', {'audio': upload}, format='multipart')
        self.assertEqual(create_resp.status_code, 201)
        job_id = create_resp.json()['id']

        # Deduplication check on identical re-upload
        dup_upload = SimpleUploadedFile('c_major_120.mp3', mp3_bytes, content_type='audio/mpeg')
        dup_resp = self.client.post('/api/music-studio/jobs/', {'audio': dup_upload}, format='multipart')
        self.assertEqual(dup_resp.status_code, 200)
        self.assertTrue(dup_resp.json().get('deduplicated'))

        analyzed = self._poll_job(job_id)
        self.assertEqual(analyzed['status'], 'completed', f"Job failed: {analyzed}")
        self.assertGreater(analyzed['duration_sec'], 3.5)
        self.assertEqual(len(analyzed['waveform_peaks']), 80)
        self.assertTrue(bool(analyzed['detected_key']))
        self.assertGreater(analyzed['bpm'], 0.0)

        # Option A: Extract Vocals
        v_resp = self.client.post(f'/api/music-studio/jobs/{job_id}/separate/', {'mode': 'vocals'}, format='json')
        self.assertIn(v_resp.status_code, (200, 202))
        v_done = self._poll_job(job_id)
        self.assertEqual(v_done['status'], 'completed')
        self.assertTrue(v_done['vocals_ready'])
        self.assertGreater(v_done['vocals_size_bytes'], 1000)

        # Option B: Extract Instrumental
        i_resp = self.client.post(f'/api/music-studio/jobs/{job_id}/separate/', {'mode': 'instrumental'}, format='json')
        self.assertIn(i_resp.status_code, (200, 202))
        i_done = self._poll_job(job_id)
        self.assertEqual(i_done['status'], 'completed')
        self.assertTrue(i_done['instrumental_ready'])
        self.assertGreater(i_done['instrumental_size_bytes'], 1000)

        # Stream original, vocals, and instrumental with Range support
        for stem in ('original', 'vocals', 'instrumental'):
            stream_resp = self.client.get(
                f'/api/music-studio/jobs/{job_id}/stream/{stem}/',
                HTTP_RANGE='bytes=0-511',
            )
            self.assertEqual(stream_resp.status_code, 206)
            body = b''.join(stream_resp.streaming_content)
            stream_resp.close()
            self.assertEqual(len(body), 512)

        # Ownership isolation: User B cannot access User A's job or audio
        self.client.force_authenticate(user=self.user_b)
        self.assertEqual(self.client.get(f'/api/music-studio/jobs/{job_id}/').status_code, 404)
        self.assertEqual(self.client.get(f'/api/music-studio/jobs/{job_id}/stream/vocals/').status_code, 404)
        self.assertEqual(self.client.post(f'/api/music-studio/jobs/{job_id}/separate/', {'mode': 'vocals'}).status_code, 404)
        self.assertEqual(self.client.delete(f'/api/music-studio/jobs/{job_id}/').status_code, 404)

        # User A deletes job and files are cleaned up
        self.client.force_authenticate(user=self.user_a)
        del_resp = self.client.delete(f'/api/music-studio/jobs/{job_id}/')
        self.assertEqual(del_resp.status_code, 200)
        self.assertFalse(MusicStudioJob.objects.filter(id=job_id).exists())

    def test_multiformat_validation_and_key_bpm_accuracy_and_stem_independence(self):
        ffmpeg = imageio_ffmpeg.get_ffmpeg_exe()
        with tempfile.TemporaryDirectory() as tmp:
            # 1. Verify MP3, WAV, M4A, FLAC, OGG all pass real FFmpeg validation
            wav_src = os.path.join(tmp, 'src.wav')
            _generate_test_audio(wav_src, fmt='wav', duration_sec=4.0)
            self.assertGreater(validate_and_probe_audio(wav_src)['duration_sec'], 3.5)

            for ext, extra_args in [
                ('mp3', ['-b:a', '192k']),
                ('m4a', ['-c:a', 'aac', '-b:a', '160k']),
                ('flac', ['-c:a', 'flac']),
                ('ogg', ['-c:a', 'libvorbis', '-q:a', '4']),
            ]:
                out_p = os.path.join(tmp, f'test.{ext}')
                subprocess.run(
                    [ffmpeg, '-y', '-i', wav_src, *extra_args, out_p],
                    check=True,
                    stdout=subprocess.DEVNULL,
                    stderr=subprocess.DEVNULL,
                )
                probe = validate_and_probe_audio(out_p)
                self.assertGreater(probe['duration_sec'], 3.5, f'Failed format {ext}')

            # 2. Key & Scale Accuracy across known fixtures (A Minor 128 BPM, F# Minor 140 BPM, Mixed, Atonal)
            sr = 22050
            dur = 6.0
            t = np.linspace(0, dur, int(sr * dur), endpoint=False)

            def write_triad_track(fname, freqs, bpm_target):
                sig = sum(0.25 * np.sin(2 * np.pi * f * t) for f in freqs)
                step = 60.0 / bpm_target
                for bt in np.arange(0, dur, step):
                    idx = int(bt * sr)
                    if idx + 400 < len(t):
                        sig[idx : idx + 400] += 0.5 * np.exp(-np.linspace(0, 8, 400)) * np.sin(
                            2 * np.pi * 90 * np.linspace(0, 0.02, 400)
                        )
                p = os.path.join(tmp, fname)
                sf.write(p, sig.astype(np.float32), sr)
                return analyze_audio(p)

            am_res = write_triad_track('a_minor_128.wav', [220.0, 261.63, 329.63], 128.0)
            self.assertEqual(am_res['detected_key'], 'A Minor')
            self.assertAlmostEqual(am_res['bpm'], 128.0, delta=6.0)

            fsm_res = write_triad_track('fsharp_minor_140.wav', [185.0, 220.0, 277.18], 140.0)
            self.assertEqual(fsm_res['detected_key'], 'F# Minor')
            self.assertAlmostEqual(fsm_res['bpm'], 140.0, delta=6.0)

            # Mixed tonal (C Major first 3s -> F# Minor last 3s)
            half = len(t) // 2
            mixed = np.zeros_like(t)
            mixed[:half] = sum(0.25 * np.sin(2 * np.pi * f * t[:half]) for f in [261.63, 329.63, 392.0])
            mixed[half:] = sum(0.25 * np.sin(2 * np.pi * f * t[half:]) for f in [185.0, 220.0, 277.18])
            mixed_p = os.path.join(tmp, 'mixed_tonal.wav')
            sf.write(mixed_p, mixed.astype(np.float32), sr)
            mixed_res = analyze_audio(mixed_p)
            self.assertIn(mixed_res['key_status'], ('mixed_tonal', 'low_confidence', 'unavailable'))

            # Atonal white noise -> unavailable / uncertain
            rng = np.random.default_rng(42)
            noise_p = os.path.join(tmp, 'atonal_noise.wav')
            sf.write(noise_p, (0.2 * rng.standard_normal(len(t))).astype(np.float32), sr)
            noise_res = analyze_audio(noise_p)
            self.assertIn(noise_res['key_status'], ('unavailable', 'low_confidence', 'mixed_tonal'))

    def test_security_path_traversal_model_checksum_and_worker_recovery(self):
        # 1. Path traversal blocked
        with self.assertRaises(PermissionError):
            safe_join_studio_root(self.temp_media.name, '../../etc/passwd')

        # 2. Cached Demucs SHA-256 verification succeeds cleanly
        _verify_cached_htdemucs_if_present()

        # 3. Worker restart recovery marks stale in-flight job as failed (never stuck or completed)
        stale_job = MusicStudioJob.objects.create(
            user=self.user_a,
            file_name='stale_track.mp3',
            file_size_bytes=1024,
            content_sha256='abc123',
            status=MusicStudioJob.STATUS_ANALYZING,
            progress=40,
            original_path='1/stale/original.mp3',
        )
        recovered = recover_interrupted_jobs()
        self.assertGreaterEqual(recovered, 1)
        stale_job.refresh_from_db()
        self.assertEqual(stale_job.status, MusicStudioJob.STATUS_FAILED)
        self.assertIn('restarted', stale_job.error_message.lower())

        # 4. API responses do not leak local filesystem paths
        self.client.force_authenticate(user=self.user_a)
        detail = self.client.get(f'/api/music-studio/jobs/{stale_job.id}/')
        self.assertEqual(detail.status_code, 200)
        raw_json = json.dumps(detail.json())
        self.assertNotIn('music_studio_private', raw_json)
        self.assertNotIn('D:\\', raw_json)

    def test_genuine_subprocess_cancellation_and_cleanup(self):
        import psutil
        from .worker import _PROCESS_REGISTRY, _REGISTRY_LOCK

        self.client.force_authenticate(user=self.user_a)
        with tempfile.TemporaryDirectory() as tmp:
            mp3_path = os.path.join(tmp, 'cancel_test_20s.mp3')
            _generate_test_audio(mp3_path, fmt='mp3', duration_sec=20.0)
            with open(mp3_path, 'rb') as f:
                mp3_bytes = f.read()

        up_resp = self.client.post(
            '/api/music-studio/jobs/',
            {
                'audio': SimpleUploadedFile('cancel_test_20s.mp3', mp3_bytes, content_type='audio/mpeg'),
                'action_mode': 'vocals',
            },
            format='multipart',
        )
        self.assertEqual(up_resp.status_code, 201)
        job_id = up_resp.json()['id']

        # Wait until the Demucs separation subprocess actually appears in _PROCESS_REGISTRY
        deadline = time.time() + 30.0
        child_pid = None
        while time.time() < deadline:
            with _REGISTRY_LOCK:
                entry = _PROCESS_REGISTRY.get(str(job_id))
                if entry is not None:
                    child_pid = entry['proc'].pid
                    break
            time.sleep(0.1)

        self.assertIsNotNone(child_pid, 'Expected active Demucs separation subprocess PID')
        self.assertTrue(psutil.pid_exists(child_pid))

        # Cross-user cancel must be rejected
        self.client.force_authenticate(user=self.user_b)
        forbidden_cancel = self.client.post(f'/api/music-studio/jobs/{job_id}/cancel/')
        self.assertEqual(forbidden_cancel.status_code, 404)
        self.assertTrue(psutil.pid_exists(child_pid))

        # Owner cancels during active Demucs inference
        self.client.force_authenticate(user=self.user_a)
        t_cancel = time.time()
        c_resp = self.client.post(f'/api/music-studio/jobs/{job_id}/cancel/')
        cancel_latency_ms = int((time.time() - t_cancel) * 1000)
        self.assertEqual(c_resp.status_code, 200)
        self.assertEqual(c_resp.json()['status'], 'cancelled')
        print(f'[CANCEL_TEST] subprocess_pid={child_pid} cancel_latency_ms={cancel_latency_ms}')

        # Subprocess must actually be dead and registry empty
        time.sleep(0.3)
        self.assertFalse(psutil.pid_exists(child_pid), 'Orphaned Demucs subprocess survived cancel')
        with _REGISTRY_LOCK:
            self.assertNotIn(str(job_id), _PROCESS_REGISTRY)

        # Duplicate cancel must be idempotent
        c_resp2 = self.client.post(f'/api/music-studio/jobs/{job_id}/cancel/')
        self.assertEqual(c_resp2.status_code, 200)
        self.assertEqual(c_resp2.json()['status'], 'cancelled')

        # Original intact, no partial stems, no _tmp_sep_ directories left behind
        job = MusicStudioJob.objects.get(id=job_id)
        self.assertFalse(job.vocals_ready)
        self.assertFalse(job.instrumental_ready)
        studio_root = get_music_studio_root(self.temp_media.name)
        orig_abs = safe_join_studio_root(studio_root, job.original_path)
        self.assertTrue(os.path.isfile(orig_abs))
        job_dir = os.path.dirname(orig_abs)
        leftover_tmps = [d for d in os.listdir(job_dir) if d.startswith('_tmp_sep_')]
        self.assertEqual(leftover_tmps, [])

    def test_cancel_after_completion_does_not_overwrite_and_queue_limits_enforced(self):
        done_job = MusicStudioJob.objects.create(
            user=self.user_a,
            file_name='done.mp3',
            file_size_bytes=512,
            content_sha256='donehash',
            status=MusicStudioJob.STATUS_COMPLETED,
            progress=100,
            original_path='1/done/original.mp3',
        )
        self.client.force_authenticate(user=self.user_a)
        res = self.client.post(f'/api/music-studio/jobs/{done_job.id}/cancel/')
        self.assertEqual(res.status_code, 200)
        self.assertEqual(res.json()['status'], 'completed')
        done_job.refresh_from_db()
        self.assertEqual(done_job.status, MusicStudioJob.STATUS_COMPLETED)

        # Per-user limit (MAX_ACTIVE_JOBS_PER_USER = 3)
        from .worker import MAX_ACTIVE_JOBS_PER_USER, MAX_GLOBAL_QUEUED_JOBS
        for idx in range(MAX_ACTIVE_JOBS_PER_USER):
            MusicStudioJob.objects.create(
                user=self.user_a,
                file_name=f'u_active_{idx}.mp3',
                file_size_bytes=512,
                content_sha256=f'uhash_{idx}',
                status=MusicStudioJob.STATUS_QUEUED,
                original_path=f'1/u_{idx}/original.mp3',
            )
        with tempfile.TemporaryDirectory() as tmp:
            mp3_path = os.path.join(tmp, 'limit.mp3')
            _generate_test_audio(mp3_path, fmt='mp3', duration_sec=2.0)
            with open(mp3_path, 'rb') as f:
                mp3_bytes = f.read()

        r_user_cap = self.client.post(
            '/api/music-studio/jobs/',
            {'audio': SimpleUploadedFile('limit.mp3', mp3_bytes, content_type='audio/mpeg')},
            format='multipart',
        )
        self.assertEqual(r_user_cap.status_code, 429)
        self.assertTrue(r_user_cap.json().get('retryable'))

        # Global limit (MAX_GLOBAL_QUEUED_JOBS = 6) across multiple users
        remaining = MAX_GLOBAL_QUEUED_JOBS - MAX_ACTIVE_JOBS_PER_USER
        for idx in range(remaining):
            MusicStudioJob.objects.create(
                user=self.user_b,
                file_name=f'g_active_{idx}.mp3',
                file_size_bytes=512,
                content_sha256=f'ghash_{idx}',
                status=MusicStudioJob.STATUS_SEPARATING_VOCALS,
                original_path=f'2/g_{idx}/original.mp3',
            )
        self.client.force_authenticate(user=self.user_b)
        r_global_cap = self.client.post(
            '/api/music-studio/jobs/',
            {'audio': SimpleUploadedFile('limit_global.mp3', mp3_bytes, content_type='audio/mpeg')},
            format='multipart',
        )
        self.assertEqual(r_global_cap.status_code, 503)
        self.assertEqual(r_global_cap.headers.get('Retry-After'), '10')
        self.assertTrue(r_global_cap.json().get('retryable'))
