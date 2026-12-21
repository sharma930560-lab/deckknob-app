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
from rest_framework.permissions import IsAuthenticated, IsAuthenticatedOrReadOnly
from rest_framework.response import Response
from rest_framework.views import APIView

from music_studio.auth import MusicStudioAuthentication

from .models import CustomUser, DJProfileTrack

MAX_DJ_TRACK_BYTES = 25 * 1024 * 1024
ALLOWED_AUDIO_EXTS = {'.mp3', '.wav', '.m4a', '.aac', '.flac', '.ogg'}
ALLOWED_IMAGE_EXTS = {'.jpg', '.jpeg', '.png', '.webp'}


def _dj_tracks_root() -> str:
    root = os.path.abspath(os.path.join(settings.MEDIA_ROOT, 'dj_tracks_private'))
    os.makedirs(root, exist_ok=True)
    return root


def _safe_join_tracks(root: str, rel_path: str) -> str:
    abs_root = os.path.abspath(root)
    candidate = os.path.abspath(os.path.join(abs_root, rel_path))
    if os.path.commonpath([abs_root, candidate]) != abs_root:
        raise PermissionError('Invalid path traversal')
    return candidate


def _sanitize_name(name: str, default: str) -> str:
    cleaned = re.sub(r'[^A-Za-z0-9._-]', '_', os.path.basename(name or default))
    return cleaned[:120] or default


def _serialize_track(track: DJProfileTrack) -> dict:
    return {
        'id': str(track.id),
        'owner_id': track.user_id,
        'owner_username': track.user.username,
        'title': track.title,
        'genre': track.genre,
        'bpm': track.bpm,
        'description': track.description,
        'duration_sec': track.duration_sec,
        'allow_download': track.allow_download,
        'is_public': track.is_public,
        'file_name': track.file_name,
        'file_size_bytes': track.file_size_bytes,
        'mime_type': track.mime_type,
        'stream_url': f'/api/users/dj-tracks/{track.id}/stream/',
        'download_url': f'/api/users/dj-tracks/{track.id}/download/',
        'created_at': track.created_at.isoformat(),
    }


def _parse_bool(val, default: bool) -> bool:
    if isinstance(val, bool):
        return val
    if val is None:
        return default
    return str(val).strip().lower() in {'1', 'true', 'yes', 'on'}


class DJTrackListCreateView(APIView):
    authentication_classes = [MusicStudioAuthentication]
    permission_classes = [IsAuthenticatedOrReadOnly]
    parser_classes = [MultiPartParser, JSONParser]

    def get(self, request):
        owner = (request.query_params.get('owner') or '').strip()
        qs = DJProfileTrack.objects.select_related('user').all()
        if owner:
            target_user = CustomUser.objects.filter(username=owner).first()
            if target_user is None and not owner.startswith('fb_'):
                target_user = CustomUser.objects.filter(username=f'fb_{owner}').first()
            if target_user is None and owner.isdigit():
                target_user = CustomUser.objects.filter(id=int(owner)).first()
            if target_user is None:
                return Response({'tracks': []})
            qs = qs.filter(user=target_user)

        if not request.user.is_authenticated:
            qs = qs.filter(is_public=True)
        elif not owner or (qs.exists() and qs.first().user_id != request.user.id):
            qs = qs.filter(is_public=True)

        return Response({'tracks': [_serialize_track(t) for t in qs[:50]]})

    def post(self, request):
        if not request.user.is_authenticated:
            return Response({'error': 'Authentication required'}, status=status.HTTP_401_UNAUTHORIZED)

        audio = request.FILES.get('audio') or request.FILES.get('file')
        if not audio:
            return Response({'error': 'Audio file is required'}, status=status.HTTP_400_BAD_REQUEST)

        file_name = _sanitize_name(audio.name, 'track.mp3')
        ext = os.path.splitext(file_name)[1].lower()
        if ext not in ALLOWED_AUDIO_EXTS:
            return Response(
                {'error': f'Unsupported audio format "{ext}"'},
                status=status.HTTP_400_BAD_REQUEST,
            )
        if audio.size <= 0 or audio.size > MAX_DJ_TRACK_BYTES:
            return Response({'error': 'Audio file size must be between 1 byte and 25 MB'}, status=status.HTTP_400_BAD_REQUEST)

        title = (request.data.get('title') or os.path.splitext(file_name)[0]).strip()[:160]
        if not title:
            return Response({'error': 'Track title is required'}, status=status.HTTP_400_BAD_REQUEST)

        bpm_raw = request.data.get('bpm')
        bpm_val = None
        if bpm_raw not in (None, ''):
            try:
                bpm_val = int(bpm_raw)
            except (TypeError, ValueError):
                return Response({'error': 'BPM must be an integer'}, status=status.HTTP_400_BAD_REQUEST)

        track_id = uuid.uuid4()
        root = _dj_tracks_root()
        rel_dir = os.path.join(str(request.user.id), str(track_id))
        rel_audio = os.path.join(rel_dir, f'audio{ext}')
        abs_audio = _safe_join_tracks(root, rel_audio)
        os.makedirs(os.path.dirname(abs_audio), exist_ok=True)
        with open(abs_audio, 'wb') as out_f:
            for chunk in audio.chunks():
                out_f.write(chunk)

        rel_cover = ''
        cover = request.FILES.get('cover')
        if cover:
            c_ext = os.path.splitext(_sanitize_name(cover.name, 'cover.jpg'))[1].lower()
            if c_ext in ALLOWED_IMAGE_EXTS and cover.size <= 10 * 1024 * 1024:
                rel_cover = os.path.join(rel_dir, f'cover{c_ext}')
                abs_cover = _safe_join_tracks(root, rel_cover)
                with open(abs_cover, 'wb') as cf:
                    for chunk in cover.chunks():
                        cf.write(chunk)

        track = DJProfileTrack.objects.create(
            id=track_id,
            user=request.user,
            title=title,
            genre=(request.data.get('genre') or '').strip()[:64],
            bpm=bpm_val,
            description=(request.data.get('description') or '').strip()[:1000],
            allow_download=_parse_bool(request.data.get('allow_download'), False),
            is_public=_parse_bool(request.data.get('is_public'), True),
            file_name=file_name,
            file_size_bytes=audio.size,
            mime_type=(audio.content_type or mimetypes.guess_type(file_name)[0] or 'audio/mpeg')[:120],
            audio_rel_path=rel_audio,
            cover_rel_path=rel_cover,
        )
        return Response(_serialize_track(track), status=status.HTTP_201_CREATED)


