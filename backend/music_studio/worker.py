import atexit
from concurrent.futures import ThreadPoolExecutor
import json
import os
import shutil
import subprocess
import sys
import threading
import time
import uuid

try:
    import psutil
except ImportError:
    psutil = None
from django.conf import settings
from django.db import close_old_connections, connections, transaction

from .audio_engine import (
    AudioValidationError,
    JobCancelledError,
    analyze_audio,
    get_music_studio_root,
    safe_join_studio_root,
)
from .models import MusicStudioJob

# Lightweight librosa analysis can run up to 2 concurrent jobs;
# Heavyweight Demucs inference is serialized (1 by default) to cap Peak RSS (~2.4 GB).
_ANALYSIS_EXECUTOR = ThreadPoolExecutor(
    max_workers=max(1, int(os.environ.get('MUSIC_STUDIO_ANALYSIS_WORKERS', 2)))
)
_SEPARATION_EXECUTOR = ThreadPoolExecutor(
    max_workers=max(1, int(os.environ.get('MUSIC_STUDIO_MAX_CONCURRENT_SEPARATIONS', 1)))
)
_EXECUTOR = _SEPARATION_EXECUTOR

MAX_ACTIVE_JOBS_PER_USER = max(1, int(os.environ.get('MUSIC_STUDIO_MAX_ACTIVE_JOBS', 3)))
MAX_GLOBAL_QUEUED_JOBS = max(1, int(os.environ.get('MUSIC_STUDIO_MAX_GLOBAL_QUEUED_JOBS', 6)))

IN_FLIGHT_STATUSES = [
    MusicStudioJob.STATUS_QUEUED,
    MusicStudioJob.STATUS_ANALYZING,
    MusicStudioJob.STATUS_SEPARATING_VOCALS,
    MusicStudioJob.STATUS_SEPARATING_INSTRUMENTAL,
]

# Maps str(job_id) -> {'proc': Popen, 'create_time': float, 'user_id': int, 'temp_dir': str}
_PROCESS_REGISTRY = {}
_REGISTRY_LOCK = threading.Lock()


def _ensure_fresh_db_connection():
    close_old_connections()
    for conn in connections.all(initialized_only=True):
        if conn.connection is not None and getattr(conn.connection, 'closed', 0):
            conn.close()


def _is_cancelled(job_id) -> bool:
    close_old_connections()
    row = MusicStudioJob.objects.filter(id=job_id).values('cancel_requested', 'status').first()
    if not row:
        return True
    return bool(row['cancel_requested']) or row['status'] == MusicStudioJob.STATUS_CANCELLED


def _update_progress(job_id, progress: int, message: str, status: str = None):
    close_old_connections()
    updates = {'progress': progress, 'stage_message': message[:255]}
    if status:
        updates['status'] = status
    MusicStudioJob.objects.filter(
        id=job_id,
        cancel_requested=False,
    ).exclude(
        status__in=[
            MusicStudioJob.STATUS_CANCELLED,
            MusicStudioJob.STATUS_COMPLETED,
            MusicStudioJob.STATUS_FAILED,
        ]
    ).update(**updates)


def _terminate_process_tree(proc: subprocess.Popen, expected_create_time: float):
    """Terminates a child process and all its descendants safely, guarding against PID reuse."""
    pid = proc.pid
    if not pid or proc.poll() is not None:
        return
    if psutil is None:
        if os.name == 'nt':
            subprocess.run(['taskkill', '/F', '/T', '/PID', str(pid)], capture_output=True, timeout=5)
        else:
            try:
                proc.kill()
            except Exception:
                pass
        return
    try:
        p = psutil.Process(pid)
        if abs(p.create_time() - expected_create_time) > 2.0:
            # PID was reused by an unrelated process; do not touch it.
            return
        children = p.children(recursive=True)
        for child in children:
            try:
                child.kill()
            except psutil.NoSuchProcess:
                pass
        p.kill()
        psutil.wait_procs([p] + children, timeout=5.0)
    except psutil.NoSuchProcess:
        pass
    except Exception:
        if os.name == 'nt' and proc.poll() is None:
            subprocess.run(
                ['taskkill', '/F', '/T', '/PID', str(pid)],
                capture_output=True,
                timeout=5,
            )
    try:
        proc.wait(timeout=3)
    except Exception:
        pass


