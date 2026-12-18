/**
 * DECKKNOB — Hardened Group Members, Media Metadata, View-Once & Legacy Compatibility Security Tests
 */
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PROJECT_ID = 'deckknob-group-media-test';
const RULES_PATH = path.resolve(__dirname, 'firestore.rules');

async function runTests() {
  const rules = fs.readFileSync(RULES_PATH, 'utf8');
  const testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: '127.0.0.1',
      port: 8080
    }
  });

  let passed = 0;
  let failed = 0;

  async function test(name, fn) {
    try {
      await fn();
      console.log(`PASS: ${name}`);
      passed++;
    } catch (err) {
      console.error(`FAIL: ${name} ->`, err.message || err);
      failed++;
    }
  }

  try {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const db = context.firestore();
      await db.doc('chats/group_1').set({
        type: 'group',
        name: 'Techno Crew',
        ownerId: 'owner_uid',
        adminIds: ['owner_uid'],
        participants: ['owner_uid', 'member_uid', 'removed_uid'],
        memberCount: 3
      });
      await db.doc('chats/group_1/members/owner_uid').set({
        uid: 'owner_uid',
        role: 'owner',
        addedByUid: 'owner_uid'
      });
      await db.doc('chats/group_1/members/member_uid').set({
        uid: 'member_uid',
        role: 'member',
        addedByUid: 'owner_uid'
      });
      await db.doc('chats/group_1/members/sub_only_uid').set({
        uid: 'sub_only_uid',
        role: 'member',
        addedByUid: 'owner_uid'
      });
      await db.doc('chats/group_1/media/expired_media').set({
        id: 'expired_media',
        senderUid: 'owner_uid',
        mediaType: 'image',
        expiryMode: 'after_send',
        expiresAt: new Date(Date.now() - 60_000)
      });
      await db.doc('chats/group_1/media/consumed_view_once_media').set({
        id: 'consumed_view_once_media',
        senderUid: 'owner_uid',
        mediaType: 'image',
        mediaUrl: 'https://res.cloudinary.com/mmdsfe3u/image/upload/v1/consumed.jpg',
        expiryMode: 'view_once',
        consumed: true
      });
      await db.doc('chats/group_1/media/after_open_media').set({
        id: 'after_open_media',
        senderUid: 'owner_uid',
        mediaType: 'image',
        mediaUrl: 'https://res.cloudinary.com/mmdsfe3u/image/upload/v1/timed.jpg',
        expiryMode: 'after_open',
        expiryDurationSeconds: 10,
        consumed: false
      });
      await db.doc('chats/group_1/messages/view_once_msg').set({
        senderId: 'owner_uid',
        text: 'Sent a disappearing photo',
        messageType: 'image',
        expiryMode: 'view_once',
        consumed: false
      });

      // Legacy group without /members subcollection
      await db.doc('chats/legacy_group').set({
        type: 'group',
        name: 'Legacy Crew',
        ownerId: 'owner_uid',
        adminIds: ['owner_uid'],
        participants: ['owner_uid', 'member_uid'],
        memberCount: 2
      });
    });

    const ownerDb = testEnv.authenticatedContext('owner_uid').firestore();
    const memberDb = testEnv.authenticatedContext('member_uid').firestore();
    const subOnlyDb = testEnv.authenticatedContext('sub_only_uid').firestore();
    const outsiderDb = testEnv.authenticatedContext('outsider_uid').firestore();

    await test('1. Group admin/owner can add member doc to chats/{id}/members/{uid}', async () => {
      await assertSucceeds(
        ownerDb.doc('chats/group_1/members/new_uid').set({
          uid: 'new_uid',
          role: 'member',
          addedByUid: 'owner_uid'
        })
      );
    });

    await test('2. Regular member cannot add another member or escalate own role', async () => {
      await assertFails(
        memberDb.doc('chats/group_1/members/rogue_uid').set({
          uid: 'rogue_uid',
          role: 'member',
          addedByUid: 'member_uid'
        })
      );
      await assertFails(
        memberDb.doc('chats/group_1/members/member_uid').update({
          role: 'admin'
        })
      );
    });

    await test('3. Group member can create valid media metadata; spoofed sender or oversized fails', async () => {
      await assertSucceeds(
        memberDb.doc('chats/group_1/media/media_ok').set({
          id: 'media_ok',
          senderUid: 'member_uid',
          mediaType: 'image',
          fileSizeBytes: 102400,
          expiryMode: 'none'
        })
      );
      await assertFails(
        memberDb.doc('chats/group_1/media/media_spoof').set({
          id: 'media_spoof',
          senderUid: 'owner_uid',
          mediaType: 'image',
          fileSizeBytes: 1024,
          expiryMode: 'none'
        })
      );
      await assertFails(
        memberDb.doc('chats/group_1/media/media_huge').set({
          id: 'media_huge',
          senderUid: 'member_uid',
          mediaType: 'video',
          fileSizeBytes: 500_000_000,
          expiryMode: 'none'
        })
      );
    });

    await test('4. Non-member cannot read or write group media metadata', async () => {
      await assertFails(outsiderDb.doc('chats/group_1/media/media_ok').get());
      await assertFails(
        outsiderDb.doc('chats/group_1/media/media_hack').set({
          id: 'media_hack',
          senderUid: 'outsider_uid',
          mediaType: 'image',
          expiryMode: 'none'
        })
      );
    });

    await test('5. Expired media doc cannot be read by members', async () => {
      await assertFails(memberDb.doc('chats/group_1/media/expired_media').get());
    });

    await test('6. View-once message must not expose raw mediaUrl on creation', async () => {
      await assertFails(
        memberDb.doc('chats/group_1/messages/bad_view_once').set({
          senderId: 'member_uid',
          text: 'Sent a disappearing photo',
          messageType: 'image',
          expiryMode: 'view_once',
          mediaUrl: 'https://example.com/secret.jpg',
          consumed: false
        })
      );
      await assertSucceeds(
        memberDb.doc('chats/group_1/messages/good_view_once').set({
          senderId: 'member_uid',
          text: 'Sent a disappearing photo',
          messageType: 'image',
          expiryMode: 'view_once',
          mediaId: 'media_ok',
          consumed: false
        })
      );
    });

    await test('7. View-once consumed can transition false -> true, never true -> false (even by sender)', async () => {
      await assertSucceeds(
        memberDb.doc('chats/group_1/messages/view_once_msg').update({
          consumed: true
        })
      );
      await assertFails(
        memberDb.doc('chats/group_1/messages/view_once_msg').update({
          consumed: false
        })
      );
      await assertFails(
        ownerDb.doc('chats/group_1/messages/view_once_msg').update({
          consumed: false
        })
      );
    });

    await test('8. Consumed view_once media doc CANNOT be read directly from media/{mediaId}', async () => {
      await assertFails(memberDb.doc('chats/group_1/media/consumed_view_once_media').get());
    });

    await test('9. Client cannot extend after_open expiresAt beyond bounded duration or forge 30-day after_send', async () => {
      await assertFails(
        memberDb.doc('chats/group_1/media/after_open_media').update({
          expiresAt: new Date(Date.now() + 86_400_000) // 1 day instead of 10s
        })
      );
      await assertFails(
        memberDb.doc('chats/group_1/media/forged_after_send').set({
          id: 'forged_after_send',
          senderUid: 'member_uid',
          mediaType: 'image',
          expiryMode: 'after_send',
          expiresAt: new Date(Date.now() + 30 * 86_400_000) // 30 days (> 7d max)
        })
      );
    });

    await test('10. Removed member loses read access to messages and media', async () => {
      await testEnv.withSecurityRulesDisabled(async (context) => {
        await context.firestore().doc('chats/group_1').update({
          participants: ['owner_uid', 'member_uid'],
          memberCount: 2
        });
      });
      const removedDb = testEnv.authenticatedContext('removed_uid').firestore();
      await assertFails(removedDb.doc('chats/group_1/messages/view_once_msg').get());
      await assertFails(removedDb.doc('chats/group_1/media/media_ok').get());
    });

    await test('11. Legacy group (participants only) and subcollection-only member both work', async () => {
      await assertSucceeds(memberDb.doc('chats/legacy_group/messages/leg_1').set({
        senderId: 'member_uid',
        text: 'Legacy group still works!'
      }));
      await assertSucceeds(subOnlyDb.doc('chats/group_1/messages/sub_1').set({
        senderId: 'sub_only_uid',
        text: 'Subcollection member works!'
      }));
      await assertSucceeds(subOnlyDb.doc('chats/group_1/media/media_ok').get());
    });

    await test('12. View Once & After Open block direct client media/{id} reads, non-empty mediaUrl writes, and privateMedia/{id}', async () => {
      await testEnv.withSecurityRulesDisabled(async (context) => {
        const db = context.firestore();
        await db.doc('chats/group_1/media/unopened_vo').set({
          id: 'unopened_vo',
          senderUid: 'owner_uid',
          mediaType: 'image',
          expiryMode: 'view_once',
          consumed: false
        });
        await db.doc('chats/group_1/privateMedia/unopened_vo').set({
          mediaUrl: 'https://res.cloudinary.com/mmdsfe3u/image/private/v1/trusted_only.jpg'
        });
      });

      // Hardened: direct client read of media/{id} for view_once or after_open is strictly DENIED even before consumption
      await assertFails(subOnlyDb.doc('chats/group_1/media/unopened_vo').get());
      await assertFails(memberDb.doc('chats/group_1/media/after_open_media').get());

      // Client cannot create view_once media/{id} with a non-empty mediaUrl
      await assertFails(
        memberDb.doc('chats/group_1/media/bad_vo_url').set({
          id: 'bad_vo_url',
          senderUid: 'member_uid',
          mediaType: 'image',
          mediaUrl: 'https://res.cloudinary.com/mmdsfe3u/image/upload/v1/public.jpg',
          expiryMode: 'view_once',
          consumed: false
        })
      );

      // Trusted backend architecture: privateMedia/{id} is strictly unreadable by any client
      await assertFails(subOnlyDb.doc('chats/group_1/privateMedia/unopened_vo').get());
      await assertFails(ownerDb.doc('chats/group_1/privateMedia/unopened_vo').get());
    });

    await test('13. users/{uid}/chatRefs/{chatId} migration index enforces owner-only reads', async () => {
      await assertSucceeds(
        memberDb.doc('users/member_uid/chatRefs/group_1').set({ chatId: 'group_1', type: 'group' })
      );
      await assertSucceeds(memberDb.doc('users/member_uid/chatRefs/group_1').get());
      await assertFails(outsiderDb.doc('users/member_uid/chatRefs/group_1').get());
    });
  } finally {
    await testEnv.cleanup();
  }

  console.log(`\nRESULTS: ${passed} PASSED, ${failed} FAILED`);
  if (failed > 0) process.exit(1);
}

runTests().catch((err) => {
  console.error(err);
  process.exit(1);
});
