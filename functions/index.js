const admin = require('firebase-admin');
const { setGlobalOptions } = require('firebase-functions/v2');
const { onDocumentCreated, onDocumentUpdated } = require('firebase-functions/v2/firestore');
const logger = require('firebase-functions/logger');
const { FieldValue } = require('firebase-admin/firestore');

// Co-locate Cloud Functions with Firestore (asia-south1) to minimize latency and cross-region egress
setGlobalOptions({ region: 'asia-south1', maxInstances: 20 });

if (!admin.apps.length) {
  admin.initializeApp();
}

const db = admin.firestore();

const INVALID_TOKEN_CODES = new Set([
  'messaging/registration-token-not-registered',
  'messaging/invalid-registration-token'
]);

const MAX_MULTICAST_BATCH = 500;
const DEDUP_TTL_MS = 7 * 24 * 60 * 60 * 1000; // 7 days for Firestore TTL & opportunistic cleanup
const PROCESSING_LEASE_MS = 5 * 60 * 1000; // 5 minutes stale lease recovery
const DEDUP_CLEANUP_BATCH_SIZE = 20;

function safeString(val, fallback = '') {
  return typeof val === 'string' ? val.trim() : fallback;
}

function clampText(str, maxLen) {
  const s = safeString(str);
  if (s.length <= maxLen) return s;
  return `${s.slice(0, Math.max(0, maxLen - 3))}...`;
}

function sanitizeAvatarUrl(url) {
  const s = safeString(url);
  if (!s || s.length > 500) return '';
  if (!s.startsWith('https://') && !s.startsWith('http://')) return '';
  return s;
}

/**
 * Extracts all unique, non-empty FCM tokens from a Firestore user document.
 */
function extractUserTokens(userData) {
  if (!userData || typeof userData !== 'object') return [];
  const tokens = new Set();
  const single1 = safeString(userData.fcmToken);
  if (single1) tokens.add(single1);
  const single2 = safeString(userData.fcm_token);
  if (single2) tokens.add(single2);
  if (Array.isArray(userData.fcmTokens)) {
    for (const t of userData.fcmTokens) {
      const clean = safeString(t);
      if (clean) tokens.add(clean);
    }
  }
  return Array.from(tokens);
}

/**
 * Builds a validated, size-bounded, data-only FCM payload (strings only) for Android.
 */
function buildDataPayload({
  notificationId,
  type,
  title,
  body,
  targetId = '',
  senderId = '',
  recipientId = '',
  chatId = '',
  groupId = '',
  eventId = '',
  postId = '',
  senderAvatar = ''
}) {
  const cleanTargetId = safeString(targetId);
  return {
    notificationId: safeString(notificationId),
    type: safeString(type, 'unknown'),
    title: clampText(title, 100) || 'DECKKNOB',
    body: clampText(body, 200),
    targetId: cleanTargetId,
    target_id: cleanTargetId,
    senderId: safeString(senderId),
    recipientId: safeString(recipientId),
    chatId: safeString(chatId),
    groupId: safeString(groupId),
    eventId: safeString(eventId),
    postId: safeString(postId),
    senderAvatar: sanitizeAvatarUrl(senderAvatar),
    createdAt: new Date().toISOString()
  };
}

/**
 * Resolves a human-readable display name from a user profile document.
 */
function resolveDisplayName(userData, fallback = 'DECKKNOB Artist') {
  if (!userData || typeof userData !== 'object') return fallback;
  const name = safeString(userData.name);
  if (name) return name;
  const username = safeString(userData.username);
  if (username) return username;
  return fallback;
}

function buildDedupKey(triggerName, eventId, fallbackKey = '') {
  const raw = safeString(eventId) || safeString(fallbackKey);
  if (!raw) return '';
  return `${triggerName}_${raw}`.slice(0, 128);
}

/**
 * Atomically claims a Firestore event key with a 7-day TTL (`expireAt`)
 * and recovers stale `processing` leases (> 5 min) from interrupted executions.
 */