def cancel_job(job_id, user_id: int = None) -> bool:
    """
    Immediately terminates any active separation subprocess for `job_id`
    (verified by `user_id` and process create_time) and removes temp directories.
    Returns True if a subprocess was terminated.
    """
    key = str(job_id)
    entry = None
    with _REGISTRY_LOCK:
        entry = _PROCESS_REGISTRY.get(key)
        if entry and user_id is not None and entry['user_id'] != user_id:
            return False

    if not entry:
        return False

    _terminate_process_tree(entry['proc'], entry['create_time'])
    temp_dir = entry.get('temp_dir')
    if temp_dir:
        shutil.rmtree(temp_dir, ignore_errors=True)
    return True


def terminate_all_active_subprocesses():
    with _REGISTRY_LOCK:
        entries = list(_PROCESS_REGISTRY.values())
        _PROCESS_REGISTRY.clear()
    for entry in entries:
        _terminate_process_tree(entry['proc'], entry['create_time'])
        temp_dir = entry.get('temp_dir')
        if temp_dir:
            shutil.rmtree(temp_dir, ignore_errors=True)


atexit.register(terminate_all_active_subprocesses)


def get_active_job_counts(user_id: int = None) -> tuple[int, int]:
    """Returns (global_active_count, user_active_count)."""
    close_old_connections()
    global_count = MusicStudioJob.objects.filter(status__in=IN_FLIGHT_STATUSES).count()
    user_count = 0
    if user_id is not None:
        user_count = MusicStudioJob.objects.filter(
            user_id=user_id,
            status__in=IN_FLIGHT_STATUSES,
        ).count()
    return global_count, user_count


def _run_separation_subprocess(
    job_id,
    user_id: int,
    orig_abs: str,
    job_dir: str,
    extract_vocals: bool,
    extract_instrumental: bool,
) -> dict:
    temp_dir = os.path.join(job_dir, f'_tmp_sep_{uuid.uuid4().hex[:10]}')
    os.makedirs(temp_dir, exist_ok=True)
    backend_dir = os.path.abspath(os.path.join(os.path.dirname(__file__), '..'))

    cmd = [
        sys.executable,
        '-m',
        'music_studio.separation_runner',
        '--input',
        orig_abs,
        '--output-dir',
        temp_dir,
    ]
    if extract_vocals:
        cmd.append('--extract-vocals')
    if extract_instrumental:
        cmd.append('--extract-instrumental')

    creationflags = 0
    if os.name == 'nt':
        creationflags = getattr(subprocess, 'CREATE_NEW_PROCESS_GROUP', 0)

    proc = subprocess.Popen(
        cmd,
        cwd=backend_dir,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
        bufsize=1,
        creationflags=creationflags,
    )
    try:
        create_time = psutil.Process(proc.pid).create_time() if psutil is not None else time.time()
    except Exception:
        create_time = time.time()

    key = str(job_id)
    with _REGISTRY_LOCK:
        _PROCESS_REGISTRY[key] = {
            'proc': proc,
            'create_time': create_time,
            'user_id': user_id,
            'temp_dir': temp_dir,
        }

    stop_watcher = threading.Event()

    def _cancel_watcher():
        try:
            while not stop_watcher.wait(0.15):
                if proc.poll() is not None:
                    return
                if _is_cancelled(job_id):
                    _terminate_process_tree(proc, create_time)
                    return
        finally:
            connections.close_all()

    watcher = threading.Thread(target=_cancel_watcher, daemon=True)
    watcher.start()

    sep_result = None
    error_payload = None
    try:
        if _is_cancelled(job_id):
            _terminate_process_tree(proc, create_time)
            raise JobCancelledError('Cancelled by user')

        if proc.stdout is not None:
            for raw_line in proc.stdout:
                line = raw_line.strip()
                if not line:
                    continue
                try:
                    msg = json.loads(line)
                except ValueError:
                    continue
                msg_type = msg.get('type')
                if msg_type == 'progress':
                    if _is_cancelled(job_id):
                        _terminate_process_tree(proc, create_time)
                        raise JobCancelledError('Cancelled by user')
                    _update_progress(job_id, int(msg.get('progress', 50)), str(msg.get('message', '')))
                elif msg_type == 'result':
                    sep_result = msg.get('result') or {}
                elif msg_type == 'cancelled':
                    raise JobCancelledError(msg.get('message') or 'Cancelled by user')
                elif msg_type == 'error':
                    error_payload = msg

        rc = proc.wait(timeout=10)
        if _is_cancelled(job_id):
            raise JobCancelledError('Cancelled by user')

        if error_payload is not None:
            if error_payload.get('kind') == 'validation':
                raise AudioValidationError(error_payload.get('message') or 'Validation failed')
            raise RuntimeError(error_payload.get('message') or 'Separation subprocess failed')

        if rc != 0 or sep_result is None:
            stderr_tail = ''
            if proc.stderr is not None:
                stderr_tail = (proc.stderr.read() or '').strip()[-400:]
            raise RuntimeError(f'Separation process exited with code {rc}: {stderr_tail}')

        # Atomically promote completed stems from temp_dir to job_dir only if still not cancelled
        if _is_cancelled(job_id):
            raise JobCancelledError('Cancelled before output storage')

        if extract_vocals and sep_result.get('vocals_path'):
            src_v = sep_result['vocals_path']
            dst_v = os.path.join(job_dir, 'vocals.mp3')
            if os.path.isfile(src_v):
                os.replace(src_v, dst_v)
                sep_result['vocals_path'] = dst_v
        if extract_instrumental and sep_result.get('instrumental_path'):
            src_i = sep_result['instrumental_path']
            dst_i = os.path.join(job_dir, 'instrumental.mp3')
            if os.path.isfile(src_i):
                os.replace(src_i, dst_i)
                sep_result['instrumental_path'] = dst_i

        return sep_result
    finally:
        stop_watcher.set()
        watcher.join(timeout=1.0)
        with _REGISTRY_LOCK:
            _PROCESS_REGISTRY.pop(key, None)
        if proc.poll() is None:
            _terminate_process_tree(proc, create_time)
        shutil.rmtree(temp_dir, ignore_errors=True)


