import uuid
from django.conf import settings
from django.db import models


class MusicStudioJob(models.Model):
    STATUS_QUEUED = 'queued'
    STATUS_ANALYZING = 'analyzing'
    STATUS_SEPARATING_VOCALS = 'separating_vocals'
    STATUS_SEPARATING_INSTRUMENTAL = 'separating_instrumental'
    STATUS_COMPLETED = 'completed'
    STATUS_FAILED = 'failed'
    STATUS_CANCELLED = 'cancelled'

    STATUS_CHOICES = [
        (STATUS_QUEUED, 'Queued'),
        (STATUS_ANALYZING, 'Analyzing'),
        (STATUS_SEPARATING_VOCALS, 'Separating Vocals'),
        (STATUS_SEPARATING_INSTRUMENTAL, 'Separating Instrumental'),
        (STATUS_COMPLETED, 'Completed'),
        (STATUS_FAILED, 'Failed'),
        (STATUS_CANCELLED, 'Cancelled'),
    ]

    ACTION_ANALYZE = 'analyze'
    ACTION_VOCALS = 'vocals'
    ACTION_INSTRUMENTAL = 'instrumental'
    ACTION_BOTH = 'both'

    ACTION_CHOICES = [
        (ACTION_ANALYZE, 'Analyze Only'),
        (ACTION_VOCALS, 'Extract Vocals'),
        (ACTION_INSTRUMENTAL, 'Extract Instrumental'),
        (ACTION_BOTH, 'Extract Vocals & Instrumental'),
    ]

    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    user = models.ForeignKey(
        settings.AUTH_USER_MODEL,
        on_delete=models.CASCADE,
        related_name='music_studio_jobs',
    )
    file_name = models.CharField(max_length=255)
    file_size_bytes = models.BigIntegerField(default=0)
    mime_type = models.CharField(max_length=120, blank=True, default='')
    content_sha256 = models.CharField(max_length=64, db_index=True)

    status = models.CharField(max_length=32, choices=STATUS_CHOICES, default=STATUS_QUEUED)
    progress = models.IntegerField(default=0)
    stage_message = models.CharField(max_length=255, blank=True, default='Queued')
    error_message = models.TextField(blank=True, default='')
    cancel_requested = models.BooleanField(default=False)
    action_mode = models.CharField(max_length=24, choices=ACTION_CHOICES, default=ACTION_ANALYZE)

    # Paths relative to MUSIC_STUDIO_ROOT
    original_path = models.CharField(max_length=512)
    vocals_path = models.CharField(max_length=512, blank=True, default='')
    vocals_size_bytes = models.BigIntegerField(default=0)
    vocals_ready = models.BooleanField(default=False)
    instrumental_path = models.CharField(max_length=512, blank=True, default='')
    instrumental_size_bytes = models.BigIntegerField(default=0)
    instrumental_ready = models.BooleanField(default=False)

    # Musical Analysis
    duration_sec = models.FloatField(default=0.0)
    sample_rate = models.IntegerField(default=0)
    channels = models.IntegerField(default=0)
    detected_key = models.CharField(max_length=64, blank=True, default='')
    root_note = models.CharField(max_length=16, blank=True, default='')
    scale_type = models.CharField(max_length=32, blank=True, default='')
    key_confidence = models.FloatField(default=0.0)
    key_status = models.CharField(max_length=32, blank=True, default='unavailable')
    key_notes = models.TextField(blank=True, default='')
    bpm = models.FloatField(default=0.0)
    bpm_confidence = models.FloatField(default=0.0)
    time_signature = models.CharField(max_length=32, blank=True, default='Uncertain')
    chord_progression = models.JSONField(default=list, blank=True)
    waveform_peaks = models.JSONField(default=list, blank=True)

    # Benchmarks
    analysis_duration_ms = models.IntegerField(default=0)
    separation_duration_ms = models.IntegerField(default=0)
    peak_memory_mb = models.FloatField(default=0.0)

    created_at = models.DateTimeField(auto_now_add=True)
    updated_at = models.DateTimeField(auto_now=True)

    class Meta:
        ordering = ['-created_at']

    def __str__(self):
        return f'{self.file_name} ({self.status})'