async function claimEventId(dedupKey, firestore = db, nowMs = Date.now()) {
  const cleanId = safeString(dedupKey);
  if (!cleanId) return true;
  const ref = firestore.collection('_fcm_dedup').doc(cleanId);
  try {
    await ref.create({
      status: 'processing',
      processingStartedAtMs: nowMs,
      createdAt: FieldValue.serverTimestamp(),
      expireAt: new Date(nowMs + DEDUP_TTL_MS)
    });
    return true;
  } catch (err) {
    if (err && (err.code === 6 || err.code === 'already-exists' || String(err.message).includes('ALREADY_EXISTS'))) {
      // Check if an interrupted execution left a stale 'processing' lease
      try {
        const snap = await ref.get();
        const existing = snap.exists ? snap.data() : null;
        if (
          existing &&
          existing.status === 'processing' &&
          typeof existing.processingStartedAtMs === 'number' &&
          nowMs - existing.processingStartedAtMs > PROCESSING_LEASE_MS
        ) {
          await ref.update({
            processingStartedAtMs: nowMs,
            expireAt: new Date(nowMs + DEDUP_TTL_MS)
          });
          logger.info('Reclaimed stale processing dedup lease', { dedupKey: cleanId });
          return true;
        }
      } catch (leaseErr) {
        logger.warn('Failed stale lease check', { dedupKey: cleanId, errorCode: leaseErr?.code });
      }
      logger.info('Skipping duplicate Cloud Function event invocation', { dedupKey: cleanId });
      return false;
    }
    logger.warn('Dedup claim failed transiently; proceeding', { dedupKey: cleanId, errorCode: err?.code });
    return true;
  }
}

async function releaseEventClaim(dedupKey, firestore = db) {
  const cleanId = safeString(dedupKey);
  if (!cleanId) return;
  try {
    await firestore.collection('_fcm_dedup').doc(cleanId).delete();
  } catch (err) {
    logger.warn('Failed to release dedup claim', { dedupKey: cleanId, errorCode: err?.code });
  }
}

async function cleanupExpiredDedupBatch(
  firestore = db,
  nowMs = Date.now(),
  batchSize = DEDUP_CLEANUP_BATCH_SIZE
) {
  try {
    const coll = firestore.collection('_fcm_dedup');
    if (typeof coll.where !== 'function') return { deletedCount: 0 };

    const expiredSnap = await coll
      .where('expireAt', '<=', new Date(nowMs))
      .limit(batchSize)
      .get();

    if (!expiredSnap || expiredSnap.empty || !Array.isArray(expiredSnap.docs) || expiredSnap.docs.length === 0) {
      return { deletedCount: 0 };
    }

    // Never delete active in-flight 'processing' claims during retention cleanup
    const deletableDocs = expiredSnap.docs.filter((doc) => {
      const data = typeof doc.data === 'function' ? doc.data() : null;
      return !data || data.status !== 'processing';
    });
    if (deletableDocs.length === 0) {
      return { deletedCount: 0 };
    }

    if (typeof firestore.batch === 'function') {
      const batch = firestore.batch();
      for (const doc of deletableDocs) {
        batch.delete(doc.ref);
      }
      await batch.commit();
    } else {
      await Promise.all(deletableDocs.map((doc) => doc.ref.delete()));
    }
    return { deletedCount: deletableDocs.length };
  } catch (err) {
    logger.warn('Opportunistic _fcm_dedup cleanup failed', { errorCode: err?.code });
    return { deletedCount: 0 };
  }
}

async function completeEventClaim(dedupKey, firestore = db) {
  const cleanId = safeString(dedupKey);
  if (!cleanId) return;
  try {
    await firestore.collection('_fcm_dedup').doc(cleanId).update({
      status: 'completed',
      completedAt: FieldValue.serverTimestamp()
    });
    // Opportunistic bounded retention cleanup so _fcm_dedup stays bounded even without Firestore TTL
    await cleanupExpiredDedupBatch(firestore);
  } catch (err) {
    logger.warn('Failed to mark dedup claim completed', { dedupKey: cleanId, errorCode: err?.code });
  }
}

/**
 * Runs a push dispatch inside a two-phase dedup lease:
 * - Releases the claim if ZERO sends succeeded and transient failures occurred (allowing safe retry).
 * - Completes the claim if >=1 send succeeded or no eligible tokens existed (preventing duplicates).
 */
async function executeWithDedup(dedupKey, dispatchFn, firestore = db) {
  if (!(await claimEventId(dedupKey, firestore))) {
    return { skipped: true, sent: 0, failed: 0, cleaned: 0 };
  }
  let dispatchedAny = false;
  try {
    const result = await dispatchFn();
    dispatchedAny = Boolean(result && result.sent > 0);
    if (result && result.sent === 0 && result.failed > 0) {
      await releaseEventClaim(dedupKey, firestore);
      throw new Error(`All ${result.failed} FCM sends failed; released dedup claim for safe retry`);
    }
    await completeEventClaim(dedupKey, firestore);
    return { skipped: false, ...result };
  } catch (err) {
    if (!dispatchedAny) {
      await releaseEventClaim(dedupKey, firestore);
    }
    throw err;
  }
}

