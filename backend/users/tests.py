from rest_framework.test import APITestCase, APITransactionTestCase
from django.urls import reverse
from django.contrib.auth import get_user_model
from rest_framework import status

User = get_user_model()

class UsernameCheckViewTests(APITestCase):
    def setUp(self):
        self.check_url = reverse('check_username')
        # Create a test user
        self.existing_user = User.objects.create_user(
            username='dj_maya',
            email='maya@test.com',
            password='testpassword123'
        )

    def test_username_available(self):
        """Test that a non-existent username is available."""
        response = self.client.get(f"{self.check_url}?username=dj_unique")
        self.assertEqual(response.status_code, status.HTTP_200_OK)
        self.assertEqual(response.data['available'], True)
        self.assertEqual(response.data['suggestions'], [])

    def test_username_taken(self):
        """Test that an existing username is taken and returns suggestions."""
        response = self.client.get(f"{self.check_url}?username=dj_maya")
        self.assertEqual(response.status_code, status.HTTP_200_OK)
        self.assertEqual(response.data['available'], False)
        self.assertEqual(len(response.data['suggestions']), 3)
        for suggestion in response.data['suggestions']:
            self.assertNotEqual(suggestion, 'dj_maya')
            self.assertFalse(User.objects.filter(username__iexact=suggestion).exists())

    def test_username_case_insensitive(self):
        """Test case-insensitivity of availability check."""
        response = self.client.get(f"{self.check_url}?username=DJ_MAYA")
        self.assertEqual(response.status_code, status.HTTP_200_OK)
        self.assertEqual(response.data['available'], False)
        self.assertEqual(len(response.data['suggestions']), 3)

    def test_username_too_short(self):
        """Test that a username shorter than 3 characters is rejected."""
        response = self.client.get(f"{self.check_url}?username=dj")
        self.assertEqual(response.status_code, status.HTTP_400_BAD_REQUEST)
        self.assertEqual(response.data['available'], False)
        self.assertIn('error', response.data)


class UserProfileSecurityTests(APITestCase):
    def setUp(self):
        self.user_a = User.objects.create_user(
            username='sec_user_a',
            email='sec_a@deckknob.test',
            password='TestPassword123!',
            bio='Original bio',
        )
        self.user_b = User.objects.create_user(
            username='sec_user_b',
            email='sec_b@deckknob.test',
            password='TestPassword123!',
        )

    def test_cross_user_profile_edit_blocked_and_email_redacted(self):
        # Unauthenticated GET must not leak email
        anon_res = self.client.get(f'/api/users/{self.user_a.username}/')
        self.assertEqual(anon_res.status_code, status.HTTP_200_OK)
        self.assertNotIn('email', anon_res.data)

        # User B GET must not leak User A's email
        self.client.force_authenticate(user=self.user_b)
        other_res = self.client.get(f'/api/users/{self.user_a.username}/')
        self.assertEqual(other_res.status_code, status.HTTP_200_OK)
        self.assertNotIn('email', other_res.data)

        # User B PATCH on User A's profile must be rejected with 403
        patch_res = self.client.patch(
            f'/api/users/{self.user_a.username}/',
            {'bio': 'Hacked bio', 'email': 'evil@deckknob.test'},
            format='json',
        )
        self.assertEqual(patch_res.status_code, status.HTTP_403_FORBIDDEN)
        self.user_a.refresh_from_db()
        self.assertEqual(self.user_a.bio, 'Original bio')
        self.assertEqual(self.user_a.email, 'sec_a@deckknob.test')

        # User A GET own profile sees email and can update own bio
        self.client.force_authenticate(user=self.user_a)
        own_res = self.client.get(f'/api/users/{self.user_a.username}/')
        self.assertEqual(own_res.status_code, status.HTTP_200_OK)
        self.assertEqual(own_res.data.get('email'), 'sec_a@deckknob.test')
        own_patch = self.client.patch(
            f'/api/users/{self.user_a.username}/',
            {'bio': 'Updated own bio'},
            format='json',
        )
        self.assertEqual(own_patch.status_code, status.HTTP_200_OK)
        self.user_a.refresh_from_db()
        self.assertEqual(self.user_a.bio, 'Updated own bio')


