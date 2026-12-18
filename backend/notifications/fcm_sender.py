import json
import os
import threading
import time
from typing import Callable, Iterable, Optional

import jwt
import requests

_OAUTH_CACHE = {'token': '', 'expires_at': 0.0, 'project_id': ''}
_OAUTH_LOCK = threading.Lock()
_DEDUP_CACHE: dict[str, float] = {}
_DEDUP_LOCK = threading.Lock()
_DEDUP_TTL_SEC = 3600.0

FCM_SCOPE = 'https://www.googleapis.com/auth/firebase.messaging'
GOOGLE_TOKEN_URI = 'https://oauth2.googleapis.com/token'

PREFERENCE_BY_TYPE = {
    'direct_message': 'notifyDMs',
    'group_message': 'notifyDMs',
    'message': 'notifyDMs',
    'event_update': 'notifyEvents',
    'event': 'notifyEvents',
    'like': 'notifyActivity',
    'comment': 'notifyActivity',
    'reply': 'notifyActivity',
    'follow': 'notifyActivity',
    'mention': 'notifyActivity',
    'story_mention': 'notifyActivity',
    'story_reply': 'notifyActivity',
}


def load_service_account_from_env() -> Optional[dict]:
    """Loads Firebase service account JSON from env vars (never hardcoded)."""
    sa_json = os.environ.get('FIREBASE_SERVICE_ACCOUNT_JSON', '').strip()
    if sa_json:
        return json.loads(sa_json)
    sa_path = os.environ.get('FIREBASE_SERVICE_ACCOUNT_PATH', '').strip()
    if sa_path and os.path.isfile(sa_path):
        with open(sa_path, 'r', encoding='utf-8') as f:
            return json.load(f)
    return None


def build_service_account_jwt(sa_info: dict, now_sec: Optional[int] = None) -> str:
    now = int(now_sec or time.time())
    token_uri = sa_info.get('token_uri') or GOOGLE_TOKEN_URI
    payload = {
        'iss': sa_info['client_email'],
        'sub': sa_info['client_email'],
        'aud': token_uri,
        'scope': FCM_SCOPE,
        'iat': now,
        'exp': now + 3600,
    }
    return jwt.encode(payload, sa_info['private_key'], algorithm='RS256')


def fetch_fcm_oauth_token(sa_info: dict, http_post=requests.post) -> tuple[str, str]:
    now = time.time()
    with _OAUTH_LOCK:
        if _OAUTH_CACHE['token'] and now < _OAUTH_CACHE['expires_at'] - 60:
            return _OAUTH_CACHE['token'], _OAUTH_CACHE['project_id']

    assertion = build_service_account_jwt(sa_info, now_sec=int(now))
    token_uri = sa_info.get('token_uri') or GOOGLE_TOKEN_URI
    resp = http_post(
        token_uri,
        data={
            'grant_type': 'urn:ietf:params:oauth:grant-type:jwt-bearer',
            'assertion': assertion,
        },
        timeout=8,
    )
    resp.raise_for_status()
    body = resp.json()
    access_token = body['access_token']
    expires_in = int(body.get('expires_in', 3600))
    project_id = sa_info.get('project_id') or os.environ.get('FIREBASE_PROJECT_ID', 'deckknob-684f7')

    with _OAUTH_LOCK:
        _OAUTH_CACHE['token'] = access_token
        _OAUTH_CACHE['expires_at'] = now + expires_in
        _OAUTH_CACHE['project_id'] = project_id
    return access_token, project_id


def _claim_dedup(dedup_key: str) -> bool:
    if not dedup_key:
        return True
    now = time.time()
    with _DEDUP_LOCK:
        expired = [k for k, ts in _DEDUP_CACHE.items() if now - ts > _DEDUP_TTL_SEC]
        for k in expired:
            _DEDUP_CACHE.pop(k, None)
        if dedup_key in _DEDUP_CACHE:
            return False
        _DEDUP_CACHE[dedup_key] = now
        return True


def build_fcm_data_payload(
    notif_type: str,
    title: str,
    body: str,
    target_id: str = '',
    sender_id: str = '',
    recipient_id: str = '',
    post_id: str = '',
    event_id: str = '',
    chat_id: str = '',
    notification_id: str = '',
) -> dict[str, str]:
    """Builds string-only FCM HTTP v1 data payload compatible with Android NotificationRouter."""
    return {
        'type': str(notif_type)[:40],
        'title': str(title)[:140],
        'body': str(body)[:400],
        'targetId': str(target_id)[:120],
        'senderId': str(sender_id)[:120],
        'recipientId': str(recipient_id)[:120],
        'postId': str(post_id)[:120],
        'eventId': str(event_id)[:120],
        'chatId': str(chat_id)[:120],
        'notificationId': str(notification_id)[:120],
    }