/**
 * Checks whether two users have blocked each other in Firestore.
 */
async function isBlockedEitherWay(uid1, uid2, firestore = db) {
  if (!uid1 || !uid2 || uid1 === uid2) return false;
  try {
    const [b1, b2] = await Promise.all([
      firestore.collection('blocked').doc(uid1).collection('blockedUsers').doc(uid2).get(),
      firestore.collection('blocked').doc(uid2).collection('blockedUsers').doc(uid1).get()
    ]);
    return b1.exists || b2.exists;
  } catch (err) {
    logger.warn('Block check failed; defaulting to safe allow/skip check', { errorCode: err?.code });
    return false;
  }
}

/**
 * Removes expired/unregistered FCM tokens from a user's Firestore document.
 */
async function removeInvalidTokens(uid, badTokens, firestore = db) {
  if (!uid || !badTokens.length) return;
  const userRef = firestore.collection('users').doc(uid);
  const snap = await userRef.get();
  if (!snap.exists) return;

  const data = snap.data() || {};
  const updates = {};
  if (badTokens.includes(data.fcmToken)) updates.fcmToken = FieldValue.delete();
  if (badTokens.includes(data.fcm_token)) updates.fcm_token = FieldValue.delete();
  if (Array.isArray(data.fcmTokens)) {
    updates.fcmTokens = FieldValue.arrayRemove(...badTokens);
  }
  if (Object.keys(updates).length > 0) {
    updates.updatedAt = FieldValue.serverTimestamp();
    await userRef.update(updates);
  }
}

/**
 * Sends a data-only FCM notification to one or more recipient UIDs,
 * excluding the sender, honoring preferences & blocks, batching >500 tokens,
 * and cleaning up invalid tokens without logging PII or token values.
 */
async function sendPushToUsers({
  recipientUids,
  excludeUid,
  preferenceKey,
  createDataForRecipient,
  checkBlock = false,
  firestore = db,
  messagingClient = admin.messaging()
}) {
  const uniqueRecipients = Array.from(
    new Set((recipientUids || []).map((u) => safeString(u)).filter((uid) => uid && uid !== excludeUid))
  );
  if (!uniqueRecipients.length) return { sent: 0, failed: 0, cleaned: 0 };

  let totalSent = 0;
  let totalFailed = 0;
  let totalCleaned = 0;

  for (const recipientUid of uniqueRecipients) {
    if (checkBlock && excludeUid) {
      const blocked = await isBlockedEitherWay(excludeUid, recipientUid, firestore);
      if (blocked) continue;
    }

    const userSnap = await firestore.collection('users').doc(recipientUid).get();
    if (!userSnap.exists) continue;
    const userData = userSnap.data() || {};

    if (userData.notifyPush === false) continue;
    if (preferenceKey && userData[preferenceKey] === false) continue;

    const tokens = extractUserTokens(userData);
    if (!tokens.length) continue;

    const data = createDataForRecipient(recipientUid);
    const badTokens = [];

    for (let i = 0; i < tokens.length; i += MAX_MULTICAST_BATCH) {
      const batchTokens = tokens.slice(i, i + MAX_MULTICAST_BATCH);
      try {
        const response = await messagingClient.sendEachForMulticast({
          tokens: batchTokens,
          data,
          android: {
            priority: data.type === 'direct_message' || data.type === 'group_message' ? 'high' : 'normal'
          }
        });

        totalSent += response.successCount;
        totalFailed += response.failureCount;

        response.responses.forEach((res, idx) => {
          if (!res.success && res.error) {
            if (INVALID_TOKEN_CODES.has(res.error.code)) {
              badTokens.push(batchTokens[idx]);
            } else {
              logger.warn('FCM send partial failure', {
                type: data.type,
                errorCode: res.error.code
              });
            }
          }
        });
      } catch (err) {
        totalFailed += batchTokens.length;
        logger.error('FCM multicast batch error', {
          type: data.type,
          errorCode: err?.code || 'unknown'
        });
      }
    }

    if (badTokens.length > 0) {
      await removeInvalidTokens(recipientUid, badTokens, firestore);
      totalCleaned += badTokens.length;
    }
  }

  logger.info('FCM dispatch summary', {
    recipientCount: uniqueRecipients.length,
    totalSent,
    totalFailed,
    totalCleaned
  });

  return { sent: totalSent, failed: totalFailed, cleaned: totalCleaned };
}