def _run_analysis_task(job_id, run_analysis: bool, extract_vocals: bool, extract_instrumental: bool):
    close_old_connections()
    try:
        if _is_cancelled(job_id):
            MusicStudioJob.objects.filter(id=job_id).update(
                status=MusicStudioJob.STATUS_CANCELLED,
                stage_message='Cancelled by user',
            )
            return

        job = MusicStudioJob.objects.get(id=job_id)
        studio_root = get_music_studio_root(settings.MEDIA_ROOT)
        orig_abs = safe_join_studio_root(studio_root, job.original_path)

        if run_analysis or not job.detected_key:
            _update_progress(job_id, 15, 'Analyzing musical key, BPM & waveform...', MusicStudioJob.STATUS_ANALYZING)
            analysis = analyze_audio(orig_abs, cancel_cb=lambda: _is_cancelled(job_id))
            if _is_cancelled(job_id):
                raise JobCancelledError('Cancelled after analysis')

            MusicStudioJob.objects.filter(
                id=job_id,
                cancel_requested=False,
            ).exclude(status=MusicStudioJob.STATUS_CANCELLED).update(
                duration_sec=analysis['duration_sec'],
                sample_rate=analysis['sample_rate'],
                channels=analysis['channels'],
                detected_key=analysis['detected_key'],
                root_note=analysis['root_note'],
                scale_type=analysis['scale_type'],
                key_confidence=analysis['key_confidence'],
                key_status=analysis['key_status'],
                key_notes=analysis['key_notes'],
                bpm=analysis['bpm'],
                bpm_confidence=analysis['bpm_confidence'],
                time_signature=analysis['time_signature'],
                chord_progression=analysis['chord_progression'],
                waveform_peaks=analysis['waveform_peaks'],
                analysis_duration_ms=analysis['analysis_duration_ms'],
                peak_memory_mb=analysis['peak_memory_mb'],
                progress=30 if (extract_vocals or extract_instrumental) else 100,
            )

        if extract_vocals or extract_instrumental:
            if _is_cancelled(job_id):
                raise JobCancelledError('Cancelled before separation queue')
            _update_progress(
                job_id,
                32,
                'Queued for Demucs stem separation...',
                MusicStudioJob.STATUS_QUEUED,
            )
            sep_fut = _SEPARATION_EXECUTOR.submit(_run_separation_task, job_id, extract_vocals, extract_instrumental)
            _track_future(sep_fut)
        else:
            _ensure_fresh_db_connection()
            if _is_cancelled(job_id):
                raise JobCancelledError('Cancelled before completion')
            MusicStudioJob.objects.filter(
                id=job_id,
                cancel_requested=False,
            ).exclude(status=MusicStudioJob.STATUS_CANCELLED).update(
                status=MusicStudioJob.STATUS_COMPLETED,
                progress=100,
                stage_message='Analysis complete',
                error_message='',
            )
    except JobCancelledError:
        MusicStudioJob.objects.filter(id=job_id).update(
            status=MusicStudioJob.STATUS_CANCELLED,
            stage_message='Cancelled by user',
        )
    except AudioValidationError as exc:
        MusicStudioJob.objects.filter(id=job_id).exclude(status=MusicStudioJob.STATUS_CANCELLED).update(
            status=MusicStudioJob.STATUS_FAILED,
            stage_message='Audio validation failed',
            error_message=str(exc),
        )
    except Exception as exc:
        MusicStudioJob.objects.filter(id=job_id).exclude(status=MusicStudioJob.STATUS_CANCELLED).update(
            status=MusicStudioJob.STATUS_FAILED,
            stage_message='Processing failed',
            error_message=str(exc)[:500],
        )
    finally:
        connections.close_all()


