import hashlib
import mimetypes
import os
import re
import shutil
import uuid

from django.conf import settings
from django.http import FileResponse, Http404, StreamingHttpResponse
from django.shortcuts import get_object_or_404
from rest_framework import status
from rest_framework.parsers import JSONParser, MultiPartParser
from rest_framework.permissions import IsAuthenticated
from rest_framework.response import Response
from rest_framework.views import APIView

from .audio_engine import (
    MAX_FILE_SIZE_BYTES,
    SUPPORTED_EXTENSIONS,
    AudioValidationError,
    get_music_studio_root,
    is_analysis_available,
    is_separation_available,
    safe_join_studio_root,
    validate_and_probe_audio,
)
from .auth import MusicStudioAuthentication
from .models import MusicStudioJob
from .serializers import MusicStudioJobSerializer
from .worker import (
    MAX_ACTIVE_JOBS_PER_USER,
    MAX_GLOBAL_QUEUED_JOBS,
    cancel_job,
    get_active_job_counts,
    recover_interrupted_jobs_once,
    submit_job,
)


def _check_capacity_or_response(user_id: int):
    global_count, user_count = get_active_job_counts(user_id)
    if global_count >= MAX_GLOBAL_QUEUED_JOBS:
        return Response(
            {
                'error': f'Music Studio processing queue is full ({MAX_GLOBAL_QUEUED_JOBS} active/queued jobs max). Please retry shortly.',
                'retryable': True,
            },
            status=status.HTTP_503_SERVICE_UNAVAILABLE,
            headers={'Retry-After': '10'},
        )
    if user_count >= MAX_ACTIVE_JOBS_PER_USER:
        return Response(
            {
                'error': f'Too many concurrent jobs ({MAX_ACTIVE_JOBS_PER_USER} max per user). Wait for a job to finish or cancel one.',
                'retryable': True,
            },
            status=status.HTTP_429_TOO_MANY_REQUESTS,
            headers={'Retry-After': '10'},
        )
    return None


def _sanitize_filename(name: str) -> str:
    base = os.path.basename(name or 'track.mp3')
    cleaned = re.sub(r'[^A-Za-z0-9._-]', '_', base)
    return cleaned[:120] or 'track.mp3'


class MusicStudioJobListCreateView(APIView):
    authentication_classes = [MusicStudioAuthentication]
    permission_classes = [IsAuthenticated]
    parser_classes = [MultiPartParser, JSONParser]

    def get(self, request):
        recover_interrupted_jobs_once()
        jobs = MusicStudioJob.objects.filter(user=request.user)[:30]
        serializer = MusicStudioJobSerializer(jobs, many=True)
        return Response({'jobs': serializer.data})

    def post(self, request):
        if not is_analysis_available():
            return Response(
                {
                    'error': 'Audio analysis worker is not enabled on this core web instance.',
                    'retryable': False,
                },
                status=status.HTTP_503_SERVICE_UNAVAILABLE,
            )
        recover_interrupted_jobs_once()
        capacity_err = _check_capacity_or_response(request.user.id)
        if capacity_err is not None:
            return capacity_err
        uploaded = request.FILES.get('audio') or request.FILES.get('file')
        if not uploaded:
            return Response({'error': 'No audio file uploaded'}, status=status.HTTP_400_BAD_REQUEST)

        file_name = _sanitize_filename(uploaded.name)
        ext = os.path.splitext(file_name)[1].lower()
        if ext not in SUPPORTED_EXTENSIONS:
            return Response(
                {'error': f'Unsupported format "{ext}". Supported: {", ".join(sorted(SUPPORTED_EXTENSIONS))}'},
                status=status.HTTP_400_BAD_REQUEST,
            )

        if uploaded.size <= 0 or uploaded.size > MAX_FILE_SIZE_BYTES:
            return Response(
                {'error': f'File size exceeds {MAX_FILE_SIZE_BYTES // (1024 * 1024)} MB limit'},
                status=status.HTTP_400_BAD_REQUEST,
            )

        action_mode = (request.data.get('action_mode') or MusicStudioJob.ACTION_ANALYZE).strip().lower()
        if action_mode not in {
            MusicStudioJob.ACTION_ANALYZE,
            MusicStudioJob.ACTION_VOCALS,
            MusicStudioJob.ACTION_INSTRUMENTAL,
            MusicStudioJob.ACTION_BOTH,
        }:
            action_mode = MusicStudioJob.ACTION_ANALYZE

        hasher = hashlib.sha256()
        for chunk in uploaded.chunks():
            hasher.update(chunk)
        sha256_hex = hasher.hexdigest()

        # Prevent duplicate processing jobs for the same user & audio content
        existing = (
            MusicStudioJob.objects.filter(user=request.user, content_sha256=sha256_hex)
            .exclude(status__in=[MusicStudioJob.STATUS_FAILED, MusicStudioJob.STATUS_CANCELLED])
            .first()
        )
        if existing:
            data = MusicStudioJobSerializer(existing).data
            data['deduplicated'] = True
            return Response(data, status=status.HTTP_200_OK)

        job_id = uuid.uuid4()
        studio_root = get_music_studio_root(settings.MEDIA_ROOT)
        rel_dir = os.path.join(str(request.user.id), str(job_id))
        rel_orig = os.path.join(rel_dir, f'original{ext}')
        abs_orig = safe_join_studio_root(studio_root, rel_orig)
        os.makedirs(os.path.dirname(abs_orig), exist_ok=True)

        uploaded.seek(0)
        with open(abs_orig, 'wb') as out_f:
            for chunk in uploaded.chunks():
                out_f.write(chunk)

        try:
            probe = validate_and_probe_audio(abs_orig)
        except AudioValidationError as exc:
            shutil.rmtree(os.path.dirname(abs_orig), ignore_errors=True)
            return Response({'error': str(exc)}, status=status.HTTP_400_BAD_REQUEST)

        job = MusicStudioJob.objects.create(
            id=job_id,
            user=request.user,
            file_name=file_name,
            file_size_bytes=uploaded.size,
            mime_type=(uploaded.content_type or mimetypes.guess_type(file_name)[0] or 'audio/mpeg')[:120],
            content_sha256=sha256_hex,
            status=MusicStudioJob.STATUS_QUEUED,
            progress=5,
            stage_message='Queued for audio analysis',
            action_mode=action_mode,
            original_path=rel_orig,
            duration_sec=probe['duration_sec'],
            sample_rate=probe['sample_rate'],
            channels=probe['channels'],
        )

        submit_job(
            job.id,
            run_analysis=True,
            extract_vocals=action_mode in {MusicStudioJob.ACTION_VOCALS, MusicStudioJob.ACTION_BOTH},
            extract_instrumental=action_mode in {MusicStudioJob.ACTION_INSTRUMENTAL, MusicStudioJob.ACTION_BOTH},
        )
        return Response(MusicStudioJobSerializer(job).data, status=status.HTTP_201_CREATED)