/**
 * 1. Direct & Group Messages
 */
exports.onChatMessageCreated = onDocumentCreated('chats/{chatId}/messages/{messageId}', async (event) => {
  const snap = event.data;
  if (!snap) return;

  const { chatId, messageId } = event.params;
  const msg = snap.data() || {};
  const senderId = safeString(msg.senderId);
  const text = safeString(msg.text);
  if (!senderId || !text) return;

  const chatSnap = await db.collection('chats').doc(chatId).get();
  if (!chatSnap.exists) return;
  const chat = chatSnap.data() || {};
  const participants = Array.isArray(chat.participants) ? chat.participants : [];
  if (!participants.includes(senderId)) return;

  let senderName = safeString(msg.senderName);
  let senderAvatar = safeString(msg.senderAvatar);
  if (!senderName) {
    const senderSnap = await db.collection('users').doc(senderId).get();
    senderName = resolveDisplayName(senderSnap.data());
    if (!senderAvatar && senderSnap.exists) {
      senderAvatar = safeString(senderSnap.data()?.profile_pic || senderSnap.data()?.profilePic);
    }
  }

  const isGroup = chat.type === 'group';
  const groupName = safeString(chat.name, 'Group Chat');
  const preview = clampText(text, 140);
  const dedupKey = buildDedupKey('chat_msg', event.id, `${chatId}_${messageId}`);

  await executeWithDedup(dedupKey, () =>
    sendPushToUsers({
      recipientUids: participants,
      excludeUid: senderId,
      preferenceKey: 'notifyDMs',
      checkBlock: !isGroup,
      createDataForRecipient: (recipientUid) =>
        buildDataPayload({
          notificationId: `${chatId}_${messageId}`,
          type: isGroup ? 'group_message' : 'direct_message',
          title: isGroup ? groupName : senderName,
          body: isGroup ? `${senderName}: ${preview}` : preview,
          targetId: isGroup ? chatId : senderId,
          senderId,
          recipientId: recipientUid,
          chatId,
          groupId: isGroup ? chatId : '',
          senderAvatar
        })
    })
  );
});

/**
 * 2. New Follower
 */
exports.onFollowerCreated = onDocumentCreated('followers/{targetUid}/userFollowers/{followerUid}', async (event) => {
  const { targetUid, followerUid } = event.params;
  if (!targetUid || !followerUid || targetUid === followerUid) return;

  const data = event.data?.data() || {};
  let followerName = safeString(data.username || data.name);
  if (!followerName) {
    const followerSnap = await db.collection('users').doc(followerUid).get();
    followerName = resolveDisplayName(followerSnap.data());
  }

  const dedupKey = buildDedupKey('follow', event.id, `${targetUid}_${followerUid}`);
  await executeWithDedup(dedupKey, () =>
    sendPushToUsers({
      recipientUids: [targetUid],
      excludeUid: followerUid,
      preferenceKey: 'notifyActivity',
      checkBlock: true,
      createDataForRecipient: (recipientUid) =>
        buildDataPayload({
          notificationId: `follow_${targetUid}_${followerUid}`,
          type: 'new_follower',
          title: 'New Follower',
          body: `${followerName} started following you`,
          targetId: followerUid,
          senderId: followerUid,
          recipientId: recipientUid
        })
    })
  );
});

/**
 * 3. Post Like
 */
