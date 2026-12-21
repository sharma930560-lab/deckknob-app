from __future__ import annotations

import gc
import hashlib
import os
import shutil
import subprocess
import tempfile
import threading
import time
from typing import Callable, Optional

try:
    import imageio_ffmpeg
except ImportError:
    imageio_ffmpeg = None

try:
    import librosa
except ImportError:
    librosa = None

try:
    import numpy as np
except ImportError:
    np = None

try:
    import psutil
except ImportError:
    psutil = None

try:
    import soundfile as sf
except ImportError:
    sf = None

try:
    import torch
    from demucs.apply import apply_model
    from demucs.pretrained import get_model
except ImportError:
    torch = None
    apply_model = None
    get_model = None


def is_analysis_available() -> bool:
    return all(mod is not None for mod in (imageio_ffmpeg, librosa, np, sf))


def is_separation_available() -> bool:
    return is_analysis_available() and all(mod is not None for mod in (torch, apply_model, get_model))


class AudioEngineUnavailableError(RuntimeError):
    pass

MAX_FILE_SIZE_BYTES = int(os.environ.get('MUSIC_STUDIO_MAX_SIZE_BYTES', 50 * 1024 * 1024))
MAX_DURATION_SEC = float(os.environ.get('MUSIC_STUDIO_MAX_DURATION_SEC', 600.0))
SUPPORTED_EXTENSIONS = {'.mp3', '.wav', '.m4a', '.aac', '.flac', '.ogg'}
SUPPORTED_MIME_PREFIXES = (
    'audio/',
    'application/ogg',
    'application/octet-stream',  # validated via actual ffmpeg decode
)

PITCH_NAMES = ['C', 'C#', 'D', 'D#', 'E', 'F', 'F#', 'G', 'G#', 'A', 'A#', 'B']

# Krumhansl-Schmuckler key profiles
_KRUMHANSL_MAJOR = np.array([6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88]) if np is not None else [6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88]
_KRUMHANSL_MINOR = np.array([6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17]) if np is not None else [6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17]

_DEMUCS_MODEL = None
_DEMUCS_LOCK = threading.Lock()


class AudioValidationError(ValueError):
    pass


class JobCancelledError(RuntimeError):
    pass


def get_music_studio_root(base_media_root: str) -> str:
    root = os.path.abspath(os.path.join(base_media_root, 'music_studio_private'))
    os.makedirs(root, exist_ok=True)
    return root


def safe_join_studio_root(studio_root: str, relative_path: str) -> str:
    abs_root = os.path.abspath(studio_root)
    candidate = os.path.abspath(os.path.join(abs_root, relative_path))
    if os.path.commonpath([abs_root, candidate]) != abs_root:
        raise PermissionError('Invalid path traversal attempt')
    return candidate


def _get_ffmpeg_exe() -> str:
    if imageio_ffmpeg is None:
        raise AudioEngineUnavailableError('Audio processing engine (ffmpeg) is not installed on this server.')
    return imageio_ffmpeg.get_ffmpeg_exe()


EXPECTED_HTDEMUCS_SHA256 = '8726e21a993978c7ba086d3872e7608d7d5bfca646ca4aca459ffda844faa8b4'
MIN_FREE_DISK_BYTES = 200 * 1024 * 1024


def _verify_cached_htdemucs_if_present():
    hub_dir = torch.hub.get_dir()
    ckpt = os.path.join(hub_dir, 'checkpoints', '955717e8-8726e21a.th')
    if os.path.isfile(ckpt):
        h = hashlib.sha256()
        with open(ckpt, 'rb') as f:
            for chunk in iter(lambda: f.read(1024 * 1024), b''):
                h.update(chunk)
        digest = h.hexdigest().lower()
        if digest != EXPECTED_HTDEMUCS_SHA256:
            raise AudioValidationError(
                'Cached Demucs model checkpoint failed SHA-256 verification. Remove corrupted cache and retry.'
            )