class MusicStudioJobDetailView(APIView):
    authentication_classes = [MusicStudioAuthentication]
    permission_classes = [IsAuthenticated]

    def get(self, request, job_id):
        job = get_object_or_404(MusicStudioJob, id=job_id, user=request.user)
        return Response(MusicStudioJobSerializer(job).data)

    def delete(self, request, job_id):
        job = get_object_or_404(MusicStudioJob, id=job_id, user=request.user)
        cancel_job(job.id, user_id=request.user.id)
        studio_root = get_music_studio_root(settings.MEDIA_ROOT)
        try:
            abs_orig = safe_join_studio_root(studio_root, job.original_path)
            shutil.rmtree(os.path.dirname(abs_orig), ignore_errors=True)
        except PermissionError:
            pass
        job.delete()
        return Response({'deleted': True})


class MusicStudioSeparateView(APIView):
    authentication_classes = [MusicStudioAuthentication]
    permission_classes = [IsAuthenticated]

    def post(self, request, job_id):
        if not is_separation_available():
            return Response(
                {
                    'error': 'Demucs vocal/instrumental separation worker is not enabled on this core web instance.',
                    'retryable': False,
                },
                status=status.HTTP_503_SERVICE_UNAVAILABLE,
            )
        job = get_object_or_404(MusicStudioJob, id=job_id, user=request.user)
        mode = (request.data.get('mode') or '').strip().lower()
        if mode not in {
            MusicStudioJob.ACTION_VOCALS,
            MusicStudioJob.ACTION_INSTRUMENTAL,
            MusicStudioJob.ACTION_BOTH,
        }:
            return Response({'error': 'mode must be vocals, instrumental, or both'}, status=status.HTTP_400_BAD_REQUEST)

        if job.status in {
            MusicStudioJob.STATUS_ANALYZING,
            MusicStudioJob.STATUS_SEPARATING_VOCALS,
            MusicStudioJob.STATUS_SEPARATING_INSTRUMENTAL,
            MusicStudioJob.STATUS_QUEUED,
        }:
            return Response(MusicStudioJobSerializer(job).data, status=status.HTTP_200_OK)

        need_vocals = mode in {MusicStudioJob.ACTION_VOCALS, MusicStudioJob.ACTION_BOTH} and not job.vocals_ready
        need_inst = mode in {MusicStudioJob.ACTION_INSTRUMENTAL, MusicStudioJob.ACTION_BOTH} and not job.instrumental_ready

        if not need_vocals and not need_inst:
            return Response(MusicStudioJobSerializer(job).data, status=status.HTTP_200_OK)

        capacity_err = _check_capacity_or_response(request.user.id)
        if capacity_err is not None:
            return capacity_err

        job.cancel_requested = False
        job.action_mode = mode
        job.status = MusicStudioJob.STATUS_QUEUED
        job.progress = 32
        job.error_message = ''
        job.stage_message = 'Queued for stem separation'
        job.save(update_fields=['cancel_requested', 'action_mode', 'status', 'progress', 'error_message', 'stage_message', 'updated_at'])

        submit_job(job.id, run_analysis=False, extract_vocals=need_vocals, extract_instrumental=need_inst)
        return Response(MusicStudioJobSerializer(job).data, status=status.HTTP_202_ACCEPTED)


