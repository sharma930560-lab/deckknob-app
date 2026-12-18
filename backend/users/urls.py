from django.urls import path
from rest_framework_simplejwt.views import (
    TokenObtainPairView,
    TokenRefreshView,
)
from .views import RegisterView, CurrentUserView, UserDetailView, FollowToggleView, LiveStatusView, UsernameCheckView
from .dj_tracks_views import DJTrackListCreateView, DJTrackDetailView, DJTrackStreamView, DJTrackDownloadView

urlpatterns = [
    path('auth/register/', RegisterView.as_view(), name='auth_register'),
    path('auth/login/', TokenObtainPairView.as_view(), name='token_obtain_pair'),
    path('auth/refresh/', TokenRefreshView.as_view(), name='token_refresh'),
    path('auth/me/', CurrentUserView.as_view(), name='auth_me'),
    path('auth/check-username/', UsernameCheckView.as_view(), name='check_username'),
    path('users/live-status/', LiveStatusView.as_view(), name='live_status'),
    path('users/dj-tracks/', DJTrackListCreateView.as_view(), name='dj_track_list_create'),
    path('users/dj-tracks/<uuid:track_id>/', DJTrackDetailView.as_view(), name='dj_track_detail'),
    path('users/dj-tracks/<uuid:track_id>/stream/', DJTrackStreamView.as_view(), name='dj_track_stream'),
    path('users/dj-tracks/<uuid:track_id>/download/', DJTrackDownloadView.as_view(), name='dj_track_download'),
    path('users/<str:username>/', UserDetailView.as_view(), name='user_detail'),
    path('users/<str:username>/follow/', FollowToggleView.as_view(), name='follow_toggle'),
]
