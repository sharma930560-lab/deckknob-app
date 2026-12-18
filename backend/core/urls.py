from django.contrib import admin
from django.db import connections
from django.http import JsonResponse
from django.urls import path, include
from django.conf import settings
from django.conf.urls.static import static


def health_check(_request):
    """Lightweight health-check endpoint for hosting probes and connectivity checks."""
    try:
        with connections['default'].cursor() as cursor:
            cursor.execute('SELECT 1')
            cursor.fetchone()
        return JsonResponse({'status': 'ok', 'database': 'ok'})
    except Exception:
        return JsonResponse({'status': 'error', 'database': 'unavailable'}, status=503)
from users.instagram_oauth import (
    InstagramConnectView,
    InstagramCallbackView,
    InstagramStatusView,
    InstagramDisconnectView,
    InstagramRefreshView,
)

urlpatterns = [
    path('api/health/', health_check, name='health_check'),
    path('admin/', admin.site.urls),
    path('api/', include('users.urls')),
    path('api/', include('social_links.urls')),
    path('api/', include('posts.urls')),
    path('api/', include('events.urls')),
    path('api/', include('stories.urls')),
    path('api/', include('notifications.urls')),
    path('api/', include('explore.urls')),
    path('api/', include('music_studio.urls')),
    # Instagram OAuth
    path('api/instagram/connect/',    InstagramConnectView.as_view(),    name='ig_connect'),
    path('api/instagram/callback/',   InstagramCallbackView.as_view(),   name='ig_callback'),
    path('api/instagram/status/',     InstagramStatusView.as_view(),     name='ig_status'),
    path('api/instagram/disconnect/', InstagramDisconnectView.as_view(), name='ig_disconnect'),
    path('api/instagram/refresh/',    InstagramRefreshView.as_view(),    name='ig_refresh'),
]

if settings.DEBUG:
    urlpatterns += static(settings.MEDIA_URL, document_root=settings.MEDIA_ROOT)

