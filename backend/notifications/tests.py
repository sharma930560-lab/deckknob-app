from types import SimpleNamespace
from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric import rsa
from django.test import SimpleTestCase
import jwt

from .fcm_sender import _OAUTH_CACHE, build_service_account_jwt, send_fcm_notification


def _ephemeral_sa_info():
    key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    pem = key.private_bytes(
        encoding=serialization.Encoding.PEM,
        format=serialization.PrivateFormat.PKCS8,
        encryption_algorithm=serialization.NoEncryption(),
    ).decode('utf-8')
    return {
        'project_id': 'deckknob-684f7',
        'client_email': 'fcm-test@deckknob-684f7.iam.gserviceaccount.com',
        'private_key': pem,
        'token_uri': 'https://oauth2.googleapis.com/token',
    }, key.public_key()


class FCMSenderArchitectureTests(SimpleTestCase):
    def setUp(self):
        _OAUTH_CACHE['token'] = ''
        _OAUTH_CACHE['expires_at'] = 0.0
        _OAUTH_CACHE['project_id'] = ''

    def test_unconfigured_local_fcm_degrades_gracefully(self):
        res = send_fcm_notification(
            tokens=['tok_1'],
            notif_type='like',
            title='New Fire',
            body='@dj_a fired up your post',
            sender_id='uid_a',
            recipient_id='uid_b',
            dedup_key='unconf_1',
        )
        self.assertEqual(res['status'], 'not_configured')
        self.assertEqual(res['sent'], 0)

    def test_oauth_jwt_http_v1_retry_and_invalid_token_cleanup(self):
        sa_info, pub_key = _ephemeral_sa_info()
        token_jwt = build_service_account_jwt(sa_info)
        decoded = jwt.decode(token_jwt, pub_key, algorithms=['RS256'], audience='https://oauth2.googleapis.com/token')
        self.assertEqual(decoded['iss'], sa_info['client_email'])

        calls = []

        def fake_post(url, data=None, json=None, headers=None, timeout=8):
            calls.append((url, data, json))
            if 'oauth2.googleapis.com/token' in url:
                return SimpleNamespace(
                    status_code=200,
                    raise_for_status=lambda: None,
                    json=lambda: {'access_token': 'ya29.test_oauth_token', 'expires_in': 3600},
                )
            tok = json['message']['token']
            if tok == 'tok_valid':
                # First attempt 503 -> retry succeeds 200
                if sum(1 for u, _, j in calls if j and j['message']['token'] == 'tok_valid') == 1:
                    return SimpleNamespace(status_code=503, json=lambda: {})
                return SimpleNamespace(status_code=200, json=lambda: {'name': 'projects/deckknob-684f7/messages/1'})
            return SimpleNamespace(
                status_code=404,
                json=lambda: {'error': {'status': 'NOT_FOUND', 'details': [{'errorCode': 'UNREGISTERED'}]}},
            )

        cleaned = []
        res = send_fcm_notification(
            tokens=['tok_valid', 'tok_stale', 'tok_valid'],
            notif_type='story_mention',
            title='Mention',
            body='@dj_a mentioned you',
            sender_id='uid_a',
            recipient_id='uid_b',
            dedup_key='http_v1_dedup_1',
            sa_info=sa_info,
            http_post=fake_post,
            on_invalid_tokens=cleaned.extend,
        )
        self.assertEqual(res['status'], 'sent')
        self.assertEqual(res['sent'], 1)
        self.assertEqual(res['failed'], 1)
        self.assertEqual(cleaned, ['tok_stale'])

        # Duplicate dedup_key suppressed
        res_dup = send_fcm_notification(
            tokens=['tok_valid'],
            notif_type='story_mention',
            title='Mention',
            body='@dj_a mentioned you',
            sender_id='uid_a',
            recipient_id='uid_b',
            dedup_key='http_v1_dedup_1',
            sa_info=sa_info,
            http_post=fake_post,
        )
        self.assertEqual(res_dup['reason'], 'duplicate_dedup_key')

    def test_blocked_and_preferences_suppressed(self):
        self.assertEqual(
            send_fcm_notification(
                tokens=['tok_1'],
                notif_type='comment',
                title='Comment',
                body='Hello',
                sender_id='uid_a',
                recipient_id='uid_b',
                blocked_uids={'uid_a'},
                dedup_key='blk_2',
            )['reason'],
            'blocked_user',
        )
        self.assertEqual(
            send_fcm_notification(
                tokens=['tok_1'],
                notif_type='direct_message',
                title='DM',
                body='Hey',
                sender_id='uid_a',
                recipient_id='uid_b',
                preferences={'notifyDMs': False},
                dedup_key='pref_2',
            )['reason'],
            'pref_disabled:notifyDMs',
        )
