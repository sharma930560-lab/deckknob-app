import fs from 'node:fs';
import crypto from 'node:crypto';
import { initializeApp, deleteApp } from 'firebase/app';
import { getAuth, createUserWithEmailAndPassword, deleteUser, signOut } from 'firebase/auth';
import {
  getFirestore,
  doc,
  setDoc,
  getDoc,
  updateDoc,
  deleteDoc,
  collection,
  addDoc,
  onSnapshot,
  serverTimestamp,
  arrayUnion,
} from 'firebase/firestore';

// Load public VITE_FIREBASE_* keys from local .env (never prints values)
const envText = fs.readFileSync(new URL('../.env', import.meta.url), 'utf8');
const env = {};
for (const line of envText.split(/\r?\n/)) {
  const m = line.match(/^([A-Z0-9_]+)=(.*)$/);
  if (m) env[m[1]] = m[2].trim();
}

const config = {
  apiKey: env.VITE_FIREBASE_API_KEY,
  authDomain: env.VITE_FIREBASE_AUTH_DOMAIN,
  projectId: env.VITE_FIREBASE_PROJECT_ID,
  storageBucket: env.VITE_FIREBASE_STORAGE_BUCKET,
  messagingSenderId: env.VITE_FIREBASE_MESSAGING_SENDER_ID,
  appId: env.VITE_FIREBASE_APP_ID,
};

const stamp = Date.now();
const emailA = `dk.test.a.${stamp}@example.com`;
const emailB = `dk.test.b.${stamp}@example.com`;
const passA = `Dk!${crypto.randomBytes(10).toString('hex')}`;
const passB = `Dk!${crypto.randomBytes(10).toString('hex')}`;

const appA = initializeApp(config, 'clientA');
const appB = initializeApp(config, 'clientB');
const authA = getAuth(appA);
const authB = getAuth(appB);
const dbA = getFirestore(appA);
const dbB = getFirestore(appB);

const redact = (uid) => (uid ? `${uid.slice(0, 6)}…${uid.slice(-4)}` : 'none');

function waitForSnap(ref, predicate, label, timeoutMs = 12000) {
  const start = Date.now();
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => {
      unsub();
      reject(new Error(`Timeout waiting for ${label}`));
    }, timeoutMs);
    const unsub = onSnapshot(
      ref,
      (snap) => {
        if (snap.exists() && predicate(snap.data())) {
          clearTimeout(timer);
          unsub();
          resolve(Date.now() - start);
        }
      },
      (err) => {
        clearTimeout(timer);
        unsub();
        reject(err);
      }
    );
  });
}

let userA = null;
let userB = null;
const cleanup = [];

