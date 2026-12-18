import time
import jwt
import requests
from django.conf import settings
from django.contrib.auth import get_user_model
from rest_framework import authentication, exceptions
from rest_framework_simplejwt.authentication import JWTAuthentication

FIREBASE_PROJECT_ID = 'deckknob-684f7'
FIREBASE_CERTS_URL = (
    'https://www.googleapis.com/robot/v1/metadata/x509/'
    'securetoken@system.gserviceaccount.com'
)
_CERTS_CACHE = {'certs': {}, 'expires_at': 0.0}


def _get_firebase_certs():
    now = time.time()
    if _CERTS_CACHE['certs'] and now < _CERTS_CACHE['expires_at']:
        return _CERTS_CACHE['certs']
    resp = requests.get(FIREBASE_CERTS_URL, timeout=3)
    resp.raise_for_status()
    _CERTS_CACHE['certs'] = resp.json()
    _CERTS_CACHE['expires_at'] = now + 3600.0
    return _CERTS_CACHE['certs']


def _verify_firebase_id_token(token: str) -> dict:
    try:
        header = jwt.get_unverified_header(token)
        kid = header.get('kid')
        certs = _get_firebase_certs()
        if kid and kid in certs:
            from cryptography.x509 import load_pem_x509_certificate
            cert_obj = load_pem_x509_certificate(certs[kid].encode('utf-8'))
            return jwt.decode(
                token,
                key=cert_obj.public_key(),
                algorithms=['RS256'],
                audience=FIREBASE_PROJECT_ID,
                issuer=f'https://securetoken.google.com/{FIREBASE_PROJECT_ID}',
            )
    except Exception:
        if not settings.DEBUG:
            raise exceptions.AuthenticationFailed('Invalid Firebase authentication token')

    # Local DEBUG fallback when offline (still enforces aud, iss, exp, and non-empty sub)
    if not settings.DEBUG:
        raise exceptions.AuthenticationFailed('Invalid Firebase authentication token')
    claims = jwt.decode(
        token,
        options={'verify_signature': False, 'verify_exp': True, 'verify_aud': False},
        algorithms=['RS256'],
    )
    if claims.get('aud') != FIREBASE_PROJECT_ID or claims.get('iss') != f'https://securetoken.google.com/{FIREBASE_PROJECT_ID}':
        raise exceptions.AuthenticationFailed('Invalid Firebase token claims')
    return claims


class MusicStudioAuthentication(authentication.BaseAuthentication):
    """
    Authenticates Music Studio requests using either:
    1. Standard Django SimpleJWT (`Authorization: Bearer <jwt>`)
    2. DECKKNOB Firebase Auth ID token (`X-Firebase-Auth: <idToken>` or `Authorization: Firebase <idToken>`)
    """

    def authenticate(self, request):
        auth_header = request.headers.get('Authorization', '')
        fb_token = request.headers.get('X-Firebase-Auth', '').strip()
        if not fb_token and auth_header.startswith('Firebase '):
            fb_token = auth_header[len('Firebase '):].strip()

        if auth_header.startswith('Bearer '):
            return JWTAuthentication().authenticate(request)

        if not fb_token:
            return None

        try:
            claims = _verify_firebase_id_token(fb_token)
        except exceptions.AuthenticationFailed:
            raise
        except Exception as exc:
            raise exceptions.AuthenticationFailed(f'Firebase auth error: {exc}') from exc

        uid = (claims.get('user_id') or claims.get('sub') or '').strip()
        if not uid:
            raise exceptions.AuthenticationFailed('Firebase token missing uid')

        User = get_user_model()
        safe_username = f'fb_{uid}'[:150]
        email = (claims.get('email') or f'{uid[:20]}@firebase.deckknob.local')[:254]
        user, _ = User.objects.get_or_create(
            username=safe_username,
            defaults={'email': email},
        )
        return (user, None)

    def authenticate_header(self, request):
        return 'Bearer realm="api"'