def _send_http_v1_single(
    fcm_url: str,
    access_token: str,
    token: str,
    data: dict[str, str],
    http_post=requests.post,
    max_retries: int = 2,
) -> tuple[bool, Optional[str]]:
    payload = {
        'message': {
            'token': token,
            'data': data,
            'notification': {'title': data['title'], 'body': data['body']},
            'android': {'priority': 'HIGH'},
        }
    }
    headers = {
        'Authorization': f'Bearer {access_token}',
        'Content-Type': 'application/json; charset=UTF-8',
    }
    for attempt in range(max_retries + 1):
        resp = http_post(fcm_url, json=payload, headers=headers, timeout=8)
        if resp.status_code == 200:
            return True, None
        if resp.status_code in (429, 500, 502, 503, 504) and attempt < max_retries:
            time.sleep(0.1 * (attempt + 1))
            continue
        try:
            err_body = resp.json()
            err_status = err_body.get('error', {}).get('status', '')
            details = err_body.get('error', {}).get('details', [])
            fcm_code = next((d.get('errorCode', '') for d in details if isinstance(d, dict) and d.get('errorCode')), '')
            return False, (fcm_code or err_status or f'HTTP_{resp.status_code}')
        except Exception:
            return False, f'HTTP_{resp.status_code}'
    return False, 'MAX_RETRIES_EXCEEDED'


def send_fcm_notification(
    tokens: Iterable[str],
    notif_type: str,
    title: str,
    body: str,
    sender_id: str,
    recipient_id: str,
    dedup_key: str = '',
    preferences: Optional[dict] = None,
    blocked_uids: Optional[set[str]] = None,
    target_id: str = '',
    post_id: str = '',
    event_id: str = '',
    chat_id: str = '',
    notification_id: str = '',
    sa_info: Optional[dict] = None,
    http_post=requests.post,
    on_invalid_tokens: Optional[Callable[[list[str]], None]] = None,
) -> dict:
    """
    Dispatches an FCM HTTP v1 notification directly via OAuth2 service-account JWT
    (zero firebase-admin dependency required), enforcing:
    - sender != recipient guard
    - blocked-user suppression
    - per-category user preference check
    - idempotent dedup_key guard
    - multi-device token deduplication, retry on 429/5xx & invalid token cleanup
    """
    if sender_id and recipient_id and sender_id == recipient_id:
        return {'status': 'skipped', 'reason': 'self_notification', 'sent': 0}

    if blocked_uids and sender_id in blocked_uids:
        return {'status': 'skipped', 'reason': 'blocked_user', 'sent': 0}

    prefs = preferences or {}
    if prefs.get('notifyPush') is False:
        return {'status': 'skipped', 'reason': 'push_disabled', 'sent': 0}
    pref_key = PREFERENCE_BY_TYPE.get(notif_type)
    if pref_key and prefs.get(pref_key) is False:
        return {'status': 'skipped', 'reason': f'pref_disabled:{pref_key}', 'sent': 0}

    clean_tokens = list(dict.fromkeys(t.strip() for t in tokens if isinstance(t, str) and t.strip()))
    if not clean_tokens:
        return {'status': 'skipped', 'reason': 'no_tokens', 'sent': 0}

    if not _claim_dedup(dedup_key):
        return {'status': 'skipped', 'reason': 'duplicate_dedup_key', 'sent': 0}

    resolved_sa = sa_info if sa_info is not None else load_service_account_from_env()
    if not resolved_sa:
        return {
            'status': 'not_configured',
            'reason': 'FIREBASE_SERVICE_ACCOUNT_JSON or FIREBASE_SERVICE_ACCOUNT_PATH not configured',
            'sent': 0,
            'tokens_checked': len(clean_tokens),
        }

    access_token, project_id = fetch_fcm_oauth_token(resolved_sa, http_post=http_post)
    fcm_url = f'https://fcm.googleapis.com/v1/projects/{project_id}/messages:send'
    data = build_fcm_data_payload(
        notif_type=notif_type,
        title=title,
        body=body,
        target_id=target_id,
        sender_id=sender_id,
        recipient_id=recipient_id,
        post_id=post_id,
        event_id=event_id,
        chat_id=chat_id,
        notification_id=notification_id,
    )

    sent = 0
    failed = 0
    invalid_tokens = []
    for tok in clean_tokens:
        ok, err_code = _send_http_v1_single(fcm_url, access_token, tok, data, http_post=http_post)
        if ok:
            sent += 1
        else:
            failed += 1
            if err_code and any(k in err_code.upper() for k in ('UNREGISTERED', 'INVALID_ARGUMENT', 'NOT_FOUND')):
                invalid_tokens.append(tok)

    if invalid_tokens and on_invalid_tokens is not None:
        on_invalid_tokens(invalid_tokens)

    return {
        'status': 'sent',
        'sent': sent,
        'failed': failed,
        'cleaned_tokens': len(invalid_tokens),
    }
