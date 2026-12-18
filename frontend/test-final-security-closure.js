import { readFileSync } from 'node:fs';
import { strict as assert } from 'node:assert';
import {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} from '@firebase/rules-unit-testing';
import {
  doc,
  getDoc,
  getDocs,
  setDoc,
  updateDoc,
  deleteDoc,
  collection,
  query,
  where,
  Timestamp,
} from 'firebase/firestore';

const PROJECT_ID = 'deckknob-684f7';
const firestoreRules = readFileSync('firestore.rules', 'utf8');

let testEnv;
let passed = 0;
let failed = 0;

async function check(name, fn) {
  try {
    await fn();
    passed++;
    console.log(`PASS: ${name}`);
  } catch (err) {
    failed++;
    console.error(`FAIL: ${name} -> ${err?.message || err}`);
  }
}

async function run() {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules: firestoreRules,
      host: '127.0.0.1',
      port: 8080,
    },
  });

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, 'users', 'userA'), { username: 'user_a', isAdmin: false, is_private: false });
    await setDoc(doc(db, 'users', 'userB'), { username: 'user_b', isAdmin: false, is_private: false });
    await setDoc(doc(db, 'users', 'userC'), { username: 'user_c', isAdmin: false, is_private: false });
    await setDoc(doc(db, 'followers', 'userA', 'userFollowers', 'userB'), { uid: 'userB' });
    await setDoc(doc(db, 'following', 'userB', 'userFollowing', 'userA'), { uid: 'userA' });

    const future = Timestamp.fromMillis(Date.now() + 3600_000);
    await setDoc(doc(db, 'stories', 'storyA_public'), {
      authorId: 'userA',
      audience: 'everyone',
      expiresAt: future,
      isArchived: false,
    });
    await setDoc(doc(db, 'stories', 'storyA_followers'), {
      authorId: 'userA',
      audience: 'followers',
      expiresAt: future,
      isArchived: false,
    });
    await setDoc(doc(db, 'events', 'evt_active'), {
      authorId: 'userA',
      title: 'Active Night',
      status: 'scheduled',
      attendees: ['userA'],
    });
    await setDoc(doc(db, 'events', 'evt_expired'), {
      authorId: 'userA',
      title: 'Past Night',
      status: 'expired',
      attendees: ['userA'],
    });
    await setDoc(doc(db, 'chats', 'group_ab'), {
      type: 'group',
      name: 'DJ Crew',
      ownerId: 'userA',
      adminIds: ['userA'],
      participants: ['userA', 'userB'],
    });
    await setDoc(doc(db, 'chats', 'group_ab', 'members', 'userA'), { uid: 'userA', role: 'owner' });
    await setDoc(doc(db, 'chats', 'group_ab', 'members', 'userB'), { uid: 'userB', role: 'member' });
    await setDoc(doc(db, 'chats', 'group_ab', 'messages', 'msg_1'), {
      senderId: 'userA',
      text: 'Hello crew',
      expiryMode: 'none',
    });
    await setDoc(doc(db, 'chats', 'group_ab', 'privateMedia', 'pm_1'), {
      mediaUrl: 'https://private.example/secret.jpg',
    });
  });

  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const dbA = testEnv.authenticatedContext('userA').firestore();
  const dbB = testEnv.authenticatedContext('userB').firestore();
  const dbC = testEnv.authenticatedContext('userC').firestore();

  // 1. FINDING-FS-01: storyReplies privacy
  await check('FS-01: User B creates reply on User A story', async () => {
    await assertSucceeds(setDoc(doc(dbB, 'storyReplies', 'reply_1'), {
      storyId: 'storyA_public',
      storyAuthorId: 'userA',
      authorId: 'userB',
      text: 'Fire set!',
    }));
  });
  await check('FS-01: User A (story author) reads User B reply', async () => {
    await assertSucceeds(getDoc(doc(dbA, 'storyReplies', 'reply_1')));
  });
  await check('FS-01: User B (reply author) reads own reply', async () => {
    await assertSucceeds(getDoc(doc(dbB, 'storyReplies', 'reply_1')));
  });
  await check('FS-01: User C cannot read User B reply', async () => {
    await assertFails(getDoc(doc(dbC, 'storyReplies', 'reply_1')));
  });
  await check('FS-01: User C collection query on storyReplies denied', async () => {
    await assertFails(getDocs(query(collection(dbC, 'storyReplies'), where('storyId', '==', 'storyA_public'))));
  });
  await check('FS-01: Unauthenticated read on storyReplies denied', async () => {
    await assertFails(getDoc(doc(unauthDb, 'storyReplies', 'reply_1')));
  });
  await check('FS-01: User C cannot update or delete User B reply', async () => {
    await assertFails(updateDoc(doc(dbC, 'storyReplies', 'reply_1'), { text: 'Tampered' }));
    await assertFails(deleteDoc(doc(dbC, 'storyReplies', 'reply_1')));
  });
  await check('FS-01: User C cannot spoof storyAuthorId on create', async () => {
    await assertFails(setDoc(doc(dbC, 'storyReplies', 'reply_spoof'), {
      storyId: 'storyA_public',
      storyAuthorId: 'userC',
      authorId: 'userC',
      text: 'Spoofed',
    }));
  });

  // 2. FINDING-FS-02: notifications sender spoofing
  await check('FS-02: User B creates valid follow notification to User A', async () => {
    await assertSucceeds(setDoc(doc(dbB, 'notifications', 'notif_1'), {
      targetUid: 'userA',
      recipientId: 'userA',
      senderId: 'userB',
      type: 'follow',
      message: 'Started following you',
    }));
  });
  await check('FS-02: User C cannot spoof senderId=userB', async () => {
    await assertFails(setDoc(doc(dbC, 'notifications', 'notif_spoof1'), {
      targetUid: 'userA',
      senderId: 'userB',
      type: 'follow',
    }));
  });
  await check('FS-02: User C cannot send conflicting fromUid/senderId', async () => {
    await assertFails(setDoc(doc(dbC, 'notifications', 'notif_spoof2'), {
      targetUid: 'userA',
      fromUid: 'userC',
      senderId: 'userB',
      type: 'mention',
    }));
  });
  await check('FS-02: User C cannot create disallowed notification type', async () => {
    await assertFails(setDoc(doc(dbC, 'notifications', 'notif_badtype'), {
      targetUid: 'userA',
      senderId: 'userC',
      type: 'system_admin_override',
    }));
  });
  await check('FS-02: User C cannot read or delete User A notification', async () => {
    await assertFails(getDoc(doc(dbC, 'notifications', 'notif_1')));
    await assertFails(deleteDoc(doc(dbC, 'notifications', 'notif_1')));
  });

  // 3. FINDING-FS-03: storyTags, storyAnalytics, storyViews, follows
  await check('FS-03: User C cannot tamper with storyTags, storyAnalytics, storyViews, follows', async () => {
    await assertSucceeds(setDoc(doc(dbA, 'storyTags', 'tag_1'), { authorId: 'userA', tag: 'techno' }));
    await assertFails(updateDoc(doc(dbC, 'storyTags', 'tag_1'), { tag: 'spam' }));
    await assertSucceeds(setDoc(doc(dbA, 'storyAnalytics', 'storyA_public'), { authorId: 'userA', views: 1 }));
    await assertFails(setDoc(doc(dbC, 'storyAnalytics', 'storyA_public'), { authorId: 'userA', views: 9999 }));
    await assertSucceeds(setDoc(doc(dbB, 'storyViews', 'view_b'), { viewerUid: 'userB', storyAuthorId: 'userA' }));
    await assertFails(getDoc(doc(dbC, 'storyViews', 'view_b')));
    await assertFails(setDoc(doc(dbC, 'storyViews', 'view_spoof'), { viewerUid: 'userB' }));
    await assertSucceeds(setDoc(doc(dbB, 'follows', 'b_follows_a'), { followerId: 'userB', followingId: 'userA' }));
    await assertFails(deleteDoc(doc(dbC, 'follows', 'b_follows_a')));
  });

  // 4. FINDING-FS-04: events RSVP & expired event visibility
  await check('FS-04: User B self-RSVP allowed, attendee overwrite blocked', async () => {
    await assertSucceeds(updateDoc(doc(dbB, 'events', 'evt_active'), { attendees: ['userA', 'userB'] }));
    await assertFails(updateDoc(doc(dbC, 'events', 'evt_active'), { attendees: ['userC'] }));
  });
  await check('FS-04: Expired event hidden from User B/C, visible to owner User A', async () => {
    await assertFails(getDoc(doc(dbB, 'events', 'evt_expired')));
    await assertFails(getDoc(doc(dbC, 'events', 'evt_expired')));
    await assertSucceeds(getDoc(doc(dbA, 'events', 'evt_expired')));
  });

  // 5. Profiles, Stories, Groups, DMs, privateMedia
  await check('Profiles: User B cannot escalate isAdmin or edit User A', async () => {
    await assertFails(updateDoc(doc(dbB, 'users', 'userB'), { isAdmin: true }));
    await assertFails(updateDoc(doc(dbB, 'users', 'userA'), { bio: 'Hacked' }));
  });
  await check('Stories: Followers-only story readable by User B, denied to User C', async () => {
    await assertSucceeds(getDoc(doc(dbB, 'stories', 'storyA_followers')));
    await assertFails(getDoc(doc(dbC, 'stories', 'storyA_followers')));
  });
  await check('Groups: User C cannot read group, messages, or privateMedia; User B cannot self-promote', async () => {
    await assertFails(getDoc(doc(dbC, 'chats', 'group_ab')));
    await assertFails(getDoc(doc(dbC, 'chats', 'group_ab', 'messages', 'msg_1')));
    await assertFails(getDoc(doc(dbA, 'chats', 'group_ab', 'privateMedia', 'pm_1')));
    await assertFails(updateDoc(doc(dbB, 'chats', 'group_ab', 'members', 'userB'), { role: 'admin' }));
  });

  // 6. Central Update Policy (app_config/android)
  await check('Update Policy: public read allowed; non-admin write denied; admin valid write allowed', async () => {
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), 'app_config', 'android'), {
        minSupportedVersionCode: 4,
        latestVersionCode: 6,
        mandatoryUpdate: false,
        enabled: true,
      });
      await setDoc(doc(ctx.firestore(), 'users', 'adminUser'), { username: 'admin', isAdmin: true });
    });
    const dbAdmin = testEnv.authenticatedContext('adminUser').firestore();
    await assertSucceeds(getDoc(doc(unauthDb, 'app_config', 'android')));
    await assertFails(updateDoc(doc(unauthDb, 'app_config', 'android'), { forceUpdate: true }));
    await assertFails(updateDoc(doc(dbB, 'app_config', 'android'), { minSupportedVersionCode: 99, mandatoryUpdate: true }));
    await assertFails(updateDoc(doc(dbAdmin, 'app_config', 'android'), { updateUrl: 'http://insecure.example/app.apk' }));
    await assertFails(updateDoc(doc(dbAdmin, 'app_config', 'android'), { minSupportedVersionCode: 0 }));
    await assertFails(updateDoc(doc(dbAdmin, 'app_config', 'android'), { minSupportedVersionCode: '99' }));
    await assertFails(deleteDoc(doc(dbAdmin, 'app_config', 'android')));
    await assertSucceeds(updateDoc(doc(dbAdmin, 'app_config', 'android'), { minSupportedVersionCode: 6, mandatoryUpdate: false }));
  });

  await testEnv.cleanup();
  console.log(`\nSUMMARY: passed=${passed} failed=${failed}`);
  if (failed > 0) process.exit(1);
}

run().catch((err) => {
  console.error(err);
  process.exit(1);
});