class DJTrackAuthorizationTests(APITransactionTestCase):
    def setUp(self):
        import tempfile
        from django.test import override_settings

        self.temp_media = tempfile.TemporaryDirectory()
        self.override = override_settings(MEDIA_ROOT=self.temp_media.name)
        self.override.enable()

        self.dj_a = User.objects.create_user(username='dj_alpha', email='a@dj.test', password='Password123!')
        self.fan_b = User.objects.create_user(username='fan_beta', email='b@dj.test', password='Password123!')
        self.fan_c = User.objects.create_user(username='fan_gamma', email='c@dj.test', password='Password123!')

    def tearDown(self):
        self.override.disable()
        self.temp_media.cleanup()

    def test_three_account_dj_track_stream_and_download_authorization(self):
        from django.core.files.uploadedfile import SimpleUploadedFile

        audio_bytes = b'ID3\x03\x00\x00\x00\x00\x00\x00' + (b'\xaa\xbb' * 512)
        self.client.force_authenticate(user=self.dj_a)
        up = self.client.post(
            '/api/users/dj-tracks/',
            {
                'title': 'Midnight Warehouse',
                'genre': 'Techno',
                'bpm': 132,
                'allow_download': 'false',
                'is_public': 'true',
                'audio': SimpleUploadedFile('warehouse.mp3', audio_bytes, content_type='audio/mpeg'),
            },
            format='multipart',
        )
        self.assertEqual(up.status_code, status.HTTP_201_CREATED)
        track_id = up.data['id']
        self.assertFalse(up.data['allow_download'])

        # Account B: stream allowed (200), download blocked (403)
        self.client.force_authenticate(user=self.fan_b)
        b_stream = self.client.get(f'/api/users/dj-tracks/{track_id}/stream/')
        self.assertEqual(b_stream.status_code, status.HTTP_200_OK)
        b''.join(b_stream.streaming_content)
        b_stream.close()
        b_dl_denied = self.client.get(f'/api/users/dj-tracks/{track_id}/download/')
        self.assertEqual(b_dl_denied.status_code, status.HTTP_403_FORBIDDEN)

        # Account C: download blocked (403), cannot tamper allow_download via PATCH (403)
        self.client.force_authenticate(user=self.fan_c)
        self.assertEqual(self.client.get(f'/api/users/dj-tracks/{track_id}/download/').status_code, status.HTTP_403_FORBIDDEN)
        self.assertEqual(
            self.client.patch(f'/api/users/dj-tracks/{track_id}/', {'allow_download': True}, format='json').status_code,
            status.HTTP_403_FORBIDDEN,
        )

        # Account A enables download -> Account B downloads exact file (200)
        self.client.force_authenticate(user=self.dj_a)
        self.assertEqual(
            self.client.patch(f'/api/users/dj-tracks/{track_id}/', {'allow_download': True}, format='json').status_code,
            status.HTTP_200_OK,
        )
        self.client.force_authenticate(user=self.fan_b)
        b_dl_ok = self.client.get(f'/api/users/dj-tracks/{track_id}/download/')
        self.assertEqual(b_dl_ok.status_code, status.HTTP_200_OK)
        downloaded = b''.join(b_dl_ok.streaming_content)
        b_dl_ok.close()
        self.assertEqual(downloaded, audio_bytes)

        # Account A disables download -> Account B & C immediately blocked (403)
        self.client.force_authenticate(user=self.dj_a)
        self.client.patch(f'/api/users/dj-tracks/{track_id}/', {'allow_download': False}, format='json')
        self.client.force_authenticate(user=self.fan_b)
        self.assertEqual(self.client.get(f'/api/users/dj-tracks/{track_id}/download/').status_code, status.HTTP_403_FORBIDDEN)
        self.client.force_authenticate(user=self.fan_c)
        self.assertEqual(self.client.get(f'/api/users/dj-tracks/{track_id}/download/').status_code, status.HTTP_403_FORBIDDEN)

        # Account A marks track private -> Account C cannot even stream (403)
        self.client.force_authenticate(user=self.dj_a)
        self.client.patch(f'/api/users/dj-tracks/{track_id}/', {'is_public': False}, format='json')
        self.client.force_authenticate(user=self.fan_c)
        self.assertEqual(self.client.get(f'/api/users/dj-tracks/{track_id}/stream/').status_code, status.HTTP_403_FORBIDDEN)

    def test_username_empty(self):
        """Test that an empty username is rejected."""
        response = self.client.get(self.check_url)
        self.assertEqual(response.status_code, status.HTTP_400_BAD_REQUEST)
        self.assertEqual(response.data['available'], False)
        self.assertIn('error', response.data)


class UserProfileSecurityTests(APITestCase):
    def setUp(self):
        self.user_a = User.objects.create_user(
            username='sec_user_a',
            email='sec_a@deckknob.test',
            password='TestPassword123!',
            bio='Original bio',
        )
        self.user_b = User.objects.create_user(
            username='sec_user_b',
            email='sec_b@deckknob.test',
            password='TestPassword123!',
        )

    def test_cross_user_profile_edit_blocked_and_email_redacted(self):
        # Unauthenticated GET must not leak email
        anon_res = self.client.get(f'/api/users/{self.user_a.username}/')
        self.assertEqual(anon_res.status_code, status.HTTP_200_OK)
        self.assertNotIn('email', anon_res.data)

        # User B GET must not leak User A's email
        self.client.force_authenticate(user=self.user_b)
        other_res = self.client.get(f'/api/users/{self.user_a.username}/')
        self.assertEqual(other_res.status_code, status.HTTP_200_OK)
        self.assertNotIn('email', other_res.data)

        # User B PATCH on User A's profile must be rejected with 403
        patch_res = self.client.patch(
            f'/api/users/{self.user_a.username}/',
            {'bio': 'Hacked bio', 'email': 'evil@deckknob.test'},
            format='json',
        )
        self.assertEqual(patch_res.status_code, status.HTTP_403_FORBIDDEN)
        self.user_a.refresh_from_db()
        self.assertEqual(self.user_a.bio, 'Original bio')
        self.assertEqual(self.user_a.email, 'sec_a@deckknob.test')

        # User A GET own profile sees email and can update own bio
        self.client.force_authenticate(user=self.user_a)
        own_res = self.client.get(f'/api/users/{self.user_a.username}/')
        self.assertEqual(own_res.status_code, status.HTTP_200_OK)
        self.assertEqual(own_res.data.get('email'), 'sec_a@deckknob.test')
        own_patch = self.client.patch(
            f'/api/users/{self.user_a.username}/',
            {'bio': 'Updated own bio'},
            format='json',
        )
        self.assertEqual(own_patch.status_code, status.HTTP_200_OK)
        self.user_a.refresh_from_db()
        self.assertEqual(self.user_a.bio, 'Updated own bio')