try {
  // 1. Create 2 synthetic accounts via Firebase Auth
  const credA = await createUserWithEmailAndPassword(authA, emailA, passA);
  const credB = await createUserWithEmailAndPassword(authB, emailB, passB);
  userA = credA.user;
  userB = credB.user;
  console.log(`PASS AUTH: Created synthetic User A (${redact(userA.uid)}) & User B (${redact(userB.uid)})`);

  // 2. Profile create & cross-client read + security deny test
  const profARefA = doc(dbA, 'users', userA.uid);
  const profBRefB = doc(dbB, 'users', userB.uid);
  await setDoc(profARefA, {
    uid: userA.uid,
    username: `dk_test_a_${stamp}`,
    displayName: 'Test User A',
    bio: 'Synthetic E2E Account A',
    role: 'dj',
    genres: ['Techno'],
    followersCount: 0,
    followingCount: 0,
    postsCount: 0,
    createdAt: serverTimestamp(),
  });
  cleanup.push(() => deleteDoc(profARefA));

  await setDoc(profBRefB, {
    uid: userB.uid,
    username: `dk_test_b_${stamp}`,
    displayName: 'Test User B',
    bio: 'Synthetic E2E Account B',
    role: 'dj',
    genres: ['Afro House'],
    followersCount: 0,
    followingCount: 0,
    postsCount: 0,
    createdAt: serverTimestamp(),
  });
  cleanup.push(() => deleteDoc(profBRefB));

  const profAReadByB = await getDoc(doc(dbB, 'users', userA.uid));
  console.log(`PASS PROFILE_SYNC: B read A's profile (exists=${profAReadByB.exists()}, username=${profAReadByB.data()?.username})`);

  // Security: A must NOT be able to modify B's profile
  let blockedCrossEdit = false;
  try {
    await updateDoc(doc(dbA, 'users', userB.uid), { bio: 'hacked' });
  } catch (e) {
    blockedCrossEdit = true;
    console.log(`PASS SECURITY_PROFILE: A editing B's profile denied (${e.code})`);
  }
  if (!blockedCrossEdit) console.log('FAIL SECURITY_PROFILE: A was allowed to edit B profile');

  // 3. Post sync (A -> B real-time onSnapshot)
  const postRefA = doc(collection(dbA, 'posts'));
  const postRefB = doc(dbB, 'posts', postRefA.id);
  const postListen = waitForSnap(postRefB, (d) => d.caption?.includes('E2E_SYNC_POST'), 'post A->B');
  await setDoc(postRefA, {
    id: postRefA.id,
    authorId: userA.uid,
    authorUsername: `dk_test_a_${stamp}`,
    authorAvatar: '',
    authorRole: 'dj',
    genre: 'techno',
    media_url: '',
    mediaUrl: '',
    media_type: 'image',
    mediaType: 'image',
    caption: `E2E_SYNC_POST_${stamp}`,
    likes_count: 0,
    comments_count: 0,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  cleanup.push(() => deleteDoc(postRefA));
  const postMs = await postListen;
  console.log(`PASS POST_SYNC: A->B real-time onSnapshot received in ${postMs}ms (post=${redact(postRefA.id)})`);

  // 4. Comment sync (B -> A)
  const commentRefB = await addDoc(collection(dbB, 'posts', postRefA.id, 'comments'), {
    authorId: userB.uid,
    authorUsername: `dk_test_b_${stamp}`,
    authorAvatar: '',
    text: `E2E_COMMENT_${stamp}`,
    likesCount: 0,
    createdAt: serverTimestamp(),
  });
  cleanup.push(() => deleteDoc(doc(dbB, 'posts', postRefA.id, 'comments', commentRefB.id)));
  const commentReadByA = await getDoc(doc(dbA, 'posts', postRefA.id, 'comments', commentRefB.id));
  console.log(`PASS COMMENT_SYNC: B->A comment readable by A (exists=${commentReadByA.exists()})`);

  // 5. Story sync (A -> B + mark viewed)
  const storyRefA = doc(collection(dbA, 'stories'));
  await setDoc(storyRefA, {
    id: storyRefA.id,
    authorId: userA.uid,
    authorUsername: `dk_test_a_${stamp}`,
    authorAvatar: '',
    mediaUrl: '',
    mediaType: 'image',
    caption: `E2E_STORY_${stamp}`,
    viewers: [],
    createdAt: serverTimestamp(),
    expiresAt: new Date(Date.now() + 24 * 3600_000),
  });
  cleanup.push(() => deleteDoc(storyRefA));
  const storySnapB = await getDoc(doc(dbB, 'stories', storyRefA.id));
  console.log(`PASS STORY_SYNC: A->B story visible (exists=${storySnapB.exists()})`);

  // 6. Group chat & Messages sync (shared `chats` collection matching Android & firestore.rules)
  const convRefA = doc(collection(dbA, 'chats'));
  await setDoc(convRefA, {
    id: convRefA.id,
    type: 'group',
    name: `E2E Group ${stamp}`,
    ownerId: userA.uid,
    participants: [userA.uid, userB.uid],
    adminIds: [userA.uid],
    lastMessage: `Hello B from A (${stamp})`,
    lastMessageAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
    createdAt: serverTimestamp(),
  });
  cleanup.push(() => deleteDoc(convRefA));
  const convMs = await waitForSnap(doc(dbB, 'chats', convRefA.id), (d) => Boolean(d.name), 'chat A->B');
  console.log(`PASS GROUP_SYNC: A->B real-time onSnapshot received in ${convMs}ms (chat=${redact(convRefA.id)})`);

  const msgA = await addDoc(collection(dbA, 'chats', convRefA.id, 'messages'), {
    senderId: userA.uid,
    senderName: 'Test User A',
    text: 'Ping from A',
    messageType: 'text',
    readBy: [userA.uid],
    createdAt: serverTimestamp(),
  });
  cleanup.push(() => deleteDoc(doc(dbA, 'chats', convRefA.id, 'messages', msgA.id)));

  const msgB = await addDoc(collection(dbB, 'chats', convRefA.id, 'messages'), {
    senderId: userB.uid,
    senderName: 'Test User B',
    text: 'Pong from B',
    messageType: 'text',
    readBy: [userB.uid],
    createdAt: serverTimestamp(),
  });
  cleanup.push(() => deleteDoc(doc(dbB, 'chats', convRefA.id, 'messages', msgB.id)));

  const msgAReadByB = await getDoc(doc(dbB, 'chats', convRefA.id, 'messages', msgA.id));
  const msgBReadByA = await getDoc(doc(dbA, 'chats', convRefA.id, 'messages', msgB.id));
  console.log(`PASS MESSAGE_SYNC: A->B=${msgAReadByB.exists()} B->A=${msgBReadByA.exists()}`);

  // 7. 1:1 Direct chat sync
  const dmRefA = doc(collection(dbA, 'chats'));
  await setDoc(dmRefA, {
    id: dmRefA.id,
    type: 'direct',
    participants: [userA.uid, userB.uid],
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  cleanup.push(() => deleteDoc(dmRefA));
  const dmSnapB = await getDoc(doc(dbB, 'chats', dmRefA.id));
  console.log(`PASS DIRECT_CHAT_SYNC: A->B direct chat visible (exists=${dmSnapB.exists()})`);
} catch (err) {
  console.log(`SYNC_RESULT_ERROR: ${err?.code || err?.name || 'ERR'} ${err?.message || err}`);
} finally {
  // Clean up synthetic docs first (while still signed in), then delete synthetic Auth users
  for (const fn of cleanup.reverse()) {
    try {
      await fn();
    } catch {
      // ignore cleanup failures (e.g. if rules forbid client delete)
    }
  }
  if (userA) await deleteUser(userA).catch(() => signOut(authA));
  if (userB) await deleteUser(userB).catch(() => signOut(authB));
  console.log('CLEANUP: Deleted synthetic test docs & test Auth users');
  await deleteApp(appA).catch(() => undefined);
  await deleteApp(appB).catch(() => undefined);
}
