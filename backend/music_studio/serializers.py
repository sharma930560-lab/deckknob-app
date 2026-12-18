from rest_framework import serializers
from .models import MusicStudioJob


class MusicStudioJobSerializer(serializers.ModelSerializer):
    id = serializers.UUIDField(read_only=True)

    class Meta:
        model = MusicStudioJob
        fields = [
            'id',
            'file_name',
            'file_size_bytes',
            'mime_type',
            'content_sha256',
            'status',
            'progress',
            'stage_message',
            'error_message',
            'action_mode',
            'vocals_ready',
            'vocals_size_bytes',
            'instrumental_ready',
            'instrumental_size_bytes',
            'duration_sec',
            'sample_rate',
            'channels',
            'detected_key',
            'root_note',
            'scale_type',
            'key_confidence',
            'key_status',
            'key_notes',
            'bpm',
            'bpm_confidence',
            'time_signature',
            'chord_progression',
            'waveform_peaks',
            'analysis_duration_ms',
            'separation_duration_ms',
            'peak_memory_mb',
            'created_at',
            'updated_at',
        ]
