const crypto = require('crypto');
const admin = require('firebase-admin');
const { setGlobalOptions } = require('firebase-functions/v2');
const { onDocumentCreated, onDocumentUpdated } = require('firebase-functions/v2/firestore');
const { onCall, HttpsError } = require('firebase-functions/v2/https');
const { onSchedule } = require('firebase-functions/v2/scheduler');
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

  const USER_FETCH_CHUNK = 25;
  for (let i = 0; i < uniqueRecipients.length; i += USER_FETCH_CHUNK) {
    const chunk = uniqueRecipients.slice(i, i + USER_FETCH_CHUNK);
    await Promise.all(chunk.map(async (recipientUid) => {
      if (checkBlock && excludeUid) {
        const blocked = await isBlockedEitherWay(excludeUid, recipientUid, firestore);
        if (blocked) return;
      }

      const userSnap = await firestore.collection('users').doc(recipientUid).get();
      if (!userSnap.exists) return;
      const userData = userSnap.data() || {};

      if (userData.notifyPush === false) return;
      if (preferenceKey && userData[preferenceKey] === false) return;

      const tokens = extractUserTokens(userData);
      if (!tokens.length) return;

      const data = createDataForRecipient(recipientUid);
      const badTokens = [];

      for (let j = 0; j < tokens.length; j += MAX_MULTICAST_BATCH) {
        const batchTokens = tokens.slice(j, j + MAX_MULTICAST_BATCH);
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
    }));
  }

  logger.info('FCM dispatch summary', {
    recipientCount: uniqueRecipients.length,
    totalSent,
    totalFailed,
    totalCleaned
  });

  return { sent: totalSent, failed: totalFailed, cleaned: totalCleaned };
}

