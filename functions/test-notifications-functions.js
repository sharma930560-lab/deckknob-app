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

  console.log(`RESULTS: ${passed} PASSED, 0 FAILED`);
}

runTests().catch((err) => {
  console.error(err);
  process.exit(1);
});
