/**
 * DECKKNOB — Stories, Close Friends, Mentions, Views, Responses & Highlights Security Tests
 */
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PROJECT_ID = 'deckknob-stories-security-test';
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
  const future = new Date(now.getTime() + 24 * 60 * 60 * 1000);
  const past = new Date(now.getTime() - 60 * 60 * 1000);

  try {
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const db = context.firestore();

      // Users
      await db.doc('users/author_uid').set({
        uid: 'author_uid',
        username: 'author_dj',
        storyMentionPermission: 'everyone'
      });
      await db.doc('users/follower_uid').set({
        uid: 'follower_uid',
        username: 'follower_fan',
        storyMentionPermission: 'everyone'
      });
      await db.doc('users/close_uid').set({
        uid: 'close_uid',
        username: 'close_pal',
        storyMentionPermission: 'following'
      });
      await db.doc('users/stranger_uid').set({
        uid: 'stranger_uid',
        username: 'stranger_user',
        storyMentionPermission: 'nobody'
      });
      await db.doc('users/blocked_uid').set({
        uid: 'blocked_uid',
        username: 'blocked_user',
        storyMentionPermission: 'everyone'
      });
      await db.doc('users/hidden_uid').set({
        uid: 'hidden_uid',
        username: 'hidden_user',
        storyMentionPermission: 'everyone'
      });

      // Follow graph: follower_uid and close_uid follow author_uid
      await db.doc('followers/author_uid/userFollowers/follower_uid').set({ uid: 'follower_uid' });
      await db.doc('followers/author_uid/userFollowers/close_uid').set({ uid: 'close_uid' });

      // Close friends: close_uid is in author_uid's closeFriends
      await db.doc('users/author_uid/closeFriends/close_uid').set({ uid: 'close_uid' });

      // Block graph: author_uid blocked blocked_uid
      await db.doc('blocked/author_uid/blockedUsers/blocked_uid').set({ uid: 'blocked_uid' });

      // Stories
      await db.doc('stories/story_everyone').set({
        id: 'story_everyone',
        authorId: 'author_uid',
        mediaUrl: 'https://example.com/1.jpg',
        audience: 'everyone',
        hiddenFrom: ['hidden_uid'],
        isArchived: false,
        expiresAt: future
      });

      await db.doc('stories/story_followers').set({
        id: 'story_followers',
        authorId: 'author_uid',
        mediaUrl: 'https://example.com/2.jpg',
        audience: 'followers',
        hiddenFrom: [],
        isArchived: false,
        expiresAt: future
      });

      await db.doc('stories/story_close').set({
        id: 'story_close',
        authorId: 'author_uid',
        mediaUrl: 'https://example.com/3.jpg',
        audience: 'close_friends',
        hiddenFrom: [],
        isArchived: false,
        expiresAt: future
      });

      await db.doc('stories/story_expired').set({
        id: 'story_expired',
        authorId: 'author_uid',
        mediaUrl: 'https://example.com/4.jpg',
        audience: 'everyone',
        hiddenFrom: [],
        isArchived: false,
        expiresAt: past
      });

      await db.doc('stories/story_archived').set({
        id: 'story_archived',
        authorId: 'author_uid',
        mediaUrl: 'https://example.com/5.jpg',
        audience: 'everyone',
        hiddenFrom: [],
        isArchived: true,
        expiresAt: future
      });

      // Highlight
      await db.doc('storyHighlights/hl_1').set({
        id: 'hl_1',
        ownerId: 'author_uid',
        title: 'Best Sets',
        storyIds: ['story_archived']
      });
    });

    const authorDb = testEnv.authenticatedContext('author_uid').firestore();
    const followerDb = testEnv.authenticatedContext('follower_uid').firestore();
    const closeDb = testEnv.authenticatedContext('close_uid').firestore();
    const strangerDb = testEnv.authenticatedContext('stranger_uid').firestore();
    const blockedDb = testEnv.authenticatedContext('blocked_uid').firestore();
    const hiddenDb = testEnv.authenticatedContext('hidden_uid').firestore();

    // 1. Audience privacy
    await test('Everyone story is readable by stranger', async () => {
      await assertSucceeds(strangerDb.doc('stories/story_everyone').get());
    });

    await test('Everyone story is NOT readable by hiddenFrom user', async () => {
      await assertFails(hiddenDb.doc('stories/story_everyone').get());
    });

    await test('Everyone story is NOT readable by blocked user', async () => {
      await assertFails(blockedDb.doc('stories/story_everyone').get());
    });

    await test('Followers story is readable by follower', async () => {
      await assertSucceeds(followerDb.doc('stories/story_followers').get());
    });

    await test('Followers story is NOT readable by stranger', async () => {
      await assertFails(strangerDb.doc('stories/story_followers').get());
    });

    await test('Close Friends story is readable by close friend', async () => {
      await assertSucceeds(closeDb.doc('stories/story_close').get());
    });

    await test('Close Friends story is NOT readable by regular follower', async () => {
      await assertFails(followerDb.doc('stories/story_close').get());
    });

    await test('Expired story is NOT readable by non-owner', async () => {
      await assertFails(followerDb.doc('stories/story_expired').get());
    });

    await test('Expired story IS readable by owner', async () => {
      await assertSucceeds(authorDb.doc('stories/story_expired').get());
    });

    await test('Archived story is NOT readable by non-owner', async () => {
      await assertFails(followerDb.doc('stories/story_archived').get());
    });

    await test('Archived story IS readable by owner', async () => {
      await assertSucceeds(authorDb.doc('stories/story_archived').get());
    });

    await test('Non-owner cannot create story with spoofed authorId', async () => {
      await assertFails(strangerDb.doc('stories/spoof_story').set({
        id: 'spoof_story',
        authorId: 'author_uid',
        mediaUrl: 'https://example.com/spoof.jpg',
        audience: 'everyone',
        isArchived: false,
        expiresAt: future
      }));
    });

    // 2. Views subcollection
    await test('Permitted viewer can record own view', async () => {
      await assertSucceeds(followerDb.doc('stories/story_everyone/views/follower_uid').set({
        uid: 'follower_uid',
        liked: true
      }));
    });

    await test('Viewer cannot spoof another user view doc', async () => {
      await assertFails(strangerDb.doc('stories/story_everyone/views/follower_uid').set({
        uid: 'follower_uid',
        liked: true
      }));
    });

    await test('Story owner can read viewer records', async () => {
      await assertSucceeds(authorDb.doc('stories/story_everyone/views/follower_uid').get());
    });

    await test('Other users cannot read someone else view record', async () => {
      await assertFails(strangerDb.doc('stories/story_everyone/views/follower_uid').get());
    });

    // 3. Responses subcollection
    await test('Permitted viewer can submit sticker response with own uid', async () => {
      await assertSucceeds(followerDb.doc('stories/story_everyone/responses/poll1_follower_uid').set({
        id: 'poll1_follower_uid',
        storyId: 'story_everyone',
        stickerId: 'poll1',
        stickerType: 'poll',
        responderUid: 'follower_uid',
        selectedOptionIndex: 0
      }));
    });

    await test('Viewer cannot spoof responderUid in sticker response', async () => {
      await assertFails(strangerDb.doc('stories/story_everyone/responses/poll1_spoof').set({
        id: 'poll1_spoof',
        storyId: 'story_everyone',
        stickerId: 'poll1',
        stickerType: 'poll',
        responderUid: 'follower_uid',
        selectedOptionIndex: 0
      }));
    });

    // 4. Mentions subcollection
    await test('Author can create mention for user with permission=everyone', async () => {
      await assertSucceeds(authorDb.doc('stories/story_everyone/mentions/m1').set({
        mentionId: 'm1',
        storyId: 'story_everyone',
        authorId: 'author_uid',
        mentionedUserId: 'follower_uid',
        usernameSnapshot: 'follower_fan'
      }));
    });

    await test('Author CANNOT create mention for user with permission=nobody', async () => {
      await assertFails(authorDb.doc('stories/story_everyone/mentions/m_nobody').set({
        mentionId: 'm_nobody',
        storyId: 'story_everyone',
        authorId: 'author_uid',
        mentionedUserId: 'stranger_uid',
        usernameSnapshot: 'stranger_user'
      }));
    });

    await test('Author CANNOT create mention for blocked user', async () => {
      await assertFails(authorDb.doc('stories/story_everyone/mentions/m_blocked').set({
        mentionId: 'm_blocked',
        storyId: 'story_everyone',
        authorId: 'author_uid',
        mentionedUserId: 'blocked_uid',
        usernameSnapshot: 'blocked_user'
      }));
    });

    await test('Non-author cannot create mention on another author story', async () => {
      await assertFails(followerDb.doc('stories/story_everyone/mentions/m_spoof').set({
        mentionId: 'm_spoof',
        storyId: 'story_everyone',
        authorId: 'follower_uid',
        mentionedUserId: 'close_uid',
        usernameSnapshot: 'close_pal'
      }));
    });

    // 5. Close Friends list
    await test('Owner can manage own closeFriends list', async () => {
      await assertSucceeds(authorDb.doc('users/author_uid/closeFriends/follower_uid').set({
        uid: 'follower_uid'
      }));
    });

    await test('Other user cannot read or write owner closeFriends list', async () => {
      await assertFails(followerDb.doc('users/author_uid/closeFriends/close_uid').get());
      await assertFails(strangerDb.doc('users/author_uid/closeFriends/stranger_uid').set({
        uid: 'stranger_uid'
      }));
    });

    // 6. Highlights
    await test('Non-blocked user can read highlights, non-owner cannot mutate', async () => {
      await assertSucceeds(followerDb.doc('storyHighlights/hl_1').get());
      await assertFails(followerDb.doc('storyHighlights/hl_1').update({ title: 'Hacked' }));
    });
  } finally {
    await testEnv.cleanup();
  }

  console.log(`\nStories Security Suite Results: ${passed} passed, ${failed} failed`);
  if (failed > 0) process.exit(1);
}

runTests().catch((err) => {
  console.error(err);
  process.exit(1);
});