function formatChatMessagePreview(msg = {}) {
  const messageType = safeString(msg.messageType, 'text').toLowerCase();
  const expiryMode = safeString(msg.expiryMode, 'none').toLowerCase();
  const text = safeString(msg.text);
  const caption = safeString(msg.caption);

  if (expiryMode === 'view_once' || expiryMode === 'after_open' || expiryMode === 'after_send') {
    return messageType === 'video' ? 'Sent a disappearing video' : 'Sent a disappearing photo';
  }
  if (messageType === 'image') {
    return caption ? `Photo: ${clampText(caption, 120)}` : 'Sent a photo';
  }
  if (messageType === 'video') {
    return caption ? `Video: ${clampText(caption, 120)}` : 'Sent a video';
  }
  if (messageType === 'gif') {
    return caption ? `GIF: ${clampText(caption, 120)}` : 'Sent a GIF';
  }
  return clampText(text, 140);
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
  const preview = formatChatMessagePreview(msg);
  if (!senderId || !preview) return;

  const chatSnap = await db.collection('chats').doc(chatId).get();
  if (!chatSnap.exists) return;
  const chat = chatSnap.data() || {};
  let participants = Array.isArray(chat.participants) ? chat.participants : [];
  if (chat.type === 'group' && participants.length === 0) {
    const membersSnap = await db.collection('chats').doc(chatId).collection('members').select().get();
    participants = membersSnap.docs.map((d) => d.id);
  }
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

/**
 * Generates an official Cloudinary SHA-1 upload signature using sorted parameters.
 */
function generateCloudinarySignature(params = {}, apiSecret) {
  const secret = safeString(apiSecret);
  if (!secret) throw new Error('CLOUDINARY_API_SECRET is required for signing');
  const canonical = Object.keys(params)
    .filter((k) => params[k] !== undefined && params[k] !== null && String(params[k]) !== '' && k !== 'file' && k !== 'api_key' && k !== 'resource_type')
    .sort()
    .map((k) => `${k}=${params[k]}`)
    .join('&');
  return crypto.createHash('sha1').update(`${canonical}${secret}`).digest('hex');
}

/**
 * Builds an official Cloudinary time-limited Private Download URL
 * (`https://api.cloudinary.com/v1_1/<cloud>/<resource_type>/download`)
 * where Cloudinary's API enforces `expires_at` server-side.
 */
function buildCloudinarySignedDeliveryUrl({
  cloudName,
  publicId,
  resourceType = 'image',
  deliveryType = 'private',
  apiKey,
  apiSecret,
  expiresAtSec,
  format = ''
}) {
  const secret = safeString(apiSecret);
  const key = safeString(apiKey);
  if (!secret || !key || !cloudName || !publicId) return '';
  const cleanId = safeString(publicId).replace(/^\/+/, '');
  const timestamp = Math.floor(Date.now() / 1000);
  const exp = Number(expiresAtSec) || (timestamp + 60);
  const params = {
    expires_at: exp,
    public_id: cleanId,
    timestamp,
    type: deliveryType
  };
  if (format) params.format = format;
  const signature = generateCloudinarySignature(params, secret);
  const qs = new URLSearchParams({
    public_id: cleanId,
    type: deliveryType,
    expires_at: String(exp),
    timestamp: String(timestamp),
    api_key: key,
    signature
  });
  if (format) qs.set('format', format);
  return `https://api.cloudinary.com/v1_1/${encodeURIComponent(cloudName)}/${encodeURIComponent(resourceType)}/download?${qs.toString()}`;
}

/**
 * Idempotently deletes a Cloudinary asset via the official Upload Destroy API
 * with `invalidate=true` to purge CDN edge caches.
 */
async function deleteCloudinaryAsset({
  cloudName,
  publicId,
  resourceType = 'image',
  apiKey,
  apiSecret,
  fetchImpl = global.fetch
}) {
  if (!cloudName || !publicId || !apiKey || !apiSecret) {
    return { deleted: false, reason: 'missing_credentials_or_public_id' };
  }
  const timestamp = Math.floor(Date.now() / 1000);
  const signature = generateCloudinarySignature({ invalidate: 'true', public_id: publicId, timestamp }, apiSecret);
  const body = new URLSearchParams({
    public_id: publicId,
    invalidate: 'true',
    api_key: apiKey,
    timestamp: String(timestamp),
    signature
  });
  const endpoint = `https://api.cloudinary.com/v1_1/${encodeURIComponent(cloudName)}/${encodeURIComponent(resourceType)}/destroy`;
  const resp = await fetchImpl(endpoint, { method: 'POST', body });
  if (!resp.ok) {
    throw new Error(`Cloudinary destroy HTTP ${resp.status}`);
  }
  const json = await resp.json();
  const result = safeString(json?.result);
  return { deleted: result === 'ok' || result === 'not found', result };
}

/**
 * Trusted backend claim for disappearing (`view_once`, `after_open`, `after_send`) media.
 * Reads confidential URL from `privateMedia/{mediaId}` (client-blocked) and enforces
 * membership, expiry, and atomic one-time claim.
 */
async function claimDisappearingMediaCore({
  groupId,
  messageId,
  mediaId,
  requesterUid,
  firestore = db,
  nowMs = Date.now(),
  cloudinaryConfig = {}
}) {
  const uid = safeString(requesterUid);
  if (!uid) throw new HttpsError('unauthenticated', 'Authentication required');
  if (!groupId || !messageId || !mediaId) {
    throw new HttpsError('invalid-argument', 'Missing groupId, messageId, or mediaId');
  }

  const chatRef = firestore.collection('chats').doc(groupId);
  const memberRef = chatRef.collection('members').doc(uid);
  const msgRef = chatRef.collection('messages').doc(messageId);
  const mediaRef = chatRef.collection('media').doc(mediaId);
  const privateRef = chatRef.collection('privateMedia').doc(mediaId);

  return firestore.runTransaction(async (tx) => {
    const [chatSnap, memberSnap, msgSnap, mediaSnap, privateSnap] = await Promise.all([
      tx.get(chatRef),
      tx.get(memberRef),
      tx.get(msgRef),
      tx.get(mediaRef),
      tx.get(privateRef)
    ]);

    if (!chatSnap.exists) throw new HttpsError('not-found', 'Group not found');
    const chatData = chatSnap.data() || {};
    const participants = Array.isArray(chatData.participants) ? chatData.participants : [];
    if (!memberSnap.exists && !participants.includes(uid)) {
      throw new HttpsError('permission-denied', 'Not a member of this group');
    }
    if (!msgSnap.exists || !mediaSnap.exists) {
      throw new HttpsError('not-found', 'Media message no longer exists');
    }

    const msgData = msgSnap.data() || {};
    const mediaData = mediaSnap.data() || {};
    if (safeString(msgData.mediaId) && msgData.mediaId !== mediaId) {
      throw new HttpsError('permission-denied', 'Media does not belong to message');
    }

    const expiryMode = safeString(msgData.expiryMode || mediaData.expiryMode, 'none');
    const consumed = Boolean(msgData.consumed || mediaData.consumed);
    const durationSec = Number(msgData.expiryDurationSeconds || mediaData.expiryDurationSeconds || 0);
    const existingExpiryMs = msgData.expiresAt?.toMillis?.() ?? mediaData.expiresAt?.toMillis?.() ?? null;

    if (expiryMode === 'view_once' && consumed) {
      throw new HttpsError('failed-precondition', 'View-once media already consumed');
    }
    if ((expiryMode === 'after_open' || expiryMode === 'after_send') && existingExpiryMs !== null && nowMs >= existingExpiryMs) {
      throw new HttpsError('failed-precondition', 'Disappearing media has expired');
    }

    const privateData = privateSnap.exists ? (privateSnap.data() || {}) : {};
    const rawUrl = safeString(privateData.mediaUrl || mediaData.mediaUrl);
    const publicId = safeString(privateData.cloudinaryPublicId || mediaData.cloudinaryPublicId);
    const deliveryType = safeString(privateData.deliveryType || mediaData.deliveryType, 'upload');
    const mediaType = safeString(mediaData.mediaType, 'image');

    let deliveryUrl = rawUrl;
    if (publicId && deliveryType !== 'upload' && cloudinaryConfig.apiKey && cloudinaryConfig.apiSecret && cloudinaryConfig.cloudName) {
      const ttlSec = expiryMode === 'view_once' ? 60 : Math.min(Math.max(durationSec || 60, 30), 300);
      deliveryUrl = buildCloudinarySignedDeliveryUrl({
        cloudName: cloudinaryConfig.cloudName,
        publicId,
        resourceType: mediaType === 'video' ? 'video' : 'image',
        deliveryType,
        apiKey: cloudinaryConfig.apiKey,
        apiSecret: cloudinaryConfig.apiSecret,
        expiresAtSec: Math.floor(nowMs / 1000) + ttlSec
      });
    }
    if (!deliveryUrl) {
      throw new HttpsError('not-found', 'Media asset unavailable');
    }

    const openedBy = Array.isArray(msgData.openedByUids) ? [...msgData.openedByUids] : [];
    if (!openedBy.includes(uid)) openedBy.push(uid);

    const serverNow = admin.firestore.Timestamp.fromMillis(nowMs);
    const msgUpdates = { openedByUids: openedBy };
    const mediaUpdates = {};
    if (!msgData.firstOpenedAt) {
      msgUpdates.firstOpenedAt = serverNow;
      mediaUpdates.firstOpenedAt = serverNow;
    }
    if (expiryMode === 'view_once') {
      msgUpdates.consumed = true;
      mediaUpdates.consumed = true;
    } else if (expiryMode === 'after_open' && existingExpiryMs === null && durationSec > 0) {
      const expTs = admin.firestore.Timestamp.fromMillis(nowMs + durationSec * 1000);
      msgUpdates.expiresAt = expTs;
      mediaUpdates.expiresAt = expTs;
    }

    tx.update(msgRef, msgUpdates);
    if (Object.keys(mediaUpdates).length > 0) {
      tx.update(mediaRef, mediaUpdates);
    }

    logger.info('Claimed disappearing media', { groupId, messageId, expiryMode });
    return {
      deliveryUrl,
      expiryMode,
      expiresAtMs: msgUpdates.expiresAt?.toMillis?.() ?? existingExpiryMs
    };
  });
}

/**
 * Purges expired or consumed disappearing media metadata and physically deletes
 * backing Cloudinary assets when Admin API credentials are configured (Blaze only).
 */
async function purgeExpiredGroupMediaCore({
  firestore = db,
  nowMs = Date.now(),
  cloudinaryConfig = {},
  fetchImpl = global.fetch,
  batchLimit = 50
}) {
  const cutoffTs = admin.firestore.Timestamp.fromMillis(nowMs);
  const expiredSnap = await firestore
    .collectionGroup('media')
    .where('expiresAt', '<=', cutoffTs)
    .limit(batchLimit)
    .get();

  const consumedSnap = await firestore
    .collectionGroup('media')
    .where('expiryMode', '==', 'view_once')
    .where('consumed', '==', true)
    .limit(batchLimit)
    .get();

  const candidates = new Map();
  for (const doc of [...expiredSnap.docs, ...consumedSnap.docs]) {
    candidates.set(doc.ref.path, doc);
  }

  let purged = 0;
  let skipped = 0;
  let failed = 0;

  for (const doc of candidates.values()) {
    const data = doc.data() || {};
    if (data.physicalDeletedAt) {
      skipped++;
      continue;
    }
    const expiryMode = safeString(data.expiryMode, 'none');
    if (expiryMode === 'none') {
      skipped++;
      continue;
    }

    const groupRef = doc.ref.parent.parent;
    if (!groupRef || safeString(data.groupId) !== groupRef.id) {
      skipped++;
      continue;
    }

    try {
      const publicId = safeString(data.cloudinaryPublicId);
      const thumbPublicId = safeString(data.thumbnailPublicId);
      const resourceType = safeString(data.mediaType) === 'video' ? 'video' : 'image';

      if (publicId && cloudinaryConfig.apiKey && cloudinaryConfig.apiSecret && cloudinaryConfig.cloudName) {
        await deleteCloudinaryAsset({
          cloudName: cloudinaryConfig.cloudName,
          publicId,
          resourceType,
          apiKey: cloudinaryConfig.apiKey,
          apiSecret: cloudinaryConfig.apiSecret,
          fetchImpl
        });
        if (thumbPublicId && thumbPublicId !== publicId) {
          await deleteCloudinaryAsset({
            cloudName: cloudinaryConfig.cloudName,
            publicId: thumbPublicId,
            resourceType: 'image',
            apiKey: cloudinaryConfig.apiKey,
            apiSecret: cloudinaryConfig.apiSecret,
            fetchImpl
          });
        }
      }

      const batch = firestore.batch();
      batch.delete(groupRef.collection('privateMedia').doc(doc.id));
      batch.update(doc.ref, {
        mediaUrl: '',
        thumbnailUrl: '',
        physicalDeletedAt: admin.firestore.Timestamp.fromMillis(nowMs)
      });
      await batch.commit();
      purged++;
    } catch (err) {
      failed++;
      logger.warn('Failed to purge expired group media', {
        groupId: groupRef.id,
        mediaId: doc.id,
        error: err?.message || 'unknown'
      });
    }
  }

  return { scanned: candidates.size, purged, skipped, failed };
}

exports.claimDisappearingMedia = onCall(async (request) => {
  const uid = request.auth?.uid;
  const { groupId, messageId, mediaId } = request.data || {};
  return claimDisappearingMediaCore({
    groupId: safeString(groupId),
    messageId: safeString(messageId),
    mediaId: safeString(mediaId),
    requesterUid: uid,
    cloudinaryConfig: {
      cloudName: process.env.CLOUDINARY_CLOUD_NAME || '',
      apiKey: process.env.CLOUDINARY_API_KEY || '',
      apiSecret: process.env.CLOUDINARY_API_SECRET || ''
    }
  });
});

exports.purgeExpiredGroupMedia = onSchedule('every 60 minutes', async () => {
  const res = await purgeExpiredGroupMediaCore({
    cloudinaryConfig: {
      cloudName: process.env.CLOUDINARY_CLOUD_NAME || '',
      apiKey: process.env.CLOUDINARY_API_KEY || '',
      apiSecret: process.env.CLOUDINARY_API_SECRET || ''
    }
  });
  logger.info('Scheduled disappearing media purge finished', res);
});

/**
 * Core handler for Story @mention notifications with permission, block,
 * expiry, and idempotent deduplication checks.
 */
async function onStoryMentionCreatedCore({
  storyId,
  mentionId,
  mentionData = {},
  eventId = '',
  firestore = db,
  messagingClient = admin.messaging(),
  nowMs = Date.now()
}) {
  const authorId = safeString(mentionData.authorId);
  const mentionedUserId = safeString(mentionData.mentionedUserId);
  if (!storyId || !mentionId || !authorId || !mentionedUserId || authorId === mentionedUserId) {
    return { skipped: true, reason: 'invalid_ids' };
  }

  const storySnap = await firestore.collection('stories').doc(storyId).get();
  if (!storySnap.exists) return { skipped: true, reason: 'story_missing' };
  const story = storySnap.data() || {};
  if (safeString(story.authorId) !== authorId) return { skipped: true, reason: 'author_mismatch' };
  if (story.isArchived === true) return { skipped: true, reason: 'story_archived' };
  const expMs = story.expiresAt?.toMillis?.() ?? null;
  if (expMs !== null && nowMs >= expMs) return { skipped: true, reason: 'story_expired' };

  const blocked = await isBlockedEitherWay(authorId, mentionedUserId, firestore);
  if (blocked) return { skipped: true, reason: 'blocked' };

  const hiddenFrom = Array.isArray(story.hiddenFrom) ? story.hiddenFrom : [];
  if (hiddenFrom.includes(mentionedUserId)) {
    return { skipped: true, reason: 'hidden_from_recipient' };
  }

  const creatorSnap = await firestore.collection('users').doc(authorId).get();
  const creatorData = creatorSnap.exists ? (creatorSnap.data() || {}) : {};
  const isAuthorPrivate = creatorData.is_private === true || creatorData.isPrivate === true;
  const audience = safeString(story.audience, 'everyone');

  if (audience === 'close_friends') {
    const cfDoc = await firestore
      .collection('users')
      .doc(authorId)
      .collection('closeFriends')
      .doc(mentionedUserId)
      .get();
    if (!cfDoc.exists) return { skipped: true, reason: 'not_close_friend' };
  } else if (audience === 'followers' || isAuthorPrivate) {
    const followerDoc = await firestore
      .collection('followers')
      .doc(authorId)
      .collection('userFollowers')
      .doc(mentionedUserId)
      .get();
    if (!followerDoc.exists) return { skipped: true, reason: 'not_follower' };
  }

  const mentionedSnap = await firestore.collection('users').doc(mentionedUserId).get();
  if (!mentionedSnap.exists) return { skipped: true, reason: 'user_missing' };
  const mentionedUser = mentionedSnap.data() || {};
  const perm = safeString(mentionedUser.storyMentionPermission, 'everyone');
  if (perm === 'nobody') return { skipped: true, reason: 'mention_permission_nobody' };
  if (perm === 'following') {
    const followDoc = await firestore
      .collection('following')
      .doc(mentionedUserId)
      .collection('userFollowing')
      .doc(authorId)
      .get();
    if (!followDoc.exists) return { skipped: true, reason: 'mention_permission_not_following' };
  }

  let creatorName = safeString(story.authorUsername);
  let creatorAvatar = safeString(story.authorAvatar);
  if (!creatorName) {
    creatorName = resolveDisplayName(creatorData);
    creatorAvatar = safeString(creatorData.profile_pic || creatorData.profilePic);
  }

  const dedupKey = buildDedupKey('story_mention', eventId, `${storyId}_${mentionId}`);
  return executeWithDedup(
    dedupKey,
    () =>
      sendPushToUsers({
        recipientUids: [mentionedUserId],
        excludeUid: authorId,
        preferenceKey: 'notifyActivity',
        checkBlock: true,
        firestore,
        messagingClient,
        createDataForRecipient: (recipientUid) =>
          buildDataPayload({
            notificationId: `story_mention_${storyId}_${mentionId}`,
            type: 'story_mention',
            title: 'Mentioned you in a Story',
            body: `@${creatorName} mentioned you in their story`,
            targetId: storyId,
            senderId: authorId,
            recipientId: recipientUid,
            senderAvatar: creatorAvatar
          })
      }),
    firestore
  );
}

exports.onStoryMentionCreated = onDocumentCreated('stories/{storyId}/mentions/{mentionId}', async (event) => {
  const { storyId, mentionId } = event.params;
  const mentionData = event.data?.data() || {};
  await onStoryMentionCreatedCore({
    storyId,
    mentionId,
    mentionData,
    eventId: event.id
  });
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
  formatChatMessagePreview,
  generateCloudinarySignature,
  buildCloudinarySignedDeliveryUrl,
  deleteCloudinaryAsset,
  claimDisappearingMediaCore,
  purgeExpiredGroupMediaCore,
  onStoryMentionCreatedCore,
  INVALID_TOKEN_CODES
};
