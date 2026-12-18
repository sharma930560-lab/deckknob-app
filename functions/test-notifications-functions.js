const assert = require('assert');
const { _testables } = require('./index');

const {
  safeString,
  clampText,
  sanitizeAvatarUrl,
  extractUserTokens,
  buildDataPayload,
  resolveDisplayName,
  buildDedupKey,
  claimEventId,
  cleanupExpiredDedupBatch,
  executeWithDedup,
  hasEventNotificationRelevantChange,
  isBlockedEitherWay,
  sendPushToUsers,
  formatChatMessagePreview,
  generateCloudinarySignature,
  buildCloudinarySignedDeliveryUrl,
  deleteCloudinaryAsset,
  claimDisappearingMediaCore,
  purgeExpiredGroupMediaCore,
  onStoryMentionCreatedCore,
  INVALID_TOKEN_CODES
} = _testables;

// Lightweight in-memory Firestore mock for testing sendPushToUsers, dedup, block, and token cleanup
function createMockFirestore(initialDocs = {}) {
  const store = new Map(Object.entries(initialDocs));
  const updateCalls = [];

  function docRef(path) {
    return {
      async get() {
        const data = store.get(path);
        return {
          exists: data !== undefined,
          data: () => (data !== undefined ? { ...data } : undefined)
        };
      },
      async create(data) {
        if (store.has(path)) {
          const err = new Error('ALREADY_EXISTS');
          err.code = 6;
          throw err;
        }
        store.set(path, data);
      },
      async update(updates) {
        updateCalls.push({ path, updates });
        const existing = store.get(path) || {};
        const next = { ...existing };
        for (const [k, v] of Object.entries(updates)) {
          if (v && v.constructor && v.constructor.name === 'DeleteTransform') {
            delete next[k];
          } else if (v && v.constructor && v.constructor.name === 'ArrayRemoveTransform') {
            next[k] = [];
          } else {
            next[k] = v;
          }
        }
        store.set(path, next);
      },
      async delete() {
        store.delete(path);
      }
    };
  }

  return {
    store,
    updateCalls,
    collection(col) {
      return {
        doc(id) {
          const base = `${col}/${id}`;
          return {
            ...docRef(base),
            collection(subCol) {
              return {
                doc(subId) {
                  return docRef(`${base}/${subCol}/${subId}`);
                }
              };
            }
          };
        }
      };
    }
  };
}