class DJTrackDetailView(APIView):
    authentication_classes = [MusicStudioAuthentication]
    permission_classes = [IsAuthenticatedOrReadOnly]

    def get(self, request, track_id):
        track = get_object_or_404(DJProfileTrack.objects.select_related('user'), id=track_id)
        if not track.is_public and (not request.user.is_authenticated or track.user_id != request.user.id):
            return Response({'error': 'This track is private'}, status=status.HTTP_403_FORBIDDEN)
        return Response(_serialize_track(track))

    def patch(self, request, track_id):
        if not request.user.is_authenticated:
            return Response({'error': 'Authentication required'}, status=status.HTTP_401_UNAUTHORIZED)
        track = get_object_or_404(DJProfileTrack.objects.select_related('user'), id=track_id)
        if track.user_id != request.user.id:
            return Response({'error': 'Only the track owner can modify permissions'}, status=status.HTTP_403_FORBIDDEN)

        if 'allow_download' in request.data:
            track.allow_download = _parse_bool(request.data.get('allow_download'), track.allow_download)
        if 'is_public' in request.data:
            track.is_public = _parse_bool(request.data.get('is_public'), track.is_public)
        if 'title' in request.data and str(request.data.get('title')).strip():
            track.title = str(request.data.get('title')).strip()[:160]
        if 'genre' in request.data:
            track.genre = str(request.data.get('genre')).strip()[:64]
        track.save()
        return Response(_serialize_track(track))

    def delete(self, request, track_id):
        if not request.user.is_authenticated:
            return Response({'error': 'Authentication required'}, status=status.HTTP_401_UNAUTHORIZED)
        track = get_object_or_404(DJProfileTrack, id=track_id)
        if track.user_id != request.user.id:
            return Response({'error': 'Only the track owner can delete this track'}, status=status.HTTP_403_FORBIDDEN)
        try:
            abs_audio = _safe_join_tracks(_dj_tracks_root(), track.audio_rel_path)
            shutil.rmtree(os.path.dirname(abs_audio), ignore_errors=True)
        except PermissionError:
            pass
        track.delete()
        return Response({'deleted': True})


def _serve_track_file(request, track: DJProfileTrack, as_attachment: bool):
    try:
        abs_path = _safe_join_tracks(_dj_tracks_root(), track.audio_rel_path)
    except PermissionError as exc:
        raise Http404('Invalid path') from exc
    if not os.path.isfile(abs_path):
        raise Http404('Audio file missing')

    file_size = os.path.getsize(abs_path)
    content_type = track.mime_type or 'audio/mpeg'
    range_header = request.META.get('HTTP_RANGE', '').strip()

    if range_header.startswith('bytes=') and not as_attachment:
        range_spec = range_header.replace('bytes=', '', 1).split(',')[0].strip()
        start_str, _, end_str = range_spec.partition('-')
        start = int(start_str) if start_str else 0
        end = int(end_str) if end_str else file_size - 1
        start = max(0, min(start, file_size - 1))
        end = max(start, min(end, file_size - 1))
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
        resp['Content-Disposition'] = f'inline; filename="{track.file_name}"'
        return resp

    resp = FileResponse(open(abs_path, 'rb'), content_type=content_type, as_attachment=as_attachment, filename=track.file_name)
    resp['Content-Length'] = str(file_size)
    resp['Accept-Ranges'] = 'bytes'
    return resp


class DJTrackStreamView(APIView):
    authentication_classes = [MusicStudioAuthentication]
    permission_classes = [IsAuthenticatedOrReadOnly]

    def get(self, request, track_id):
        track = get_object_or_404(DJProfileTrack, id=track_id)
        if not track.is_public and (not request.user.is_authenticated or track.user_id != request.user.id):
            return Response({'error': 'This track is private'}, status=status.HTTP_403_FORBIDDEN)
        return _serve_track_file(request, track, as_attachment=False)


class DJTrackDownloadView(APIView):
    authentication_classes = [MusicStudioAuthentication]
    permission_classes = [IsAuthenticated]

    def get(self, request, track_id):
        track = get_object_or_404(DJProfileTrack, id=track_id)
        if not track.is_public and track.user_id != request.user.id:
            return Response({'error': 'This track is private'}, status=status.HTTP_403_FORBIDDEN)
        if not track.allow_download and track.user_id != request.user.id:
            return Response(
                {'error': 'Downloads are disabled by the DJ for this track.'},
                status=status.HTTP_403_FORBIDDEN,
            )
        return _serve_track_file(request, track, as_attachment=True)