def _run_separation_task(job_id, extract_vocals: bool, extract_instrumental: bool):
    close_old_connections()
    try:
        if _is_cancelled(job_id):
            MusicStudioJob.objects.filter(id=job_id).update(
                status=MusicStudioJob.STATUS_CANCELLED,
                stage_message='Cancelled by user',
            )
            return

        job = MusicStudioJob.objects.get(id=job_id)
        studio_root = get_music_studio_root(settings.MEDIA_ROOT)
        orig_abs = safe_join_studio_root(studio_root, job.original_path)
        job_dir = os.path.dirname(orig_abs)

        sep_status = (
            MusicStudioJob.STATUS_SEPARATING_VOCALS
            if extract_vocals
            else MusicStudioJob.STATUS_SEPARATING_INSTRUMENTAL
        )
        _update_progress(job_id, 35, 'Preparing Demucs source separation...', sep_status)

        sep_res = _run_separation_subprocess(
            job_id=job_id,
            user_id=job.user_id,
            orig_abs=orig_abs,
            job_dir=job_dir,
            extract_vocals=extract_vocals,
            extract_instrumental=extract_instrumental,
        )

        _ensure_fresh_db_connection()
        with transaction.atomic():
            locked_job = MusicStudioJob.objects.select_for_update().get(id=job_id)
            if locked_job.cancel_requested or locked_job.status == MusicStudioJob.STATUS_CANCELLED:
                raise JobCancelledError('Cancelled before committing results')

            if extract_vocals and sep_res.get('vocals_path'):
                locked_job.vocals_path = os.path.relpath(sep_res['vocals_path'], studio_root)
                locked_job.vocals_size_bytes = sep_res['vocals_size_bytes']
                locked_job.vocals_ready = True
            if extract_instrumental and sep_res.get('instrumental_path'):
                locked_job.instrumental_path = os.path.relpath(sep_res['instrumental_path'], studio_root)
                locked_job.instrumental_size_bytes = sep_res['instrumental_size_bytes']
                locked_job.instrumental_ready = True
            locked_job.separation_duration_ms = sep_res['separation_duration_ms']
            locked_job.peak_memory_mb = max(locked_job.peak_memory_mb, sep_res['peak_memory_mb'])
            locked_job.status = MusicStudioJob.STATUS_COMPLETED
            locked_job.progress = 100
            locked_job.stage_message = 'Completed'
            locked_job.error_message = ''
            locked_job.save()
    except JobCancelledError:
        MusicStudioJob.objects.filter(id=job_id).update(
            status=MusicStudioJob.STATUS_CANCELLED,
            stage_message='Cancelled by user',
        )
    except AudioValidationError as exc:
        MusicStudioJob.objects.filter(id=job_id).exclude(status=MusicStudioJob.STATUS_CANCELLED).update(
            status=MusicStudioJob.STATUS_FAILED,
            stage_message='Audio validation failed',
            error_message=str(exc),
        )
    except Exception as exc:
        MusicStudioJob.objects.filter(id=job_id).exclude(status=MusicStudioJob.STATUS_CANCELLED).update(
            status=MusicStudioJob.STATUS_FAILED,
            stage_message='Processing failed',
            error_message=str(exc)[:500],
        )
    finally:
        connections.close_all()