exports.onLikeCreated = onDocumentCreated('likes/{likeId}', async (event) => {
  const like = event.data?.data();
  if (!like || typeof like !== 'object') return;

  const targetType = safeString(like.targetType, 'post');
  const postId = safeString(like.targetId);
  const likerUid = safeString(like.userId);
  if (targetType !== 'post' || !postId || !likerUid) return;

  const postSnap = await db.collection('posts').doc(postId).get();
  if (!postSnap.exists) return;
  const post = postSnap.data() || {};
  const authorId = safeString(post.authorId || post.author_id);
  if (!authorId || authorId === likerUid) return;

  const likerSnap = await db.collection('users').doc(likerUid).get();
  const likerName = resolveDisplayName(likerSnap.data());
  const dedupKey = buildDedupKey('like', event.id, `${postId}_${likerUid}`);

  await executeWithDedup(dedupKey, () =>
    sendPushToUsers({
      recipientUids: [authorId],
      excludeUid: likerUid,
      preferenceKey: 'notifyActivity',
      checkBlock: true,
      createDataForRecipient: (recipientUid) =>
        buildDataPayload({
          notificationId: `like_${postId}_${likerUid}`,
          type: 'post_like',
          title: 'Post Liked',
          body: `${likerName} liked your post`,
          targetId: postId,
          senderId: likerUid,
          recipientId: recipientUid,
          postId
        })
    })
  );
});

/**
 * 4. Post Comment
 */
exports.onPostCommentCreated = onDocumentCreated('posts/{postId}/comments/{commentId}', async (event) => {
  const comment = event.data?.data();
  if (!comment || typeof comment !== 'object') return;

  const { postId, commentId } = event.params;
  const commenterId = safeString(comment.authorId || comment.author_id);
  const text = safeString(comment.text);
  if (!commenterId || !text) return;

  const postSnap = await db.collection('posts').doc(postId).get();
  if (!postSnap.exists) return;
  const post = postSnap.data() || {};
  const postAuthorId = safeString(post.authorId || post.author_id);
  if (!postAuthorId || postAuthorId === commenterId) return;

  const commenterName = safeString(comment.authorUsername || comment.author_username) || 'Someone';
  const preview = clampText(text, 100);
  const dedupKey = buildDedupKey('comment', event.id, `${postId}_${commentId}`);

  await executeWithDedup(dedupKey, () =>
    sendPushToUsers({
      recipientUids: [postAuthorId],
      excludeUid: commenterId,
      preferenceKey: 'notifyActivity',
      checkBlock: true,
      createDataForRecipient: (recipientUid) =>
        buildDataPayload({
          notificationId: `comment_${postId}_${commentId}`,
          type: 'post_comment',
          title: `${commenterName} commented`,
          body: preview,
          targetId: postId,
          senderId: commenterId,
          recipientId: recipientUid,
          postId
        })
    })
  );
});

function hasEventNotificationRelevantChange(before, after) {
  if (!before || !after || after.status === 'trashed') return false;
  return (
    safeString(before.title) !== safeString(after.title) ||
    safeString(before.date) !== safeString(after.date) ||
    safeString(before.time) !== safeString(after.time) ||
    safeString(before.venue) !== safeString(after.venue)
  );
}

/**
 * 5. Event Update (notifies attendees when title, date, time, or venue changes)
 */
exports.onEventUpdated = onDocumentUpdated('events/{eventId}', async (event) => {
  const before = event.data?.before?.data();
  const after = event.data?.after?.data();
  if (!hasEventNotificationRelevantChange(before, after)) return;

  const { eventId } = event.params;
  const attendees = Array.isArray(after.attendees) ? after.attendees : [];
  const authorId = safeString(after.authorId);
  const title = safeString(after.title, 'Event Update');
  const stableEventSuffix = safeString(event.id) || 'update';
  const dedupKey = buildDedupKey('event_upd', event.id, `${eventId}_${stableEventSuffix}`);

  await executeWithDedup(dedupKey, () =>
    sendPushToUsers({
      recipientUids: attendees,
      excludeUid: authorId,
      preferenceKey: 'notifyEvents',
      createDataForRecipient: (recipientUid) =>
        buildDataPayload({
          notificationId: `event_${eventId}_${stableEventSuffix}`,
          type: 'event_update',
          title: `Event Updated: ${title}`,
          body: `${safeString(after.date)} ${safeString(after.time)} • ${safeString(after.venue, 'Check details')}`.trim(),
          targetId: eventId,
          senderId: authorId,
          recipientId: recipientUid,
          eventId
        })
    })
  );
});

exports._testables = {
  safeString,
  clampText,
  sanitizeAvatarUrl,
  extractUserTokens,
  buildDataPayload,
  resolveDisplayName,
  buildDedupKey,
  claimEventId,
  releaseEventClaim,
  completeEventClaim,
  cleanupExpiredDedupBatch,
  executeWithDedup,
  hasEventNotificationRelevantChange,
  isBlockedEitherWay,
  removeInvalidTokens,
  sendPushToUsers,
  INVALID_TOKEN_CODES
};