def _get_demucs_model():
    global _DEMUCS_MODEL
    if _DEMUCS_MODEL is None:
        with _DEMUCS_LOCK:
            if _DEMUCS_MODEL is None:
                _verify_cached_htdemucs_if_present()
                hub_dir = torch.hub.get_dir()
                ckpt = os.path.join(hub_dir, 'checkpoints', '955717e8-8726e21a.th')
                hf_cache = os.path.join(os.path.expanduser('~'), '.cache', 'huggingface', 'hub', 'models--adefossez--HTDemucs')
                prev_offline = os.environ.get('HF_HUB_OFFLINE')
                if os.path.isfile(ckpt) and os.path.isdir(hf_cache):
                    os.environ['HF_HUB_OFFLINE'] = '1'
                try:
                    model = get_model('htdemucs')
                    model.eval()
                    _DEMUCS_MODEL = model
                except AudioValidationError:
                    raise
                except Exception as exc:
                    raise AudioValidationError(
                        f'Demucs model unavailable (requires ~80 MB cached weights; offline if not yet downloaded): {exc}'
                    ) from exc
                finally:
                    if prev_offline is None:
                        os.environ.pop('HF_HUB_OFFLINE', None)
                    else:
                        os.environ['HF_HUB_OFFLINE'] = prev_offline
    return _DEMUCS_MODEL


def validate_and_probe_audio(file_path: str) -> dict:
    """
    Validates that the file is a real, non-corrupted audio file by decoding
    a header/stream via FFmpeg and checking duration & sample rate.
    """
    if not os.path.isfile(file_path):
        raise AudioValidationError('Audio file not found')

    size_bytes = os.path.getsize(file_path)
    if size_bytes <= 0 or size_bytes > MAX_FILE_SIZE_BYTES:
        raise AudioValidationError(
            f'File size must be between 1 byte and {MAX_FILE_SIZE_BYTES // (1024 * 1024)} MB'
        )

    ffmpeg = _get_ffmpeg_exe()
    with tempfile.TemporaryDirectory() as tmpdir:
        probe_wav = os.path.join(tmpdir, 'probe.wav')
        cmd = [
            ffmpeg,
            '-v', 'error',
            '-y',
            '-i', file_path,
            '-vn',
            '-acodec', 'pcm_s16le',
            probe_wav,
        ]
        proc = subprocess.run(cmd, capture_output=True, text=True, timeout=60)
        if proc.returncode != 0 or not os.path.exists(probe_wav) or os.path.getsize(probe_wav) < 44:
            err_tail = (proc.stderr or '').strip()[:240]
            raise AudioValidationError(f'Corrupted or unsupported audio stream: {err_tail or "decode failed"}')

        try:
            info = sf.info(probe_wav)
        except Exception as exc:
            raise AudioValidationError(f'Invalid audio container: {exc}') from exc

        if info.duration <= 0.2:
            raise AudioValidationError('Audio track is too short (< 0.2s) or silent')
        if info.duration > MAX_DURATION_SEC:
            raise AudioValidationError(f'Audio duration ({info.duration:.1f}s) exceeds {MAX_DURATION_SEC:.0f}s limit')

        return {
            'duration_sec': float(info.duration),
            'sample_rate': int(info.samplerate),
            'channels': int(info.channels),
        }


def _correlate_key_profiles(chroma_mean: np.ndarray):
    c_norm = (chroma_mean - np.mean(chroma_mean)) / (np.std(chroma_mean) + 1e-9)
    candidates = []
    for root_idx in range(12):
        maj_prof = np.roll(_KRUMHANSL_MAJOR, root_idx)
        maj_norm = (maj_prof - np.mean(maj_prof)) / (np.std(maj_prof) + 1e-9)
        maj_corr = float(np.dot(c_norm, maj_norm) / 12.0)
        candidates.append((maj_corr, PITCH_NAMES[root_idx], 'Major'))

        min_prof = np.roll(_KRUMHANSL_MINOR, root_idx)
        min_norm = (min_prof - np.mean(min_prof)) / (np.std(min_prof) + 1e-9)
        min_corr = float(np.dot(c_norm, min_norm) / 12.0)
        candidates.append((min_corr, PITCH_NAMES[root_idx], 'Minor'))

    candidates.sort(key=lambda item: item[0], reverse=True)
    return candidates