async function runTests() {
  let passed = 0;
  async function test(name, fn) {
    await fn();
    console.log(`  ✓ ${name}`);
    passed++;
  }

  console.log('--- RUNNING CLOUD FUNCTIONS SECURITY & RELIABILITY TEST SUITE ---');

  await test('1. extractUserTokens deduplicates and ignores malformed non-string values', async () => {
    const tokens = extractUserTokens({
      fcmToken: 'tok_a',
      fcm_token: 'tok_a',
      fcmTokens: ['tok_a', 'tok_b', '  ', 12345, null, {}]
    });
    assert.deepStrictEqual(tokens, ['tok_a', 'tok_b']);
    assert.deepStrictEqual(extractUserTokens(null), []);
  });

  await test('2. buildDataPayload enforces string-only, target_id, size bounds, and avatar URL safety', async () => {
    const payload = buildDataPayload({
      notificationId: 'n1',
      type: 'group_message',
      title: 'A'.repeat(150),
      body: 'B'.repeat(250),
      targetId: 'grp_1',
      senderId: 'uid_rahul',
      recipientId: 'uid_aman',
      chatId: 'grp_1',
      groupId: 'grp_1',
      senderAvatar: 'data:image/png;base64,evil'
    });
    for (const [k, v] of Object.entries(payload)) {
      assert.strictEqual(typeof v, 'string', `Expected ${k} to be string`);
    }
    assert.ok(payload.title.length <= 100);
    assert.ok(payload.body.length <= 200);
    assert.strictEqual(payload.targetId, 'grp_1');
    assert.strictEqual(payload.target_id, 'grp_1');
    assert.strictEqual(payload.senderAvatar, '');
    assert.strictEqual(sanitizeAvatarUrl('https://cdn.deckknob.com/a.jpg'), 'https://cdn.deckknob.com/a.jpg');
  });

  await test('3. Sender exclusion & group membership filtering in sendPushToUsers', async () => {
    const db = createMockFirestore({
      'users/uid_sender': { fcmToken: 'tok_sender' },
      'users/uid_member1': { fcmToken: 'tok_m1' },
      'users/uid_member2': { fcmToken: 'tok_m2' }
    });
    const sentToTokens = [];
    const mockMessaging = {
      async sendEachForMulticast({ tokens }) {
        sentToTokens.push(...tokens);
        return { successCount: tokens.length, failureCount: 0, responses: tokens.map(() => ({ success: true })) };
      }
    };

    const res = await sendPushToUsers({
      recipientUids: ['uid_sender', 'uid_member1', 'uid_member2', 'uid_member1'],
      excludeUid: 'uid_sender',
      preferenceKey: 'notifyDMs',
      createDataForRecipient: (uid) => buildDataPayload({ type: 'group_message', recipientId: uid, groupId: 'g1' }),
      firestore: db,
      messagingClient: mockMessaging
    });

    assert.strictEqual(res.sent, 2);
    assert.deepStrictEqual(sentToTokens, ['tok_m1', 'tok_m2']);
    assert.ok(!sentToTokens.includes('tok_sender'));
  });

  await test('4. Missing user or missing token handled safely without crashing', async () => {
    const db = createMockFirestore({
      'users/uid_no_token': { name: 'No Token User' }
    });
    const res = await sendPushToUsers({
      recipientUids: ['uid_missing', 'uid_no_token'],
      excludeUid: 'uid_sender',
      createDataForRecipient: (uid) => buildDataPayload({ type: 'direct_message', recipientId: uid }),
      firestore: db,
      messagingClient: { async sendEachForMulticast() { throw new Error('Should not be called'); } }
    });
    assert.strictEqual(res.sent, 0);
    assert.strictEqual(res.cleaned, 0);
  });

  await test('5. Notification preferences disabled skips dispatch', async () => {
    const db = createMockFirestore({
      'users/uid_master_off': { fcmToken: 'tok_1', notifyPush: false },
      'users/uid_dm_off': { fcmToken: 'tok_2', notifyPush: true, notifyDMs: false }
    });
    const res = await sendPushToUsers({
      recipientUids: ['uid_master_off', 'uid_dm_off'],
      excludeUid: 'uid_sender',
      preferenceKey: 'notifyDMs',
      createDataForRecipient: (uid) => buildDataPayload({ type: 'direct_message', recipientId: uid }),
      firestore: db,
      messagingClient: { async sendEachForMulticast() { throw new Error('Should not be called'); } }
    });
    assert.strictEqual(res.sent, 0);
  });

  await test('6. Partial multicast failure & invalid FCM token cleanup', async () => {
    const db = createMockFirestore({
      'users/uid_r1': { fcmToken: 'tok_good', fcmTokens: ['tok_good', 'tok_dead', 'tok_temp_err'] }
    });
    const mockMessaging = {
      async sendEachForMulticast() {
        return {
          successCount: 1,
          failureCount: 2,
          responses: [
            { success: true },
            { success: false, error: { code: 'messaging/registration-token-not-registered' } },
            { success: false, error: { code: 'messaging/internal-error' } }
          ]
        };
      }
    };

    const res = await sendPushToUsers({
      recipientUids: ['uid_r1'],
      excludeUid: 'uid_sender',
      createDataForRecipient: (uid) => buildDataPayload({ type: 'post_like', recipientId: uid, postId: 'p1' }),
      firestore: db,
      messagingClient: mockMessaging
    });

    assert.strictEqual(res.sent, 1);
    assert.strictEqual(res.failed, 2);
    assert.strictEqual(res.cleaned, 1);
    assert.strictEqual(db.updateCalls.length, 1);
    assert.strictEqual(db.updateCalls[0].path, 'users/uid_r1');
  });

  await test('7. Duplicate event retry prevented via claimEventId', async () => {
    const db = createMockFirestore();
    const first = await claimEventId('evt_unique_123', db);
    const second = await claimEventId('evt_unique_123', db);
    assert.strictEqual(first, true);
    assert.strictEqual(second, false);
  });

  await test('8. Block relationship prevents notification delivery', async () => {
    const db = createMockFirestore({
      'blocked/uid_recipient/blockedUsers/uid_sender': { blockedAt: '2026-12-02' },
      'users/uid_recipient': { fcmToken: 'tok_r' }
    });
    const blocked = await isBlockedEitherWay('uid_sender', 'uid_recipient', db);
    assert.strictEqual(blocked, true);

    const res = await sendPushToUsers({
      recipientUids: ['uid_recipient'],
      excludeUid: 'uid_sender',
      checkBlock: true,
      createDataForRecipient: (uid) => buildDataPayload({ type: 'new_follower', recipientId: uid }),
      firestore: db,
      messagingClient: { async sendEachForMulticast() { throw new Error('Should not be called'); } }
    });
    assert.strictEqual(res.sent, 0);
  });

  await test('9. Safe string & malformed document resilience', async () => {
    assert.strictEqual(safeString(12345), '');
    assert.strictEqual(safeString(null), '');
    assert.strictEqual(clampText(undefined, 10), '');
    assert.strictEqual(resolveDisplayName({ name: 999, username: null }), 'DECKKNOB Artist');
    assert.ok(INVALID_TOKEN_CODES.has('messaging/invalid-registration-token'));
  });

  await test('10. Total FCM failure releases dedup claim so retry succeeds without permanent suppression', async () => {
    const db = createMockFirestore();
    const dedupKey = buildDedupKey('chat_msg', 'evt_retry_1');

    // First attempt: all sends fail transiently -> claim must be released and error thrown
    await assert.rejects(async () => {
      await executeWithDedup(
        dedupKey,
        async () => ({ sent: 0, failed: 2, cleaned: 0 }),
        db
      );
    });
    assert.strictEqual(db.store.has(`_fcm_dedup/${dedupKey}`), false);

    // Retry attempt: succeeds and marks claim completed
    const retryRes = await executeWithDedup(
      dedupKey,
      async () => ({ sent: 1, failed: 0, cleaned: 0 }),
      db
    );
    assert.strictEqual(retryRes.skipped, false);
    assert.strictEqual(retryRes.sent, 1);
    assert.strictEqual(db.store.get(`_fcm_dedup/${dedupKey}`).status, 'completed');
  });

  await test('11. Partial success keeps dedup claim completed so retry does not duplicate', async () => {
    const db = createMockFirestore();
    const dedupKey = buildDedupKey('chat_msg', 'evt_partial_1');

    const first = await executeWithDedup(
      dedupKey,
      async () => ({ sent: 1, failed: 1, cleaned: 0 }),
      db
    );
    assert.strictEqual(first.skipped, false);
    assert.strictEqual(db.store.get(`_fcm_dedup/${dedupKey}`).status, 'completed');

    // Second invocation (retry) must be skipped
    const second = await executeWithDedup(
      dedupKey,
      async () => { throw new Error('Should not re-send'); },
      db
    );
    assert.strictEqual(second.skipped, true);
  });

  await test('12. onEventUpdated ignores RSVP/attendees-only updates and trashed events', async () => {
    const base = { title: 'Berlin Night', date: '2026-12-10', time: '22:00', venue: 'Club X', attendees: ['u1'] };
    // RSVP-only change -> no notification
    assert.strictEqual(
      hasEventNotificationRelevantChange(base, { ...base, attendees: ['u1', 'u2'] }),
      false
    );
    // Trashed event -> no notification
    assert.strictEqual(
      hasEventNotificationRelevantChange(base, { ...base, title: 'Changed', status: 'trashed' }),
      false
    );
    // Venue/time change -> triggers notification
    assert.strictEqual(
      hasEventNotificationRelevantChange(base, { ...base, venue: 'Club Y' }),
      true
    );
  });

  await test('13. Dedup TTL expireAt is set ~7 days in future & trigger keys are isolated', async () => {
    const db = createMockFirestore();
    const k1 = buildDedupKey('like', 'same_id');
    const k2 = buildDedupKey('comment', 'same_id');
    assert.notStrictEqual(k1, k2);

    await claimEventId(k1, db);
    const doc = db.store.get(`_fcm_dedup/${k1}`);
    assert.ok(doc.expireAt instanceof Date);
    const diffDays = (doc.expireAt.getTime() - Date.now()) / (24 * 60 * 60 * 1000);
    assert.ok(diffDays > 6.9 && diffDays < 7.1);
  });

  await test('14. Each notification preference (notifyEvents, notifyActivity) respected individually with default true', async () => {
    const db = createMockFirestore({
      'users/uid_events_off': { fcmToken: 'tok_e_off', notifyEvents: false },
      'users/uid_activity_off': { fcmToken: 'tok_a_off', notifyActivity: false },
      'users/uid_default': { fcmToken: 'tok_def' }
    });
    const mockMessaging = {
      async sendEachForMulticast({ tokens }) {
        return { successCount: tokens.length, failureCount: 0, responses: tokens.map(() => ({ success: true })) };
      }
    };

    const evtRes = await sendPushToUsers({
      recipientUids: ['uid_events_off', 'uid_default'],
      excludeUid: 'uid_sender',
      preferenceKey: 'notifyEvents',
      createDataForRecipient: (uid) => buildDataPayload({ type: 'event_update', recipientId: uid, eventId: 'e1' }),
      firestore: db,
      messagingClient: mockMessaging
    });
    assert.strictEqual(evtRes.sent, 1);

    const actRes = await sendPushToUsers({
      recipientUids: ['uid_activity_off', 'uid_default'],
      excludeUid: 'uid_sender',
      preferenceKey: 'notifyActivity',
      createDataForRecipient: (uid) => buildDataPayload({ type: 'post_like', recipientId: uid, postId: 'p1' }),
      firestore: db,
      messagingClient: mockMessaging
    });
    assert.strictEqual(actRes.sent, 1);
  });

  await test('15. Stale processing lease (> 5 min) from interrupted execution is reclaimed safely', async () => {
    const db = createMockFirestore();
    const key = buildDedupKey('chat_msg', 'evt_stale_1');
    const t0 = 1_700_000_000_000;

    // Initial claim at t0
    assert.strictEqual(await claimEventId(key, db, t0), true);
    // Immediate concurrent retry (10s later) -> blocked
    assert.strictEqual(await claimEventId(key, db, t0 + 10_000), false);
    // Stale retry (6 minutes later) -> reclaimed
    assert.strictEqual(await claimEventId(key, db, t0 + 6 * 60 * 1000), true);
  });

  await test('16. Opportunistic _fcm_dedup cleanup deletes expired completed records and preserves active processing claims', async () => {
    const nowMs = 1_700_000_000_000;
    const expired1 = { id: 'e1', data: () => ({ status: 'completed', expireAt: new Date(nowMs - 1000) }), ref: { path: '_fcm_dedup/e1' } };
    const expired2 = { id: 'e2', data: () => ({ status: 'completed', expireAt: new Date(nowMs - 5000) }), ref: { path: '_fcm_dedup/e2' } };
    const activeProcessing = { id: 'p1', data: () => ({ status: 'processing', expireAt: new Date(nowMs - 1000) }), ref: { path: '_fcm_dedup/p1' } };
    const deletedPaths = [];

    const mockFs = {
      collection(name) {
        assert.strictEqual(name, '_fcm_dedup');
        return {
          where(field, op, cutoff) {
            assert.strictEqual(field, 'expireAt');
            assert.strictEqual(op, '<=');
            assert.ok(cutoff instanceof Date);
            return {
              limit(n) {
                assert.strictEqual(n, 20);
                return {
                  async get() {
                    return {
                      empty: false,
                      docs: [expired1, activeProcessing, expired2]
                    };
                  }
                };
              }
            };
          }
        };
      },
      batch() {
        return {
          delete(ref) {
            deletedPaths.push(ref.path);
          },
          async commit() {}
        };
      }
    };

    const res = await cleanupExpiredDedupBatch(mockFs, nowMs, 20);
    assert.strictEqual(res.deletedCount, 2);
    assert.deepStrictEqual(deletedPaths, ['_fcm_dedup/e1', '_fcm_dedup/e2']);
  });

  await test('16. formatChatMessagePreview formats media, GIF, and disappearing previews safely', async () => {
    assert.strictEqual(formatChatMessagePreview({ text: 'Hello club' }), 'Hello club');
    assert.strictEqual(formatChatMessagePreview({ messageType: 'image' }), 'Sent a photo');
    assert.strictEqual(
      formatChatMessagePreview({ messageType: 'image', caption: 'Soundcheck!' }),
      'Photo: Soundcheck!'
    );
    assert.strictEqual(formatChatMessagePreview({ messageType: 'video' }), 'Sent a video');
    assert.strictEqual(formatChatMessagePreview({ messageType: 'gif' }), 'Sent a GIF');
    // Disappearing media must never leak caption or raw URL in push notification preview
    assert.strictEqual(
      formatChatMessagePreview({
        messageType: 'image',
        expiryMode: 'view_once',
        caption: 'Secret backstage'
      }),
      'Sent a disappearing photo'
    );
    assert.strictEqual(
      formatChatMessagePreview({
        messageType: 'video',
        expiryMode: 'after_open',
        caption: 'Secret clip'
      }),
      'Sent a disappearing video'
    );
  });

  await test('17. Cloudinary signing, short-lived delivery URL, and idempotent destroy', async () => {
    const sig = generateCloudinarySignature({ public_id: 'deckknob/g1/img', timestamp: 1700000000 }, 'my_secret');
    assert.strictEqual(sig.length, 40);

    const signedUrl = buildCloudinarySignedDeliveryUrl({
      cloudName: 'mmdsfe3u',
      publicId: 'deckknob/g1/img.jpg',
      resourceType: 'image',
      deliveryType: 'private',
      apiKey: 'key1',
      apiSecret: 'my_secret',
      expiresAtSec: 1700000060
    });
    assert.ok(signedUrl.startsWith('https://api.cloudinary.com/v1_1/mmdsfe3u/image/download?'));
    assert.ok(signedUrl.includes('expires_at=1700000060'));
    assert.ok(signedUrl.includes('signature='));

    let sawInvalidate = false;
    const destroyRes = await deleteCloudinaryAsset({
      cloudName: 'mmdsfe3u',
      publicId: 'deckknob/g1/img',
      apiKey: 'key1',
      apiSecret: 'sec1',
      fetchImpl: async (_url, opts) => {
        sawInvalidate = opts.body.get('invalidate') === 'true';
        return { ok: true, async json() { return { result: 'not found' }; } };
      }
    });
    assert.strictEqual(destroyRes.deleted, true);
    assert.strictEqual(sawInvalidate, true);
  });

  await test('18. claimDisappearingMediaCore enforces membership, atomic view_once, and privateMedia confidentiality', async () => {
    const store = new Map([
      ['chats/g1', { type: 'group', participants: ['uA', 'uB', 'uC'] }],
      ['chats/g1/members/uA', { uid: 'uA', role: 'owner' }],
      ['chats/g1/members/uB', { uid: 'uB', role: 'member' }],
      ['chats/g1/members/uC', { uid: 'uC', role: 'member' }],
      ['chats/g1/messages/m1', { senderId: 'uA', mediaId: 'med1', expiryMode: 'view_once', consumed: false }],
      ['chats/g1/media/med1', { id: 'med1', groupId: 'g1', mediaType: 'image', expiryMode: 'view_once', consumed: false }],
      ['chats/g1/privateMedia/med1', { mediaUrl: 'https://res.cloudinary.com/mmdsfe3u/image/authenticated/secret.jpg' }]
    ]);
    const mockFs = {
      collection(name) {
        return {
          doc(id) {
            const p = `${name}/${id}`;
            return {
              path: p,
              id,
              collection(sub) {
                return {
                  doc(subId) {
                    return { path: `${p}/${sub}/${subId}`, id: subId };
                  }
                };
              }
            };
          }
        };
      },
      async runTransaction(fn) {
        const tx = {
          async get(ref) {
            const d = store.get(ref.path);
            return { exists: Boolean(d), data: () => d };
          },
          update(ref, upd) {
            const cur = store.get(ref.path) || {};
            store.set(ref.path, { ...cur, ...upd });
          }
        };
        return fn(tx);
      }
    };

    // Outsider denied
    await assert.rejects(() =>
      claimDisappearingMediaCore({ groupId: 'g1', messageId: 'm1', mediaId: 'med1', requesterUid: 'outsider', firestore: mockFs, nowMs: 1700000000000 })
    );

    // First valid member claims view_once
    const claimed = await claimDisappearingMediaCore({ groupId: 'g1', messageId: 'm1', mediaId: 'med1', requesterUid: 'uB', firestore: mockFs, nowMs: 1700000000000 });
    assert.ok(claimed.deliveryUrl.includes('secret.jpg'));
    assert.strictEqual(store.get('chats/g1/messages/m1').consumed, true);

    // Second member / concurrent attempt fails
    await assert.rejects(() =>
      claimDisappearingMediaCore({ groupId: 'g1', messageId: 'm1', mediaId: 'med1', requesterUid: 'uC', firestore: mockFs, nowMs: 1700000001000 })
    );
  });

  await test('19. purgeExpiredGroupMediaCore deletes expired/consumed assets, skips active media, and isolates groups', async () => {
    const deletedAssets = [];
    const deletedPrivate = [];
    const updatedMedia = [];
    const makeDoc = (groupId, id, data) => ({
      id,
      data: () => data,
      ref: {
        path: `chats/${groupId}/media/${id}`,
        parent: {
          parent: {
            id: groupId,
            collection: (sub) => ({
              doc: (docId) => ({ path: `chats/${groupId}/${sub}/${docId}` })
            })
          }
        }
      }
    });
    const expiredDoc = makeDoc('g1', 'm_exp', {
      groupId: 'g1',
      expiryMode: 'after_send',
      mediaType: 'image',
      cloudinaryPublicId: 'deckknob/g1/exp',
      thumbnailPublicId: 'deckknob/g1/exp_thumb'
    });
    const activeNormalDoc = makeDoc('g1', 'm_norm', {
      groupId: 'g1',
      expiryMode: 'none',
      mediaType: 'image',
      cloudinaryPublicId: 'deckknob/g1/norm'
    });
    const wrongGroupDoc = makeDoc('g1', 'm_wrong', {
      groupId: 'g2',
      expiryMode: 'view_once',
      consumed: true
    });

    const mockFs = {
      collectionGroup() {
        return {
          where(field) {
            return {
              where() { return { limit() { return { async get() { return { docs: [wrongGroupDoc] }; } }; } }; },
              limit() {
                return {
                  async get() {
                    return { docs: field === 'expiresAt' ? [expiredDoc, activeNormalDoc] : [] };
                  }
                };
              }
            };
          }
        };
      },
      batch() {
        return {
          delete(ref) { deletedPrivate.push(ref.path); },
          update(ref, upd) { updatedMedia.push({ path: ref.path, upd }); },
          async commit() {}
        };
      }
    };

    const res = await purgeExpiredGroupMediaCore({
      firestore: mockFs,
      nowMs: 1700000000000,
      cloudinaryConfig: { cloudName: 'mmdsfe3u', apiKey: 'k', apiSecret: 's' },
      fetchImpl: async (_url, opts) => {
        deletedAssets.push(opts.body.get('public_id'));
        return { ok: true, async json() { return { result: 'ok' }; } };
      }
    });
    assert.strictEqual(res.purged, 1);
    assert.strictEqual(res.skipped, 2);
    assert.deepStrictEqual(deletedAssets, ['deckknob/g1/exp', 'deckknob/g1/exp_thumb']);
    assert.deepStrictEqual(deletedPrivate, ['chats/g1/privateMedia/m_exp']);
    assert.strictEqual(updatedMedia[0].upd.mediaUrl, '');
  });

  await test('20. onStoryMentionCreatedCore enforces mention permissions, blocks, expiry, and dedup', async () => {
    const sentPayloads = [];
    const mockMessaging = {
      async sendEachForMulticast({ tokens, data }) {
        sentPayloads.push({ tokens, data });
        return { successCount: tokens.length, failureCount: 0, responses: tokens.map(() => ({ success: true })) };
      }
    };
    const db = createMockFirestore({
      'stories/s1': { authorId: 'uA', authorUsername: 'djalex', isArchived: false },
      'stories/s_exp': { authorId: 'uA', authorUsername: 'djalex', expiresAt: { toMillis: () => 1000 } },
      'users/uB': { fcmToken: 'tok_b', storyMentionPermission: 'everyone' },
      'users/uNobody': { fcmToken: 'tok_n', storyMentionPermission: 'nobody' },
      'users/uFollowOnly': { fcmToken: 'tok_f', storyMentionPermission: 'following' }
    });

    // 1. Valid mention delivers exactly once
    const res1 = await onStoryMentionCreatedCore({
      storyId: 's1',
      mentionId: 'men1',
      mentionData: { authorId: 'uA', mentionedUserId: 'uB' },
      eventId: 'evt_m1',
      firestore: db,
      messagingClient: mockMessaging,
      nowMs: 1700000000000
    });
    assert.strictEqual(res1.skipped, false);
    assert.strictEqual(sentPayloads.length, 1);
    assert.strictEqual(sentPayloads[0].data.type, 'story_mention');
    assert.strictEqual(sentPayloads[0].data.target_id, 's1');

    // 2. Duplicate retry is skipped idempotently
    const resDup = await onStoryMentionCreatedCore({
      storyId: 's1',
      mentionId: 'men1',
      mentionData: { authorId: 'uA', mentionedUserId: 'uB' },
      eventId: 'evt_m1',
      firestore: db,
      messagingClient: mockMessaging,
      nowMs: 1700000000000
    });
    assert.strictEqual(resDup.skipped, true);
    assert.strictEqual(sentPayloads.length, 1);

    // 3. Nobody permission skipped
    const resNobody = await onStoryMentionCreatedCore({
      storyId: 's1',
      mentionId: 'men2',
      mentionData: { authorId: 'uA', mentionedUserId: 'uNobody' },
      eventId: 'evt_m2',
      firestore: db,
      messagingClient: mockMessaging
    });
    assert.strictEqual(resNobody.reason, 'mention_permission_nobody');

    // 4. Following-only permission skipped when not following
    const resFollow = await onStoryMentionCreatedCore({
      storyId: 's1',
      mentionId: 'men3',
      mentionData: { authorId: 'uA', mentionedUserId: 'uFollowOnly' },
      eventId: 'evt_m3',
      firestore: db,
      messagingClient: mockMessaging
    });
    assert.strictEqual(resFollow.reason, 'mention_permission_not_following');

    // 5. Expired story skipped
    const resExp = await onStoryMentionCreatedCore({
      storyId: 's_exp',
      mentionId: 'men4',
      mentionData: { authorId: 'uA', mentionedUserId: 'uB' },
      eventId: 'evt_m4',
      firestore: db,
      messagingClient: mockMessaging,
      nowMs: 2000
    });
    assert.strictEqual(resExp.reason, 'story_expired');
  });

  await test('21. onStoryMentionCreatedCore never notifies unauthorized recipients (hiddenFrom, close_friends, followers/private)', async () => {
    const db = createMockFirestore({
      'users/uA': { uid: 'uA', username: 'creator_a', is_private: true },
      'users/uB': { uid: 'uB', fcmTokens: ['tokB'], notifyActivity: true, storyMentionPermission: 'everyone' },
      'users/uC': { uid: 'uC', fcmTokens: ['tokC'], notifyActivity: true, storyMentionPermission: 'everyone' },
      'followers/uA/userFollowers/uB': { uid: 'uB' },
      'stories/s_hidden': { authorId: 'uA', audience: 'everyone', hiddenFrom: ['uB'], isArchived: false },
      'stories/s_cf': { authorId: 'uA', audience: 'close_friends', isArchived: false },
      'stories/s_priv': { authorId: 'uA', audience: 'everyone', isArchived: false }
    });

    const sent = [];
    const mockMessaging = {
      async sendEachForMulticast({ tokens, data }) {
        sent.push({ tokens, data });
        return { successCount: tokens.length, failureCount: 0, responses: tokens.map(() => ({ success: true })) };
      }
    };

    const rHidden = await onStoryMentionCreatedCore({
      storyId: 's_hidden',
      mentionId: 'm_h',
      mentionData: { authorId: 'uA', mentionedUserId: 'uB' },
      eventId: 'evt_h',
      firestore: db,
      messagingClient: mockMessaging
    });
    assert.strictEqual(rHidden.reason, 'hidden_from_recipient');

    const rCf = await onStoryMentionCreatedCore({
      storyId: 's_cf',
      mentionId: 'm_cf',
      mentionData: { authorId: 'uA', mentionedUserId: 'uB' },
      eventId: 'evt_cf',
      firestore: db,
      messagingClient: mockMessaging
    });
    assert.strictEqual(rCf.reason, 'not_close_friend');

    const rPrivC = await onStoryMentionCreatedCore({
      storyId: 's_priv',
      mentionId: 'm_pc',
      mentionData: { authorId: 'uA', mentionedUserId: 'uC' },
      eventId: 'evt_pc',
      firestore: db,
      messagingClient: mockMessaging
    });
    assert.strictEqual(rPrivC.reason, 'not_follower');
    assert.strictEqual(sent.length, 0);

    const rPrivB = await onStoryMentionCreatedCore({
      storyId: 's_priv',
      mentionId: 'm_pb',
      mentionData: { authorId: 'uA', mentionedUserId: 'uB' },
      eventId: 'evt_pb',
      firestore: db,
      messagingClient: mockMessaging
    });
    assert.strictEqual(rPrivB.skipped, false);
    assert.strictEqual(sent.length, 1);
  });

  console.log(`RESULTS: ${passed} PASSED, 0 FAILED`);
}

runTests().catch((err) => {
  console.error(err);
  process.exit(1);
});