class DJTrackAuthorizationTests(APITransactionTestCase):
    def setUp(self):
        import tempfile
        from django.test import override_settings

        self.temp_media = tempfile.TemporaryDirectory()
        self.override = override_settings(MEDIA_ROOT=self.temp_media.name)
        self.override.enable()

        self.dj_a = User.objects.create_user(username='dj_alpha', email='a@dj.test', password='Password123!')
        self.fan_b = User.objects.create_user(username='fan_beta', email='b@dj.test', password='Password123!')
        self.fan_c = User.objects.create_user(username='fan_gamma', email='c@dj.test', password='Password123!')

    def tearDown(self):
        self.override.disable()
        self.temp_media.cleanup()

    def test_three_account_dj_track_stream_and_download_authorization(self):
        from django.core.files.uploadedfile import SimpleUploadedFile

        audio_bytes = b'ID3\x03\x00\x00\x00\x00\x00\x00' + (b'\xaa\xbb' * 512)
        self.client.force_authenticate(user=self.dj_a)
        up = self.client.post(
            '/api/users/dj-tracks/',
            {
                'title': 'Midnight Warehouse',
                'genre': 'Techno',
                'bpm': 132,
                'allow_download': 'false',
                'is_public': 'true',
                'audio': SimpleUploadedFile('warehouse.mp3', audio_bytes, content_type='audio/mpeg'),
            },
            format='multipart',
        )
        self.assertEqual(up.status_code, status.HTTP_201_CREATED)
        track_id = up.data['id']
        self.assertFalse(up.data['allow_download'])

        # Account B: stream allowed (200), download blocked (403)
        self.client.force_authenticate(user=self.fan_b)
        b_stream = self.client.get(f'/api/users/dj-tracks/{track_id}/stream/')
        self.assertEqual(b_stream.status_code, status.HTTP_200_OK)
        b''.join(b_stream.streaming_content)
        b_stream.close()
        b_dl_denied = self.client.get(f'/api/users/dj-tracks/{track_id}/download/')
        self.assertEqual(b_dl_denied.status_code, status.HTTP_403_FORBIDDEN)

        # Account C: download blocked (403), cannot tamper allow_download via PATCH (403)
        self.client.force_authenticate(user=self.fan_c)
        self.assertEqual(self.client.get(f'/api/users/dj-tracks/{track_id}/download/').status_code, status.HTTP_403_FORBIDDEN)
        self.assertEqual(
            self.client.patch(f'/api/users/dj-tracks/{track_id}/', {'allow_download': True}, format='json').status_code,
            status.HTTP_403_FORBIDDEN,
        )

        # Account A enables download -> Account B downloads exact file (200)
        self.client.force_authenticate(user=self.dj_a)
        self.assertEqual(
            self.client.patch(f'/api/users/dj-tracks/{track_id}/', {'allow_download': True}, format='json').status_code,
            status.HTTP_200_OK,
        )
        self.client.force_authenticate(user=self.fan_b)
        b_dl_ok = self.client.get(f'/api/users/dj-tracks/{track_id}/download/')
        self.assertEqual(b_dl_ok.status_code, status.HTTP_200_OK)
        downloaded = b''.join(b_dl_ok.streaming_content)
        b_dl_ok.close()
        self.assertEqual(downloaded, audio_bytes)

        # Account A disables download -> Account B & C immediately blocked (403)
        self.client.force_authenticate(user=self.dj_a)
        self.client.patch(f'/api/users/dj-tracks/{track_id}/', {'allow_download': False}, format='json')
        self.client.force_authenticate(user=self.fan_b)
        self.assertEqual(self.client.get(f'/api/users/dj-tracks/{track_id}/download/').status_code, status.HTTP_403_FORBIDDEN)
        self.client.force_authenticate(user=self.fan_c)
        self.assertEqual(self.client.get(f'/api/users/dj-tracks/{track_id}/download/').status_code, status.HTTP_403_FORBIDDEN)

        # Account A marks track private -> Account C cannot even stream (403)
        self.client.force_authenticate(user=self.dj_a)
        self.client.patch(f'/api/users/dj-tracks/{track_id}/', {'is_public': False}, format='json')
        self.client.force_authenticate(user=self.fan_c)
        self.assertEqual(self.client.get(f'/api/users/dj-tracks/{track_id}/stream/').status_code, status.HTTP_403_FORBIDDEN)