def _detect_chords(chroma_sync: np.ndarray) -> list:
    if chroma_sync.shape[1] == 0:
        return []
    triad_templates = []
    for root in range(12):
        maj = np.zeros(12)
        maj[[root, (root + 4) % 12, (root + 7) % 12]] = 1.0
        triad_templates.append((PITCH_NAMES[root], maj / np.linalg.norm(maj)))

        min_t = np.zeros(12)
        min_t[[root, (root + 3) % 12, (root + 7) % 12]] = 1.0
        triad_templates.append((f'{PITCH_NAMES[root]}m', min_t / np.linalg.norm(min_t)))

    chords = []
    for col in chroma_sync.T:
        norm = np.linalg.norm(col)
        if norm < 1e-6:
            continue
        v = col / norm
        best_label = ''
        best_score = -1.0
        for label, tpl in triad_templates:
            score = float(np.dot(v, tpl))
            if score > best_score:
                best_score = score
                best_label = label
        if best_score > 0.55 and (not chords or chords[-1] != best_label):
            chords.append(best_label)
            if len(chords) >= 8:
                break
    return chords


def analyze_audio(file_path: str, cancel_cb: Optional[Callable[[], bool]] = None) -> dict:
    """
    Performs real signal analysis using FFmpeg + librosa:
    - Key & Scale via Krumhansl-Schmuckler correlation on HPSS harmonic chroma_cqt
    - Key-change / mixed tonal ambiguity check (half-1 vs half-2)
    - BPM via percussive beat_track + onset strength
    - Time signature heuristic (3/4 vs 4/4)
    - Beat-synchronous chord progression
    - 80-bin normalized RMS waveform peaks
    """
    t0 = time.time()
    proc = psutil.Process(os.getpid())
    probe = validate_and_probe_audio(file_path)

    if cancel_cb and cancel_cb():
        raise JobCancelledError('Cancelled before analysis')

    ffmpeg = _get_ffmpeg_exe()
    with tempfile.TemporaryDirectory() as tmpdir:
        mono_wav = os.path.join(tmpdir, 'analysis_22k.wav')
        subprocess.run(
            [ffmpeg, '-v', 'error', '-y', '-i', file_path, '-vn', '-ac', '1', '-ar', '22050', mono_wav],
            check=True,
            capture_output=True,
            timeout=60,
        )
        y, sr = librosa.load(mono_wav, sr=22050, mono=True)

    if cancel_cb and cancel_cb():
        raise JobCancelledError('Cancelled during analysis')

    if len(y) < sr // 4 or float(np.max(np.abs(y))) < 1e-5:
        raise AudioValidationError('Audio signal is effectively silent')

    # Harmonic-percussive separation so drums do not distort tonal chroma
    y_harm, y_perc = librosa.effects.hpss(y)
    chroma = librosa.feature.chroma_cqt(y=y_harm, sr=sr)
    chroma_mean = np.mean(chroma, axis=1)

    candidates = _correlate_key_profiles(chroma_mean)
    best_corr, best_root, best_scale = candidates[0]
    second_corr = candidates[1][0]
    margin = max(0.0, best_corr - second_corr)

    # Check first half vs second half for key changes / mixed tonal content
    mid_frame = chroma.shape[1] // 2
    key_change_detected = False
    if mid_frame > 10:
        c1 = _correlate_key_profiles(np.mean(chroma[:, :mid_frame], axis=1))[0]
        c2 = _correlate_key_profiles(np.mean(chroma[:, mid_frame:], axis=1))[0]
        if (c1[1], c1[2]) != (c2[1], c2[2]) and c1[0] > 0.45 and c2[0] > 0.45:
            key_change_detected = True

    confidence = float(np.clip(0.5 * max(0.0, best_corr) + 2.2 * margin, 0.0, 0.99))
    if best_corr < 0.35 or np.std(chroma_mean) < 0.02:
        key_status = 'unavailable'
        key_notes = 'Signal lacks clear harmonic pitch center (atonal or percussive). Estimated only.'
    elif key_change_detected:
        key_status = 'mixed_tonal'
        key_notes = 'Estimated key; possible key change or mixed tonal sections detected across track.'
    elif confidence < 0.48:
        key_status = 'low_confidence'
        key_notes = f'Low-confidence signal estimate (runner-up: {candidates[1][1]} {candidates[1][2]}).'
    else:
        key_status = 'verified_estimate'
        key_notes = 'Estimated via Krumhansl-Schmuckler chroma_cqt correlation (not verified studio metadata).'

    # Tempo & beats
    onset_env = librosa.onset.onset_strength(y=y_perc, sr=sr)
    tempo, beat_frames = librosa.beat.beat_track(onset_envelope=onset_env, sr=sr)
    bpm_val = float(np.atleast_1d(tempo)[0]) if np.size(tempo) > 0 else 0.0
    bpm_conf = float(np.clip(np.max(onset_env) / (np.mean(onset_env) + 1e-6) / 8.0, 0.0, 0.99)) if len(onset_env) > 0 else 0.0

    # Time signature heuristic (4/4 vs 3/4) from beat-synchronous accent autocorrelation
    time_sig = 'Uncertain'
    if len(beat_frames) >= 12:
        beat_strengths = onset_env[np.clip(beat_frames, 0, len(onset_env) - 1)]
        b_norm = beat_strengths - np.mean(beat_strengths)
        if np.std(b_norm) > 1e-5 and len(b_norm) >= 12:
            corr3 = float(np.mean(b_norm[:-3] * b_norm[3:]) / (np.var(b_norm) + 1e-9))
            corr4 = float(np.mean(b_norm[:-4] * b_norm[4:]) / (np.var(b_norm) + 1e-9))
            if corr4 > 0.20 and corr4 >= corr3 + 0.05:
                time_sig = '4/4'
            elif corr3 > 0.20 and corr3 > corr4 + 0.05:
                time_sig = '3/4'
            elif bpm_val > 0:
                time_sig = '4/4 (est.)'

    # Beat-synchronous chord progression
    if len(beat_frames) >= 2:
        chroma_sync = librosa.util.sync(chroma, beat_frames, aggregate=np.median)
    else:
        chroma_sync = chroma[:, :: max(1, chroma.shape[1] // 16)]
    chords = _detect_chords(chroma_sync)

    # 80-bin RMS waveform peaks
    bins = 80
    chunk_len = max(1, len(y) // bins)
    peaks = []
    for i in range(bins):
        seg = y[i * chunk_len : (i + 1) * chunk_len]
        rms = float(np.sqrt(np.mean(seg ** 2))) if len(seg) > 0 else 0.0
        peaks.append(rms)
    max_peak = max(peaks) if peaks else 1.0
    if max_peak > 1e-6:
        peaks = [round(min(1.0, p / max_peak), 3) for p in peaks]
    else:
        peaks = [0.0] * bins

    rss_mb = round(proc.memory_info().rss / (1024 * 1024), 1)
    elapsed_ms = int((time.time() - t0) * 1000)

    return {
        'duration_sec': probe['duration_sec'],
        'sample_rate': probe['sample_rate'],
        'channels': probe['channels'],
        'detected_key': f'{best_root} {best_scale}' if key_status != 'unavailable' else 'Uncertain',
        'root_note': best_root if key_status != 'unavailable' else '',
        'scale_type': best_scale if key_status != 'unavailable' else 'Uncertain',
        'key_confidence': round(confidence, 3),
        'key_status': key_status,
        'key_notes': key_notes,
        'bpm': round(bpm_val, 1),
        'bpm_confidence': round(bpm_conf, 3),
        'time_signature': time_sig,
        'chord_progression': chords,
        'waveform_peaks': peaks,
        'analysis_duration_ms': elapsed_ms,
        'peak_memory_mb': rss_mb,
    }


def separate_audio(
    file_path: str,
    output_dir: str,
    extract_vocals: bool,
    extract_instrumental: bool,
    progress_cb: Optional[Callable[[int, str], None]] = None,
    cancel_cb: Optional[Callable[[], bool]] = None,
) -> dict:
    """
    Runs genuine Hybrid Transformer Demucs (htdemucs, MIT License) CPU separation.
    Produces independent Vocals-only and/or Instrumental-only (drums+bass+other) MP3 files.
    """
    t0 = time.time()
    proc = psutil.Process(os.getpid())
    os.makedirs(output_dir, exist_ok=True)
    if shutil.disk_usage(output_dir).free < MIN_FREE_DISK_BYTES:
        raise AudioValidationError('Insufficient disk space (< 200 MB free) for stem separation')
    ffmpeg = _get_ffmpeg_exe()

    if cancel_cb and cancel_cb():
        raise JobCancelledError('Cancelled before separation')

    if progress_cb:
        progress_cb(35, 'Decoding audio for Demucs separation...')

    model = _get_demucs_model()
    target_sr = model.samplerate  # 44100 Hz

    with tempfile.TemporaryDirectory() as tmpdir:
        decoded_wav = os.path.join(tmpdir, 'mix_44k.wav')
        subprocess.run(
            [ffmpeg, '-v', 'error', '-y', '-i', file_path, '-vn', '-ac', '2', '-ar', str(target_sr), decoded_wav],
            check=True,
            capture_output=True,
            timeout=90,
        )
        audio_np, _ = sf.read(decoded_wav, dtype='float32', always_2d=True)
        # (samples, channels) -> (1, channels, samples)
        mix_tensor = torch.from_numpy(audio_np.T).unsqueeze(0)

        if cancel_cb and cancel_cb():
            raise JobCancelledError('Cancelled before neural inference')

        if progress_cb:
            progress_cb(55, 'Separating stems with Demucs (htdemucs)...')

        with torch.no_grad():
            stems = apply_model(model, mix_tensor, shifts=1, split=True, overlap=0.25, progress=False)

        if cancel_cb and cancel_cb():
            raise JobCancelledError('Cancelled after neural inference')

        # stems shape: (1, num_sources, 2, samples)
        sources = list(model.sources)  # ['drums', 'bass', 'other', 'vocals']
        vocals_idx = sources.index('vocals')
        stems_np = stems[0].cpu().numpy()
        del stems, mix_tensor, audio_np
        gc.collect()

        result = {
            'vocals_path': '',
            'vocals_size_bytes': 0,
            'instrumental_path': '',
            'instrumental_size_bytes': 0,
        }

        if extract_vocals:
            if progress_cb:
                progress_cb(80, 'Encoding Vocals Only track...')
            vocals_audio = np.clip(stems_np[vocals_idx].T, -1.0, 1.0)
            vocals_wav = os.path.join(tmpdir, 'vocals.wav')
            sf.write(vocals_wav, vocals_audio, target_sr)
            vocals_mp3 = os.path.join(output_dir, 'vocals.mp3')
            subprocess.run(
                [ffmpeg, '-v', 'error', '-y', '-i', vocals_wav, '-b:a', '320k', vocals_mp3],
                check=True,
                capture_output=True,
                timeout=90,
            )
            result['vocals_path'] = vocals_mp3
            result['vocals_size_bytes'] = os.path.getsize(vocals_mp3)

        if extract_instrumental:
            if progress_cb:
                progress_cb(90, 'Encoding Instrumental Only track...')
            inst_indices = [i for i, name in enumerate(sources) if name != 'vocals']
            inst_audio = np.sum(stems_np[inst_indices], axis=0).T
            inst_audio = np.clip(inst_audio, -1.0, 1.0)
            inst_wav = os.path.join(tmpdir, 'instrumental.wav')
            sf.write(inst_wav, inst_audio, target_sr)
            inst_mp3 = os.path.join(output_dir, 'instrumental.mp3')
            subprocess.run(
                [ffmpeg, '-v', 'error', '-y', '-i', inst_wav, '-b:a', '320k', inst_mp3],
                check=True,
                capture_output=True,
                timeout=90,
            )
            result['instrumental_path'] = inst_mp3
            result['instrumental_size_bytes'] = os.path.getsize(inst_mp3)

    result['separation_duration_ms'] = int((time.time() - t0) * 1000)
    result['peak_memory_mb'] = round(proc.memory_info().rss / (1024 * 1024), 1)
    return result
