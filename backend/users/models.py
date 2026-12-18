import uuid
from django.conf import settings
from django.contrib.auth.models import AbstractUser
from django.db import models

class CustomUser(AbstractUser):
    bio = models.TextField(blank=True, null=True)
    profile_pic = models.URLField(max_length=500, blank=True, null=True)
    is_live = models.BooleanField(default=False)
    # Onboarding fields
    city = models.CharField(max_length=100, blank=True, null=True)
    genre = models.CharField(max_length=100, blank=True, null=True)
    # Instagram OAuth
    instagram_username = models.CharField(max_length=60, blank=True, null=True)
    instagram_access_token = models.TextField(blank=True, null=True)  # long-lived token

    def __str__(self):
        return self.username

class Follow(models.Model):
    follower = models.ForeignKey(settings.AUTH_USER_MODEL, related_name='following', on_delete=models.CASCADE)
    following = models.ForeignKey(settings.AUTH_USER_MODEL, related_name='followers', on_delete=models.CASCADE)
    created_at = models.DateTimeField(auto_now_add=True)

    class Meta:
        unique_together = ('follower', 'following')

    def __str__(self):
        return f"{self.follower.username} follows {self.following.username}"  # type: ignore


class DJProfileTrack(models.Model):
    id = models.UUIDField(primary_key=True, default=uuid.uuid4, editable=False)
    user = models.ForeignKey(
        settings.AUTH_USER_MODEL,
        related_name='dj_profile_tracks',
        on_delete=models.CASCADE,
    )
    title = models.CharField(max_length=160)
    genre = models.CharField(max_length=64, blank=True, default='')
    bpm = models.IntegerField(null=True, blank=True)
    description = models.TextField(blank=True, default='')
    duration_sec = models.FloatField(default=0.0)
    allow_download = models.BooleanField(default=False)
    is_public = models.BooleanField(default=True)
    file_name = models.CharField(max_length=255)
    file_size_bytes = models.BigIntegerField(default=0)
    mime_type = models.CharField(max_length=120, blank=True, default='audio/mpeg')
    audio_rel_path = models.CharField(max_length=512)
    cover_rel_path = models.CharField(max_length=512, blank=True, default='')
    created_at = models.DateTimeField(auto_now_add=True)
    updated_at = models.DateTimeField(auto_now=True)

    class Meta:
        ordering = ['-created_at']

    def __str__(self):
        return f'{self.title} by {self.user.username} (dl={self.allow_download})'


