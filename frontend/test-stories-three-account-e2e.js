/**
 * DECKKNOB — Three-Account Live Firebase Emulator Integration Suite (Stories & @Mentions)
 * Accounts:
 *  - User A (user_a_uid): Story creator
 *  - User B (user_b_uid): Mentioned user & follower
 *  - User C (user_c_uid): Non-follower / unauthorized user
 */
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PROJECT_ID = 'deckknob-stories-3acc-e2e';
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

  const now = new Date();
  const future24h = new Date(now.getTime() + 24 * 60 * 60 * 1000);
  const past1h = new Date(now.getTime() - 60 * 60 * 1000);

  try {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const db = context.firestore();

      // Three primary test accounts + auxiliary privacy accounts
      await db.doc('users/user_a_uid').set({
        uid: 'user_a_uid',
        username: 'creator_a',
        is_private: false,
        storyMentionPermission: 'everyone'
      });
      await db.doc('users/user_b_uid').set({
        uid: 'user_b_uid',
        username: 'follower_b',
        is_private: false,
        storyMentionPermission: 'following' // User B only allows people User B follows to mention them
      });
      await db.doc('users/user_c_uid').set({
        uid: 'user_c_uid',
        username: 'stranger_c',
        is_private: false,
        storyMentionPermission: 'following' // User C does NOT follow User A
      });
      await db.doc('users/private_author_uid').set({
        uid: 'private_author_uid',
        username: 'private_dj',
        is_private: true,
        storyMentionPermission: 'everyone'
      });
      await db.doc('users/nobody_uid').set({
        uid: 'nobody_uid',
        username: 'nobody_user',
        storyMentionPermission: 'nobody'
      });
      await db.doc('users/blocked_uid').set({
        uid: 'blocked_uid',
        username: 'blocked_user',
        storyMentionPermission: 'everyone'
      });

      // Follow relationships:
      // User B follows User A; User B also follows User A in `following/user_b_uid/userFollowing/user_a_uid`
      await db.doc('followers/user_a_uid/userFollowers/user_b_uid').set({ uid: 'user_b_uid' });
      await db.doc('following/user_b_uid/userFollowing/user_a_uid').set({ uid: 'user_a_uid' });

      // User B follows private_author_uid; User C does NOT
      await db.doc('followers/private_author_uid/userFollowers/user_b_uid').set({ uid: 'user_b_uid' });

      // Close friends for User A: only User B
      await db.doc('users/user_a_uid/closeFriends/user_b_uid').set({ uid: 'user_b_uid' });

      // Block: User A blocked blocked_uid
      await db.doc('blocked/user_a_uid/blockedUsers/blocked_uid').set({ uid: 'blocked_uid' });

      // Private account story
      await db.doc('stories/story_private_everyone').set({
        id: 'story_private_everyone',
        authorId: 'private_author_uid',
        audience: 'everyone',
        hiddenFrom: [],
        isArchived: false,
        expiresAt: future24h
      });
    });

    const userADb = testEnv.authenticatedContext('user_a_uid').firestore();
    const userBDb = testEnv.authenticatedContext('user_b_uid').firestore();
    const userCDb = testEnv.authenticatedContext('user_c_uid').firestore();

    // B. Complete @Mention workflow across 3 accounts
    await test('B1. User A publishes followers-only Story and creates structured @Mention for User B', async () => {
      await assertSucceeds(userADb.doc('stories/story_ab_1').set({
        id: 'story_ab_1',
        authorId: 'user_a_uid',
        authorUsername: 'creator_a',
        mediaUrl: 'https://example.com/ab1.jpg',
        audience: 'followers',
        hiddenFrom: [],
        isArchived: false,
        mentionedUserIds: ['user_b_uid'],
        expiresAt: future24h
      }));

      await assertSucceeds(userADb.doc('stories/story_ab_1/mentions/mention_ab_1').set({
        mentionId: 'mention_ab_1',
        storyId: 'story_ab_1',
        authorId: 'user_a_uid',
        mentionedUserId: 'user_b_uid',
        usernameSnapshot: 'follower_b'
      }));

      const mentionSnap = await assertSucceeds(userBDb.doc('stories/story_ab_1/mentions/mention_ab_1').get());
      if (!mentionSnap.exists || mentionSnap.data().mentionedUserId !== 'user_b_uid') {
        throw new Error('Structured mention record missing or mismatched UID');
      }
    });

    await test('B2. User B can open Story, record unique view, and reply; User C is denied access', async () => {
      const storySnap = await assertSucceeds(userBDb.doc('stories/story_ab_1').get());
      if (!storySnap.exists) throw new Error('User B could not read story');

      await assertSucceeds(userBDb.doc('stories/story_ab_1/views/user_b_uid').set({
        uid: 'user_b_uid',
        username: 'follower_b',
        liked: true,
        reactionEmoji: '🔥'
      }));

      await assertSucceeds(userBDb.doc('storyReplies/reply_ba_1').set({
        id: 'reply_ba_1',
        storyId: 'story_ab_1',
        authorId: 'user_b_uid',
        text: 'Fire set!'
      }));

      await assertFails(userCDb.doc('stories/story_ab_1').get());
      await assertFails(userCDb.doc('stories/story_ab_1/mentions/mention_ab_1').get());
      await assertFails(userCDb.doc('stories/story_ab_1/views/user_c_uid').set({
        uid: 'user_c_uid',
        liked: false
      }));
    });

    // C. Mention privacy & private account restrictions
    await test('C1. Mention permission=following denies mentioning User C (does not follow User A)', async () => {
      await assertFails(userADb.doc('stories/story_ab_1/mentions/mention_c_denied').set({
        mentionId: 'mention_c_denied',
        storyId: 'story_ab_1',
        authorId: 'user_a_uid',
        mentionedUserId: 'user_c_uid',
        usernameSnapshot: 'stranger_c'
      }));
    });

    await test('C2. Mention permission=nobody, blocked, deleted user, and forged authorId are rejected', async () => {
      await assertFails(userADb.doc('stories/story_ab_1/mentions/m_nobody').set({
        mentionId: 'm_nobody',
        storyId: 'story_ab_1',
        authorId: 'user_a_uid',
        mentionedUserId: 'nobody_uid'
      }));
      await assertFails(userADb.doc('stories/story_ab_1/mentions/m_blocked').set({
        mentionId: 'm_blocked',
        storyId: 'story_ab_1',
        authorId: 'user_a_uid',
        mentionedUserId: 'blocked_uid'
      }));
      await assertFails(userADb.doc('stories/story_ab_1/mentions/m_deleted').set({
        mentionId: 'm_deleted',
        storyId: 'story_ab_1',
        authorId: 'user_a_uid',
        mentionedUserId: 'deleted_nonexistent_uid'
      }));
      await assertFails(userCDb.doc('stories/story_ab_1/mentions/m_forged').set({
        mentionId: 'm_forged',
        storyId: 'story_ab_1',
        authorId: 'user_a_uid',
        mentionedUserId: 'user_b_uid'
      }));
    });

    await test('C3. Private account (is_private=true) restricts even audience=everyone stories to followers', async () => {
      await assertSucceeds(userBDb.doc('stories/story_private_everyone').get());
      await assertFails(userCDb.doc('stories/story_private_everyone').get());
    });

    // F. Interactive stickers persistence & duplicate vote rejection
    await test('F1. Poll/Quiz allow single deterministic vote and reject duplicate/non-deterministic vote IDs', async () => {
      await assertSucceeds(userBDb.doc('stories/story_ab_1/responses/poll1_user_b_uid').set({
        id: 'poll1_user_b_uid',
        storyId: 'story_ab_1',
        stickerId: 'poll1',
        stickerType: 'poll',
        responderUid: 'user_b_uid',
        selectedOptionIndex: 0
      }));

      // Duplicate vote with different doc ID must be rejected
      await assertFails(userBDb.doc('stories/story_ab_1/responses/poll1_user_b_uid_dup').set({
        id: 'poll1_user_b_uid_dup',
        storyId: 'story_ab_1',
        stickerId: 'poll1',
        stickerType: 'poll',
        responderUid: 'user_b_uid',
        selectedOptionIndex: 1
      }));

      // Unauthorized User C cannot vote
      await assertFails(userCDb.doc('stories/story_ab_1/responses/poll1_user_c_uid').set({
        id: 'poll1_user_c_uid',
        storyId: 'story_ab_1',
        stickerId: 'poll1',
        stickerType: 'poll',
        responderUid: 'user_c_uid',
        selectedOptionIndex: 1
      }));
    });

    // G. Story lifecycle: expiry, archive, highlights, deletion
    await test('G1. Highlights creation/editing by owner and rejection of non-owner edits', async () => {
      await assertSucceeds(userADb.doc('storyHighlights/hl_a_1').set({
        id: 'hl_a_1',
        ownerId: 'user_a_uid',
        title: 'Afterhours',
        storyIds: ['story_ab_1']
      }));
      await assertSucceeds(userADb.doc('storyHighlights/hl_a_1').update({
        title: 'Afterhours 2026'
      }));
      await assertFails(userCDb.doc('storyHighlights/hl_a_1').update({
        title: 'Tampered'
      }));
    });

    await test('G2. Story expiry and deletion revoke non-owner access while preserving owner archive/cleanup', async () => {
      await assertSucceeds(userADb.doc('stories/story_expired_test').set({
        id: 'story_expired_test',
        authorId: 'user_a_uid',
        audience: 'everyone',
        isArchived: false,
        expiresAt: past1h
      }));
      await assertFails(userBDb.doc('stories/story_expired_test').get());
      await assertSucceeds(userADb.doc('stories/story_expired_test').get());

      await assertSucceeds(userADb.doc('stories/story_ab_1').delete());
      const deletedSnap = await assertSucceeds(userBDb.doc('stories/story_ab_1').get());
      if (deletedSnap.exists) throw new Error('Deleted story should not exist');
    });
  } finally {
    await testEnv.cleanup();
  }

  console.log(`\nThree-Account Stories E2E Results: ${passed} passed, ${failed} failed`);
  if (failed > 0) process.exit(1);
}

runTests().catch((err) => {
  console.error(err);
  process.exit(1);
});