_ACTIVE_FUTURES = set()
_ACTIVE_FUTURES_LOCK = threading.Lock()


def _track_future(fut):
    with _ACTIVE_FUTURES_LOCK:
        _ACTIVE_FUTURES.add(fut)
    fut.add_done_callback(lambda f: _untrack_future(f))


def _untrack_future(fut):
    with _ACTIVE_FUTURES_LOCK:
        _ACTIVE_FUTURES.discard(fut)


def wait_for_active_jobs_idle(timeout_sec: float = 15.0) -> None:
    deadline = time.time() + timeout_sec
    while time.time() < deadline:
        with _ACTIVE_FUTURES_LOCK:
            pending = [f for f in _ACTIVE_FUTURES if not f.done()]
        if not pending:
            break
        time.sleep(0.05)


def drain_workers_and_close_connections(timeout_sec: float = 15.0) -> None:
    """Wait for active worker tasks and ensure all thread-local DB connections are closed."""
    wait_for_active_jobs_idle(timeout_sec=timeout_sec)

    def _close_on_all_threads(pool, n_workers: int):
        if n_workers <= 1:
            try:
                pool.submit(connections.close_all).result(timeout=5.0)
            except Exception:
                pass
            return
        barrier = threading.Barrier(n_workers, timeout=2.0)

        def _worker_close():
            try:
                barrier.wait()
            except Exception:
                pass
            connections.close_all()

        futs = [pool.submit(_worker_close) for _ in range(n_workers)]
        for fut in futs:
            try:
                fut.result(timeout=5.0)
            except Exception:
                pass

    _close_on_all_threads(_ANALYSIS_EXECUTOR, max(1, int(os.environ.get('MUSIC_STUDIO_ANALYSIS_WORKERS', 2))))
    _close_on_all_threads(_SEPARATION_EXECUTOR, max(1, int(os.environ.get('MUSIC_STUDIO_MAX_CONCURRENT_SEPARATIONS', 1))))
    connections.close_all()


def submit_job(job_id, run_analysis: bool = True, extract_vocals: bool = False, extract_instrumental: bool = False):
    if run_analysis:
        fut = _ANALYSIS_EXECUTOR.submit(_run_analysis_task, job_id, True, extract_vocals, extract_instrumental)
    elif extract_vocals or extract_instrumental:
        fut = _SEPARATION_EXECUTOR.submit(_run_separation_task, job_id, extract_vocals, extract_instrumental)
    else:
        fut = _ANALYSIS_EXECUTOR.submit(_run_analysis_task, job_id, False, False, False)
    _track_future(fut)


_RECOVERED_ONCE = False


def recover_interrupted_jobs_once() -> int:
    global _RECOVERED_ONCE
    if _RECOVERED_ONCE:
        return 0
    _RECOVERED_ONCE = True
    return recover_interrupted_jobs()


def recover_interrupted_jobs() -> int:
    """
    Marks any jobs left in an active processing state after a backend/worker
    restart as failed so they never remain stuck or falsely report success.
    """
    close_old_connections()
    return MusicStudioJob.objects.filter(status__in=IN_FLIGHT_STATUSES).update(
        status=MusicStudioJob.STATUS_FAILED,
        stage_message='Interrupted by server restart',
        error_message='Processing was interrupted when the local server restarted. Tap Retry to resume.',
    )
