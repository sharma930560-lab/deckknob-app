from django.urls import path
from .views import (
    MusicStudioCancelView,
    MusicStudioJobDetailView,
    MusicStudioJobListCreateView,
    MusicStudioRetryView,
    MusicStudioSeparateView,
    MusicStudioStreamView,
)

urlpatterns = [
    path('music-studio/jobs/', MusicStudioJobListCreateView.as_view(), name='music_studio_jobs'),
    path('music-studio/jobs/<uuid:job_id>/', MusicStudioJobDetailView.as_view(), name='music_studio_job_detail'),
    path('music-studio/jobs/<uuid:job_id>/separate/', MusicStudioSeparateView.as_view(), name='music_studio_separate'),
    path('music-studio/jobs/<uuid:job_id>/cancel/', MusicStudioCancelView.as_view(), name='music_studio_cancel'),
    path('music-studio/jobs/<uuid:job_id>/retry/', MusicStudioRetryView.as_view(), name='music_studio_retry'),
    path('music-studio/jobs/<uuid:job_id>/stream/<str:stem>/', MusicStudioStreamView.as_view(), name='music_studio_stream'),
]