class MusicStudioCancelView(APIView):
    authentication_classes = [MusicStudioAuthentication]
    permission_classes = [IsAuthenticated]

    def post(self, request, job_id):
        job = get_object_or_404(MusicStudioJob, id=job_id, user=request.user)
        if job.status in {
            MusicStudioJob.STATUS_COMPLETED,
            MusicStudioJob.STATUS_FAILED,
            MusicStudioJob.STATUS_CANCELLED,
        }:
            return Response(MusicStudioJobSerializer(job).data, status=status.HTTP_200_OK)

        job.cancel_requested = True
        job.status = MusicStudioJob.STATUS_CANCELLED
        job.stage_message = 'Cancelled by user'
        job.save(update_fields=['cancel_requested', 'status', 'stage_message', 'updated_at'])
        cancel_job(job.id, user_id=request.user.id)
        return Response(MusicStudioJobSerializer(job).data)


class MusicStudioRetryView(APIView):
    authentication_classes = [MusicStudioAuthentication]
    permission_classes = [IsAuthenticated]

    def post(self, request, job_id):
        if not is_analysis_available():
            return Response(
                {
                    'error': 'Audio processing worker is not enabled on this core web instance.',
                    'retryable': False,
                },
                status=status.HTTP_503_SERVICE_UNAVAILABLE,
            )
        job = get_object_or_404(MusicStudioJob, id=job_id, user=request.user)
        if job.status not in {MusicStudioJob.STATUS_FAILED, MusicStudioJob.STATUS_CANCELLED}:
            return Response(MusicStudioJobSerializer(job).data)

        capacity_err = _check_capacity_or_response(request.user.id)
        if capacity_err is not None:
            return capacity_err

        job.cancel_requested = False
        job.status = MusicStudioJob.STATUS_QUEUED
        job.progress = 10
        job.error_message = ''
        job.stage_message = 'Retrying job...'
        job.save(update_fields=['cancel_requested', 'status', 'progress', 'error_message', 'stage_message', 'updated_at'])

        submit_job(
            job.id,
            run_analysis=not bool(job.detected_key),
            extract_vocals=job.action_mode in {MusicStudioJob.ACTION_VOCALS, MusicStudioJob.ACTION_BOTH} and not job.vocals_ready,
            extract_instrumental=job.action_mode in {MusicStudioJob.ACTION_INSTRUMENTAL, MusicStudioJob.ACTION_BOTH} and not job.instrumental_ready,
        )
        return Response(MusicStudioJobSerializer(job).data, status=status.HTTP_202_ACCEPTED)


class MusicStudioStreamView(APIView):
    authentication_classes = [MusicStudioAuthentication]
    permission_classes = [IsAuthenticated]

    def get(self, request, job_id, stem):
        job = get_object_or_404(MusicStudioJob, id=job_id, user=request.user)
        if stem == 'original':
            rel_path = job.original_path
        elif stem == 'vocals':
            if not job.vocals_ready or not job.vocals_path:
                raise Http404('Vocals stem not ready')
            rel_path = job.vocals_path
        elif stem == 'instrumental':
            if not job.instrumental_ready or not job.instrumental_path:
                raise Http404('Instrumental stem not ready')
            rel_path = job.instrumental_path
        else:
            raise Http404('Unknown stem')

        studio_root = get_music_studio_root(settings.MEDIA_ROOT)
        abs_path = safe_join_studio_root(studio_root, rel_path)
        if not os.path.isfile(abs_path):
            raise Http404('Audio file missing on disk')

        file_size = os.path.getsize(abs_path)
        content_type = mimetypes.guess_type(abs_path)[0] or 'audio/mpeg'
        range_header = request.headers.get('Range') or request.META.get('HTTP_RANGE', '')

        if range_header and range_header.startswith('bytes='):
            match = re.match(r'bytes=(\d+)-(\d*)', range_header)
            if match:
                start = int(match.group(1))
                end = int(match.group(2)) if match.group(2) else file_size - 1
                end = min(end, file_size - 1)
                if start <= end < file_size:
                    length = end - start + 1

                    def _iter_range():
                        with open(abs_path, 'rb') as f:
                            f.seek(start)
                            remaining = length
                            while remaining > 0:
                                chunk = f.read(min(65536, remaining))
                                if not chunk:
                                    break
                                remaining -= len(chunk)
                                yield chunk

                    resp = StreamingHttpResponse(_iter_range(), status=206, content_type=content_type)
                    resp['Content-Length'] = str(length)
                    resp['Content-Range'] = f'bytes {start}-{end}/{file_size}'
                    resp['Accept-Ranges'] = 'bytes'
                    return resp

        response = FileResponse(open(abs_path, 'rb'), content_type=content_type)
        response['Content-Length'] = str(file_size)
        response['Accept-Ranges'] = 'bytes'
        response['Content-Disposition'] = f'inline; filename="{os.path.basename(abs_path)}"'
        return response
