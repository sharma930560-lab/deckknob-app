/**
 * DECKKNOB v1.0.4 — Direct & Group Messaging Security Rules Test Suite
 * 
 * Tests the 15 mandatory authorization scenarios against frontend/firestore.rules
 */

import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PROJECT_ID = 'deckknob-684f7-test';
const RULES_PATH = path.resolve(__dirname, 'firestore.rules');

async function runTestSuite() {
  console.log('====================================================');
  console.log('DECKKNOB v1.0.4 — FIRESTORE RULES SECURITY TEST SUITE');
  console.log('====================================================');
  console.log(`Reading rules from: ${RULES_PATH}`);

  const rules = fs.readFileSync(RULES_PATH, 'utf8');

  let testEnv;
  try {
    testEnv = await initializeTestEnvironment({
      projectId: PROJECT_ID,
      firestore: {
        rules: rules,
        host: '127.0.0.1',
        port: 8080
      }
    });
  } catch (err) {
    console.error('Failed to initialize test environment with emulator:', err.message);
    console.log('Verifying rules offline syntax validation...');
    process.exit(1);
  }

  let passed = 0;
  let failed = 0;

  async function test(name, fn) {
    try {
      await fn();
      console.log(`[PASS] ${name}`);
      passed++;
    } catch (err) {
      console.error(`[FAIL] ${name}: ${err.message}`);
      failed++;
    }
  }

  try {
    // Clear data before tests
    await testEnv.clearFirestore();

    // Setup initial data via admin context
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const db = context.firestore();

      // Create a direct chat between userA and userB
      await db.collection('chats').doc('userA_userB').set({
        type: 'direct',
        participants: ['userA', 'userB'],
        lastMessage: 'Initial message',
        updatedAt: new Date()
      });

      // Add a message in direct chat
      await db.collection('chats').doc('userA_userB').collection('messages').doc('msg1').set({
        senderId: 'userA',
        text: 'Hello from A',
        createdAt: new Date()
      });

      // Blocked user relationship: userA blocks userBlocked
      await db.collection('blocked').doc('userA').collection('blockedUsers').doc('userBlocked').set({
        blockedAt: new Date()
      });

      // Create a group chat
      await db.collection('chats').doc('group_alpha').set({
        type: 'group',
        name: 'Alpha Crew',
        description: 'Test Group',
        ownerId: 'groupOwner',
        adminIds: ['groupOwner', 'groupAdmin'],
        participants: ['groupOwner', 'groupAdmin', 'groupMember'],
        memberCount: 3,
        updatedAt: new Date()
      });

      // Message in group chat
      await db.collection('chats').doc('group_alpha').collection('messages').doc('gmsg1').set({
        senderId: 'groupOwner',
        senderName: 'Owner',
        text: 'Welcome to Alpha Crew',
        createdAt: new Date()
      });
    });

    console.log('\n--- DIRECT MESSAGING TESTS ---');

    // Scenario 1: Authenticated participant can read own direct chat
    await test('Scenario 1: Authenticated participant (userA) can read own direct chat', async () => {
      const client = testEnv.authenticatedContext('userA').firestore();
      await assertSucceeds(client.collection('chats').doc('userA_userB').get());
    });

    // Scenario 2: Non-participant cannot read direct chat
    await test('Scenario 2: Non-participant (userC) cannot read direct chat', async () => {
      const client = testEnv.authenticatedContext('userC').firestore();
      await assertFails(client.collection('chats').doc('userA_userB').get());
    });

    // Scenario 3: Participant can send message to valid direct chat
    await test('Scenario 3: Participant (userB) can send message to valid direct chat', async () => {
      const client = testEnv.authenticatedContext('userB').firestore();
      await assertSucceeds(client.collection('chats').doc('userA_userB').collection('messages').add({
        senderId: 'userB',
        text: 'Hey userA!',
        createdAt: new Date()
      }));
    });

    // Scenario 4: Non-participant cannot send message to direct chat
    await test('Scenario 4: Non-participant (userC) cannot send message to direct chat', async () => {
      const client = testEnv.authenticatedContext('userC').firestore();
      await assertFails(client.collection('chats').doc('userA_userB').collection('messages').add({
        senderId: 'userC',
        text: 'Intruding message',
        createdAt: new Date()
      }));
    });

    // Scenario 5: Blocked user cannot create or send message to direct chat
    await test('Scenario 5: Blocked user cannot create direct chat with blocker', async () => {
      const client = testEnv.authenticatedContext('userBlocked').firestore();
      await assertFails(client.collection('chats').doc('userA_userBlocked').set({
        type: 'direct',
        participants: ['userA', 'userBlocked'],
        updatedAt: new Date()
      }));
    });

    // Scenario 6: Cannot tamper with senderId (must equal auth.uid)
    await test('Scenario 6: Cannot send message with spoofed senderId', async () => {
      const client = testEnv.authenticatedContext('userB').firestore();
      await assertFails(client.collection('chats').doc('userA_userB').collection('messages').add({
        senderId: 'userA', // Tampered senderId
        text: 'Impersonating userA',
        createdAt: new Date()
      }));
    });

    console.log('\n--- GROUP CHAT TESTS ---');

    // Scenario 7: Authenticated user can create valid group chat with themselves as owner/admin
    await test('Scenario 7: Authenticated user can create valid group chat', async () => {
      const client = testEnv.authenticatedContext('newCreator').firestore();
      await assertSucceeds(client.collection('chats').doc('group_new').set({
        type: 'group',
        name: 'New Squad',
        description: 'New squad description',
        ownerId: 'newCreator',
        adminIds: ['newCreator'],
        participants: ['newCreator', 'userA'],
        memberCount: 2,
        updatedAt: new Date()
      }));
    });

    // Scenario 8: User cannot create group chat without being in participants
    await test('Scenario 8: User cannot create group chat without being participant', async () => {
      const client = testEnv.authenticatedContext('attacker').firestore();
      await assertFails(client.collection('chats').doc('group_spoofed').set({
        type: 'group',
        name: 'Spoofed Group',
        ownerId: 'attacker',
        adminIds: ['attacker'],
        participants: ['userA', 'userB'], // Attacker omitted
        memberCount: 2,
        updatedAt: new Date()
      }));
    });

    // Scenario 9: Group member can read group chat
    await test('Scenario 9: Group member (groupMember) can read group chat', async () => {
      const client = testEnv.authenticatedContext('groupMember').firestore();
      await assertSucceeds(client.collection('chats').doc('group_alpha').get());
    });

    // Scenario 10: Non-member cannot read group chat
    await test('Scenario 10: Non-member (userC) cannot read group chat', async () => {
      const client = testEnv.authenticatedContext('userC').firestore();
      await assertFails(client.collection('chats').doc('group_alpha').get());
    });

    // Scenario 11: Group member can send message to group chat
    await test('Scenario 11: Group member can send message to group chat', async () => {
      const client = testEnv.authenticatedContext('groupMember').firestore();
      await assertSucceeds(client.collection('chats').doc('group_alpha').collection('messages').add({
        senderId: 'groupMember',
        senderName: 'Member User',
        text: 'Hello group!',
        createdAt: new Date()
      }));
    });

    // Scenario 12: Non-member cannot send message to group chat
    await test('Scenario 12: Non-member cannot send message to group chat', async () => {
      const client = testEnv.authenticatedContext('userC').firestore();
      await assertFails(client.collection('chats').doc('group_alpha').collection('messages').add({
        senderId: 'userC',
        text: 'Unauthorized group message',
        createdAt: new Date()
      }));
    });

    // Scenario 13: Group admin can update group name/description/members
    await test('Scenario 13: Group admin can update group name', async () => {
      const client = testEnv.authenticatedContext('groupAdmin').firestore();
      await assertSucceeds(client.collection('chats').doc('group_alpha').update({
        name: 'Alpha Crew V2',
        updatedAt: new Date()
      }));
    });

    // Scenario 14: Non-admin member cannot update group name/description
    await test('Scenario 14: Non-admin member cannot update group metadata', async () => {
      const client = testEnv.authenticatedContext('groupMember').firestore();
      await assertFails(client.collection('chats').doc('group_alpha').update({
        name: 'Hacked Alpha Crew'
      }));
    });

    // Scenario 15: Member can leave group (remove themselves from participants)
    await test('Scenario 15: Group member can leave group', async () => {
      const client = testEnv.authenticatedContext('groupMember').firestore();
      await assertSucceeds(client.collection('chats').doc('group_alpha').update({
        participants: ['groupOwner', 'groupAdmin'],
        memberCount: 2,
        updatedAt: new Date()
      }));
    });

    // Scenario 16: Admin cannot change group owner
    await test('Scenario 16: Group admin cannot change group owner', async () => {
      const client = testEnv.authenticatedContext('groupAdmin').firestore();
      await assertFails(client.collection('chats').doc('group_alpha').update({
        ownerId: 'groupAdmin' // Hostile takeover attempt
      }));
    });

    // Scenario 17: Admin cannot remove group owner from participants
    await test('Scenario 17: Group admin cannot remove owner from participants', async () => {
      const client = testEnv.authenticatedContext('groupAdmin').firestore();
      await assertFails(client.collection('chats').doc('group_alpha').update({
        participants: ['groupAdmin', 'groupMember'], // Owner removed
        memberCount: 2
      }));
    });

    // Scenario 18: Normal member cannot promote self to admin
    await test('Scenario 18: Regular member cannot promote self to admin', async () => {
      const client = testEnv.authenticatedContext('groupMember').firestore();
      await assertFails(client.collection('chats').doc('group_alpha').update({
        adminIds: ['groupOwner', 'groupAdmin', 'groupMember']
      }));
    });

    // Scenario 19: Only group owner can delete group (Admin cannot delete)
    await test('Scenario 19: Group admin cannot delete group; Owner can delete group', async () => {
      const adminClient = testEnv.authenticatedContext('groupAdmin').firestore();
      await assertFails(adminClient.collection('chats').doc('group_alpha').delete());

      const ownerClient = testEnv.authenticatedContext('groupOwner').firestore();
      await assertSucceeds(ownerClient.collection('chats').doc('group_alpha').delete());
    });

    console.log('\n--- REMOTE CONFIG & SOCIAL COLLECTIONS TESTS ---');

    // Scenario 20: Unauthenticated & authenticated clients can read app_config/android
    await test('Scenario 20: Any client (unauth/auth) can read app_config/android', async () => {
      const unauthClient = testEnv.unauthenticatedContext().firestore();
      await assertSucceeds(unauthClient.collection('app_config').doc('android').get());

      const authClient = testEnv.authenticatedContext('userA').firestore();
      await assertSucceeds(authClient.collection('app_config').doc('android').get());
    });

    // Scenario 21: Client writes to app_config are strictly denied
    await test('Scenario 21: Client writes to app_config are denied', async () => {
      const unauthClient = testEnv.unauthenticatedContext().firestore();
      await assertFails(unauthClient.collection('app_config').doc('android').set({ maintenance_mode: true }));

      const authClient = testEnv.authenticatedContext('userA').firestore();
      await assertFails(authClient.collection('app_config').doc('android').set({ maintenance_mode: true }));
    });

    // Scenario 22: Mentions: author can create; non-author cannot create
    await test('Scenario 22: Mentions: Author can create; spoofed author fails', async () => {
      const authorClient = testEnv.authenticatedContext('userA').firestore();
      await assertSucceeds(authorClient.collection('mentions').add({
        authorId: 'userA',
        mentionedUid: 'userB',
        type: 'post',
        createdAt: new Date()
      }));

      await assertFails(authorClient.collection('mentions').add({
        authorId: 'userB', // Spoofed
        mentionedUid: 'userC',
        type: 'post'
      }));
    });

    // Scenario 23: Mentions: Non-author cannot delete mention
    await test('Scenario 23: Mentions: Non-author cannot delete mention', async () => {
      let mentionId;
      await testEnv.withSecurityRulesDisabled(async (context) => {
        const doc = await context.firestore().collection('mentions').add({
          authorId: 'userA',
          mentionedUid: 'userB'
        });
        mentionId = doc.id;
      });

      const attackerClient = testEnv.authenticatedContext('userAttacker').firestore();
      await assertFails(attackerClient.collection('mentions').doc(mentionId).delete());

      const ownerClient = testEnv.authenticatedContext('userA').firestore();
      await assertSucceeds(ownerClient.collection('mentions').doc(mentionId).delete());
    });

    // Scenario 24: Music: Creator can create original track; non-creator cannot delete
    await test('Scenario 24: Music: Creator attribution required on create; delete restricted', async () => {
      const creatorClient = testEnv.authenticatedContext('creatorA').firestore();
      const trackDoc = await creatorClient.collection('music').add({
        title: 'Deep Midnight',
        userId: 'creatorA',
        attribution: 'Uploaded by user creatorA',
        createdAt: new Date()
      });

      const intruderClient = testEnv.authenticatedContext('intruder').firestore();
      await assertFails(intruderClient.collection('music').doc(trackDoc.id).delete());

      await assertSucceeds(creatorClient.collection('music').doc(trackDoc.id).delete());
    });

    // Scenario 25: VenueReviews: Author can create; non-author cannot delete
    await test('Scenario 25: VenueReviews: Author attribution required; delete restricted to author', async () => {
      const authorClient = testEnv.authenticatedContext('reviewerA').firestore();
      const reviewDoc = await authorClient.collection('venueReviews').add({
        venueId: 'venue_omnia',
        authorId: 'reviewerA',
        rating: 5,
        text: 'Great sound system!',
        createdAt: new Date()
      });

      const intruderClient = testEnv.authenticatedContext('intruder').firestore();
      await assertFails(intruderClient.collection('venueReviews').doc(reviewDoc.id).delete());

      await assertSucceeds(authorClient.collection('venueReviews').doc(reviewDoc.id).delete());
    });

    // Scenario 26: CheckIns: User can create own check-in; cannot check in for another user
    await test('Scenario 26: CheckIns: User can create own check-in; spoofed userId fails', async () => {
      const userClient = testEnv.authenticatedContext('userA').firestore();
      await assertSucceeds(userClient.collection('checkIns').add({
        venueId: 'venue_omnia',
        userId: 'userA',
        createdAt: new Date()
      }));

      await assertFails(userClient.collection('checkIns').add({
        venueId: 'venue_omnia',
        userId: 'userB', // Spoofed
        createdAt: new Date()
      }));
    });

    // Scenario 27: Hashtags: Creator can create; non-creator cannot delete
    await test('Scenario 27: Hashtags: Creator attribution required; delete restricted', async () => {
      const userClient = testEnv.authenticatedContext('userA').firestore();
      const tagDoc = await userClient.collection('hashtags').add({
        name: 'techno2026',
        createdBy: 'userA',
        createdAt: new Date()
      });

      const intruderClient = testEnv.authenticatedContext('intruder').firestore();
      await assertFails(intruderClient.collection('hashtags').doc(tagDoc.id).delete());

      await assertSucceeds(userClient.collection('hashtags').doc(tagDoc.id).delete());
    });

    console.log('\n--- ADVERSARIAL GROUP, MUSIC & SOCIAL INTEGRITY TESTS ---');

    // Scenario 28: Group admin cannot demote group owner from adminIds
    await test('Scenario 28: Group admin cannot demote group owner from adminIds', async () => {
      await testEnv.withSecurityRulesDisabled(async (context) => {
        await context.firestore().collection('chats').doc('group_demote_test').set({
          type: 'group',
          name: 'Demote Test',
          ownerId: 'owner1',
          adminIds: ['owner1', 'admin1'],
          participants: ['owner1', 'admin1', 'member1'],
          memberCount: 3,
          updatedAt: new Date()
        });
      });
      const adminClient = testEnv.authenticatedContext('admin1').firestore();
      await assertFails(adminClient.collection('chats').doc('group_demote_test').update({
        adminIds: ['admin1'], // attempted demotion of owner1
        updatedAt: new Date()
      }));
    });

    // Scenario 29: Group admin cannot promote non-participant to admin
    await test('Scenario 29: Group admin cannot promote non-participant to admin', async () => {
      const adminClient = testEnv.authenticatedContext('admin1').firestore();
      await assertFails(adminClient.collection('chats').doc('group_demote_test').update({
        adminIds: ['owner1', 'admin1', 'outsiderUser'], // outsiderUser is not in participants
        updatedAt: new Date()
      }));
    });

    // Scenario 30: Group admin cannot modify protected group fields
    await test('Scenario 30: Group admin cannot modify protected group fields', async () => {
      const adminClient = testEnv.authenticatedContext('admin1').firestore();
      await assertFails(adminClient.collection('chats').doc('group_demote_test').update({
        type: 'direct', // Attempting to change group to direct
        updatedAt: new Date()
      }));
      await assertFails(adminClient.collection('chats').doc('group_demote_test').update({
        arbitrarySensitiveField: 'injectedValue',
        updatedAt: new Date()
      }));
    });

    // Scenario 31: Regular member cannot remove another member
    await test('Scenario 31: Regular member cannot remove another member', async () => {
      const memberClient = testEnv.authenticatedContext('member1').firestore();
      await assertFails(memberClient.collection('chats').doc('group_demote_test').update({
        participants: ['owner1', 'member1'], // member1 tries to remove admin1
        memberCount: 2,
        updatedAt: new Date()
      }));
    });

    // Scenario 32: Message preview update with spoofed lastSenderId is denied
    await test('Scenario 32: Message preview update with spoofed lastSenderId is denied', async () => {
      const memberClient = testEnv.authenticatedContext('member1').firestore();
      await assertFails(memberClient.collection('chats').doc('group_demote_test').update({
        lastMessage: 'Spoofed message',
        lastMessageAt: new Date(),
        lastSenderId: 'owner1', // Spoofed sender
        readBy: ['member1'],
        updatedAt: new Date()
      }));
    });

    // Scenario 33: Legitimate message preview update by active member succeeds
    await test('Scenario 33: Legitimate message preview update by active member succeeds', async () => {
      const memberClient = testEnv.authenticatedContext('member1').firestore();
      await assertSucceeds(memberClient.collection('chats').doc('group_demote_test').update({
        lastMessage: 'Legit message',
        lastMessageAt: new Date(),
        lastSenderId: 'member1',
        readBy: ['member1'],
        updatedAt: new Date()
      }));
    });

    // Scenario 34: Message preview update cannot tamper with group metadata
    await test('Scenario 34: Message preview update cannot tamper with group metadata', async () => {
      const memberClient = testEnv.authenticatedContext('member1').firestore();
      await assertFails(memberClient.collection('chats').doc('group_demote_test').update({
        name: 'Hijacked Group Name',
        lastMessage: 'Legit message',
        lastMessageAt: new Date(),
        lastSenderId: 'member1',
        readBy: ['member1'],
        updatedAt: new Date()
      }));
    });

    // Scenario 35: Direct chat participant array cannot be mutated or extended
    await test('Scenario 35: Direct chat participant array cannot be mutated or extended', async () => {
      const clientA = testEnv.authenticatedContext('userA').firestore();
      await assertFails(clientA.collection('chats').doc('userA_userB').update({
        participants: ['userA', 'userB', 'userC'] // Attempt to inject 3rd participant
      }));
    });

    // Scenario 36: Music: Spoofed attribution and wildcard regex bypass is rejected
    await test('Scenario 36: Music: Spoofed attribution and wildcard regex bypass is rejected', async () => {
      const attackerClient = testEnv.authenticatedContext('attacker').firestore();
      // Attacker crafts attribution string pretending to be victim
      await assertFails(attackerClient.collection('music').add({
        title: 'Fake Track',
        attribution: 'Uploaded by user victimUser',
        createdAt: new Date()
      }));
      // Attacker crafts attribution string containing victimUser and attacker
      await assertFails(attackerClient.collection('music').add({
        title: 'Crafted Track',
        attribution: 'Uploaded by user victimUser and attacker',
        createdAt: new Date()
      }));
    });

    // Scenario 37: Music: Creator cannot transfer ownership on update
    await test('Scenario 37: Music: Creator cannot transfer ownership on update', async () => {
      let trackId;
      await testEnv.withSecurityRulesDisabled(async (context) => {
        const doc = await context.firestore().collection('music').add({
          title: 'Original Song',
          userId: 'creatorA',
          attribution: 'Uploaded by user creatorA',
          createdAt: new Date()
        });
        trackId = doc.id;
      });

      const creatorClient = testEnv.authenticatedContext('creatorA').firestore();
      // Attempt to transfer userId to buyerB
      await assertFails(creatorClient.collection('music').doc(trackId).update({
        userId: 'buyerB'
      }));
      // Legitimate metadata update succeeds
      await assertSucceeds(creatorClient.collection('music').doc(trackId).update({
        title: 'Original Song (Remastered)'
      }));
    });

    // Scenario 38: Mentions: authorId cannot be changed on update
    await test('Scenario 38: Mentions: authorId cannot be changed on update', async () => {
      let mentionId;
      await testEnv.withSecurityRulesDisabled(async (context) => {
        const doc = await context.firestore().collection('mentions').add({
          authorId: 'author1',
          mentionedUid: 'target1',
          type: 'post'
        });
        mentionId = doc.id;
      });
      const authorClient = testEnv.authenticatedContext('author1').firestore();
      await assertFails(authorClient.collection('mentions').doc(mentionId).update({
        authorId: 'transferredAuthor'
      }));
    });

    // Scenario 39: VenueReviews: authorId cannot be changed on update
    await test('Scenario 39: VenueReviews: authorId cannot be changed on update', async () => {
      let reviewId;
      await testEnv.withSecurityRulesDisabled(async (context) => {
        const doc = await context.firestore().collection('venueReviews').add({
          authorId: 'reviewer1',
          venueId: 'v1',
          rating: 4
        });
        reviewId = doc.id;
      });
      const authorClient = testEnv.authenticatedContext('reviewer1').firestore();
      await assertFails(authorClient.collection('venueReviews').doc(reviewId).update({
        authorId: 'transferredReviewer'
      }));
    });

    // Scenario 40: CheckIns: userId cannot be changed on update
    await test('Scenario 40: CheckIns: userId cannot be changed on update', async () => {
      let checkInId;
      await testEnv.withSecurityRulesDisabled(async (context) => {
        const doc = await context.firestore().collection('checkIns').add({
          userId: 'checker1',
          venueId: 'v1'
        });
        checkInId = doc.id;
      });
      const checkerClient = testEnv.authenticatedContext('checker1').firestore();
      await assertFails(checkerClient.collection('checkIns').doc(checkInId).update({
        userId: 'transferredChecker'
      }));
    });

    // Scenario 41: Hashtags: createdBy cannot be changed on update
    await test('Scenario 41: Hashtags: createdBy cannot be changed on update', async () => {
      let tagId;
      await testEnv.withSecurityRulesDisabled(async (context) => {
        const doc = await context.firestore().collection('hashtags').add({
          name: 'rave2026',
          createdBy: 'creator1'
        });
        tagId = doc.id;
      });
      const creatorClient = testEnv.authenticatedContext('creator1').firestore();
      await assertFails(creatorClient.collection('hashtags').doc(tagId).update({
        createdBy: 'transferredCreator'
      }));
    });

    // Scenario 42: Unauthenticated creation denied across all social collections
    await test('Scenario 42: Unauthenticated creation denied across mentions, music, venueReviews, checkIns, hashtags', async () => {
      const unauthClient = testEnv.unauthenticatedContext().firestore();
      await assertFails(unauthClient.collection('mentions').add({ authorId: 'anon' }));
      await assertFails(unauthClient.collection('music').add({ userId: 'anon', title: 'Anon' }));
      await assertFails(unauthClient.collection('venueReviews').add({ authorId: 'anon', venueId: 'v1' }));
      await assertFails(unauthClient.collection('checkIns').add({ userId: 'anon', venueId: 'v1' }));
      await assertFails(unauthClient.collection('hashtags').add({ createdBy: 'anon', name: 'anon' }));
    });

    console.log('\n--- THREE-ISSUE FINAL SECURITY SIGN-OFF TESTS ---');

    // Scenario 43: Member cannot erase another member's read receipt
    await test('Scenario 43: Group member cannot erase existing read receipts', async () => {
      await testEnv.withSecurityRulesDisabled(async (context) => {
        await context.firestore().collection('chats').doc('group_read_receipts').set({
          type: 'group',
          name: 'Receipt Crew',
          ownerId: 'owner1',
          adminIds: ['owner1'],
          participants: ['owner1', 'memberA', 'memberB'],
          readBy: ['owner1', 'memberA'],
          memberCount: 3,
          updatedAt: new Date()
        });
      });
      const memberB = testEnv.authenticatedContext('memberB').firestore();
      // MemberB tries to overwrite readBy erasing memberA
      await assertFails(memberB.collection('chats').doc('group_read_receipts').update({
        readBy: ['owner1', 'memberB'], // memberA erased
        updatedAt: new Date()
      }));
    });

    // Scenario 44: Member cannot mark another user as having read the chat
    await test('Scenario 44: Group member cannot mark another user as having read the chat', async () => {
      const memberB = testEnv.authenticatedContext('memberB').firestore();
      // MemberB tries to add memberC or mark owner1 and memberB without being alone
      await assertFails(memberB.collection('chats').doc('group_read_receipts').update({
        readBy: ['owner1', 'memberA', 'memberB', 'memberC'], // added outsider or extra user
        updatedAt: new Date()
      }));
    });

    // Scenario 45: Member marking chat as read preserves existing receipts and adds only self
    await test('Scenario 45: Member legitimately marking chat as read succeeds', async () => {
      const memberB = testEnv.authenticatedContext('memberB').firestore();
      await assertSucceeds(memberB.collection('chats').doc('group_read_receipts').update({
        readBy: ['owner1', 'memberA', 'memberB'],
        updatedAt: new Date()
      }));
    });

    // Scenario 46: Sender sending new message cannot mark another user as having read
    await test('Scenario 46: Sender sending message cannot mark other users as read', async () => {
      const memberA = testEnv.authenticatedContext('memberA').firestore();
      await assertFails(memberA.collection('chats').doc('group_read_receipts').update({
        lastMessage: 'Brand new text',
        lastMessageAt: new Date(),
        lastSenderId: 'memberA',
        readBy: ['memberA', 'memberB'], // memberB has not read yet!
        updatedAt: new Date()
      }));
    });

    // Scenario 47: Sender sending message with own read receipt succeeds
    await test('Scenario 47: Sender sending message with own read receipt succeeds', async () => {
      const memberA = testEnv.authenticatedContext('memberA').firestore();
      await assertSucceeds(memberA.collection('chats').doc('group_read_receipts').update({
        lastMessage: 'Brand new text',
        lastMessageAt: new Date(),
        lastSenderId: 'memberA',
        readBy: ['memberA'],
        updatedAt: new Date()
      }));
    });

    // Scenario 48: Music: Conflicting owner fields denies access to first account (userId holder)
    await test('Scenario 48: Music: Conflicting owner fields denies access to userId account', async () => {
      let conflictTrackId;
      await testEnv.withSecurityRulesDisabled(async (context) => {
        const doc = await context.firestore().collection('music').add({
          title: 'Conflicted Audio',
          userId: 'creatorA',
          attribution: 'Uploaded by user creatorB', // conflicting attribution!
          createdAt: new Date()
        });
        conflictTrackId = doc.id;
      });

      const clientA = testEnv.authenticatedContext('creatorA').firestore();
      await assertFails(clientA.collection('music').doc(conflictTrackId).delete());
      await assertFails(clientA.collection('music').doc(conflictTrackId).update({ title: 'Hacked' }));
    });

    // Scenario 49: Music: Conflicting owner fields denies access to second account (attribution holder)
    await test('Scenario 49: Music: Conflicting owner fields denies access to attribution account', async () => {
      const clientB = testEnv.authenticatedContext('creatorB').firestore();
      let conflictTrackId;
      await testEnv.withSecurityRulesDisabled(async (context) => {
        const doc = await context.firestore().collection('music').add({
          title: 'Conflicted Audio 2',
          userId: 'creatorA',
          attribution: 'Uploaded by user creatorB',
          createdAt: new Date()
        });
        conflictTrackId = doc.id;
      });
      await assertFails(clientB.collection('music').doc(conflictTrackId).delete());
      await assertFails(clientB.collection('music').doc(conflictTrackId).update({ title: 'Hacked' }));
    });

    // Scenario 50: Music: New documents require canonical userId matching auth.uid
    await test('Scenario 50: Music: New document creation requires canonical userId matching auth.uid', async () => {
      const clientA = testEnv.authenticatedContext('creatorA').firestore();
      // Missing userId
      await assertFails(clientA.collection('music').add({
        title: 'No UserId Track',
        attribution: 'Uploaded by user creatorA',
        createdAt: new Date()
      }));
      // Canonical creation succeeds
      await assertSucceeds(clientA.collection('music').add({
        title: 'Valid Canonical Track',
        userId: 'creatorA',
        attribution: 'Uploaded by user creatorA',
        createdAt: new Date()
      }));
    });

    // Scenario 51: Music: Pure legacy document without userId allows legitimate creator delete
    await test('Scenario 51: Music: Pure legacy document allows legitimate creator delete', async () => {
      let legacyId;
      await testEnv.withSecurityRulesDisabled(async (context) => {
        const doc = await context.firestore().collection('music').add({
          title: 'Pure Legacy Track',
          attribution: 'Uploaded by user legacyCreator',
          createdAt: new Date()
        });
        legacyId = doc.id;
      });
      const legacyClient = testEnv.authenticatedContext('legacyCreator').firestore();
      await assertSucceeds(legacyClient.collection('music').doc(legacyId).delete());
    });

    // Scenario 52: Music: Pure legacy document denies unauthorized delete
    await test('Scenario 52: Music: Pure legacy document denies unauthorized delete', async () => {
      let legacyId2;
      await testEnv.withSecurityRulesDisabled(async (context) => {
        const doc = await context.firestore().collection('music').add({
          title: 'Pure Legacy Track 2',
          attribution: 'Uploaded by user legacyCreator',
          createdAt: new Date()
        });
        legacyId2 = doc.id;
      });
      const intruderClient = testEnv.authenticatedContext('intruder').firestore();
      await assertFails(intruderClient.collection('music').doc(legacyId2).delete());
    });

    // Scenario 53: Music: Ownership transfer attempt on update is denied
    await test('Scenario 53: Music: Ownership transfer attempt on update is denied', async () => {
      let legitTrackId;
      await testEnv.withSecurityRulesDisabled(async (context) => {
        const doc = await context.firestore().collection('music').add({
          title: 'Legit Track',
          userId: 'creatorA',
          attribution: 'Uploaded by user creatorA',
          createdAt: new Date()
        });
        legitTrackId = doc.id;
      });
      const clientA = testEnv.authenticatedContext('creatorA').firestore();
      await assertFails(clientA.collection('music').doc(legitTrackId).update({
        userId: 'buyerB'
      }));
      await assertFails(clientA.collection('music').doc(legitTrackId).update({
        attribution: 'Uploaded by user buyerB'
      }));
    });

    // Scenario 54: Group Admin cannot promote members to admin
    await test('Scenario 54: Non-owner group admin cannot promote member to admin', async () => {
      await testEnv.withSecurityRulesDisabled(async (context) => {
        await context.firestore().collection('chats').doc('group_escalate').set({
          type: 'group',
          name: 'Escalate Test',
          ownerId: 'ownerX',
          adminIds: ['ownerX', 'adminX'],
          participants: ['ownerX', 'adminX', 'memberX'],
          memberCount: 3,
          updatedAt: new Date()
        });
      });
      const adminClient = testEnv.authenticatedContext('adminX').firestore();
      await assertFails(adminClient.collection('chats').doc('group_escalate').update({
        adminIds: ['ownerX', 'adminX', 'memberX'],
        updatedAt: new Date()
      }));
    });

    // Scenario 55: Group Admin cannot demote another admin
    await test('Scenario 55: Non-owner group admin cannot demote another admin', async () => {
      await testEnv.withSecurityRulesDisabled(async (context) => {
        await context.firestore().collection('chats').doc('group_multi_admin').set({
          type: 'group',
          name: 'Multi Admin Test',
          ownerId: 'ownerX',
          adminIds: ['ownerX', 'adminX', 'adminY'],
          participants: ['ownerX', 'adminX', 'adminY', 'memberX'],
          memberCount: 4,
          updatedAt: new Date()
        });
      });
      const adminClient = testEnv.authenticatedContext('adminX').firestore();
      // adminX tries to remove adminY from adminIds
      await assertFails(adminClient.collection('chats').doc('group_multi_admin').update({
        adminIds: ['ownerX', 'adminX'],
        updatedAt: new Date()
      }));
    });

    // Scenario 56: Group Owner can promote an active participant to admin
    await test('Scenario 56: Group owner can promote an active participant to admin', async () => {
      const ownerClient = testEnv.authenticatedContext('ownerX').firestore();
      await assertSucceeds(ownerClient.collection('chats').doc('group_escalate').update({
        adminIds: ['ownerX', 'adminX', 'memberX'],
        updatedAt: new Date()
      }));
    });

    // Scenario 57: Group Owner can transfer ownership to an active participant and admin
    await test('Scenario 57: Group owner can transfer ownership to active admin', async () => {
      const ownerClient = testEnv.authenticatedContext('ownerX').firestore();
      await assertSucceeds(ownerClient.collection('chats').doc('group_escalate').update({
        ownerId: 'adminX',
        adminIds: ['ownerX', 'adminX', 'memberX'],
        updatedAt: new Date()
      }));
    });

    // Scenario 58: Non-owner admin cannot transfer group ownership
    await test('Scenario 58: Non-owner group admin cannot transfer group ownership', async () => {
      const adminClient = testEnv.authenticatedContext('adminX').firestore();
      await assertFails(adminClient.collection('chats').doc('group_multi_admin').update({
        ownerId: 'adminX',
        adminIds: ['ownerX', 'adminX', 'adminY'],
        updatedAt: new Date()
      }));
    });

    console.log('\n--- PRODUCTION DATA COMPATIBILITY & PREFLIGHT TESTS ---');

    // Scenario 59: Existing legacy direct chat without 'type' allows participant read & message creation
    await test('Scenario 59: Legacy direct chat missing type field allows read and message post', async () => {
      await testEnv.withSecurityRulesDisabled(async (context) => {
        await context.firestore().collection('chats').doc('legacy_direct_notype').set({
          participants: ['legacyUser1', 'legacyUser2'],
          lastMessage: 'Legacy message',
          lastSenderId: 'legacyUser1',
          readBy: ['legacyUser1'],
          updatedAt: new Date()
        });
      });
      const client1 = testEnv.authenticatedContext('legacyUser1').firestore();
      await assertSucceeds(client1.collection('chats').doc('legacy_direct_notype').get());
      await assertSucceeds(client1.collection('chats').doc('legacy_direct_notype').collection('messages').add({
        senderId: 'legacyUser1',
        text: 'Continuing legacy conversation',
        createdAt: new Date()
      }));
    });

    // Scenario 60: Direct chat update with reversed participant array order succeeds
    await test('Scenario 60: Direct chat update with reversed participant array order succeeds', async () => {
      const client2 = testEnv.authenticatedContext('legacyUser2').firestore();
      await assertSucceeds(client2.collection('chats').doc('legacy_direct_notype').update({
        participants: ['legacyUser2', 'legacyUser1'], // reversed order
        lastMessage: 'Reversed participant update',
        lastSenderId: 'legacyUser2',
        updatedAt: new Date()
      }));
    });

    // Scenario 61: Re-reading chat (idempotent read receipt update) succeeds
    await test('Scenario 61: Re-reading chat (idempotent read receipt update) succeeds', async () => {
      await testEnv.withSecurityRulesDisabled(async (context) => {
        await context.firestore().collection('chats').doc('group_idempotent_read').set({
          type: 'group',
          name: 'Idempotent Crew',
          ownerId: 'ownerZ',
          adminIds: ['ownerZ'],
          participants: ['ownerZ', 'memberZ'],
          readBy: ['ownerZ', 'memberZ'], // memberZ already in readBy
          memberCount: 2,
          updatedAt: new Date()
        });
      });
      const memberClient = testEnv.authenticatedContext('memberZ').firestore();
      // memberZ re-reads (same array)
      await assertSucceeds(memberClient.collection('chats').doc('group_idempotent_read').update({
        readBy: ['ownerZ', 'memberZ'],
        updatedAt: new Date()
      }));
    });

    // Scenario 62: Duplicate UID injection in readBy is denied
    await test('Scenario 62: Duplicate UID injection in readBy is denied', async () => {
      await testEnv.withSecurityRulesDisabled(async (context) => {
        await context.firestore().collection('chats').doc('group_dup_read').set({
          type: 'group',
          name: 'Dup Read Crew',
          ownerId: 'ownerZ',
          adminIds: ['ownerZ'],
          participants: ['ownerZ', 'memberZ'],
          readBy: ['ownerZ'],
          memberCount: 2,
          updatedAt: new Date()
        });
      });
      const memberClient = testEnv.authenticatedContext('memberZ').firestore();
      // Member attempts to inject duplicate UIDs ['ownerZ', 'memberZ', 'memberZ']
      await assertFails(memberClient.collection('chats').doc('group_dup_read').update({
        readBy: ['ownerZ', 'memberZ', 'memberZ'],
        updatedAt: new Date()
      }));
    });

    // Scenario 63: Non-participant UID injection in readBy is denied
    await test('Scenario 63: Non-participant UID injection in readBy is denied', async () => {
      const memberClient = testEnv.authenticatedContext('memberZ').firestore();
      await assertFails(memberClient.collection('chats').doc('group_dup_read').update({
        readBy: ['ownerZ', 'memberZ', 'outsiderUser'],
        updatedAt: new Date()
      }));
    });

    // Scenario 64: Non-owner admin removing a regular member succeeds
    await test('Scenario 64: Non-owner admin removing a regular member succeeds', async () => {
      await testEnv.withSecurityRulesDisabled(async (context) => {
        await context.firestore().collection('chats').doc('group_remove_member').set({
          type: 'group',
          name: 'Remove Crew',
          ownerId: 'ownerR',
          adminIds: ['ownerR', 'adminR'],
          participants: ['ownerR', 'adminR', 'regularR'],
          memberCount: 3,
          updatedAt: new Date()
        });
      });
      const adminClient = testEnv.authenticatedContext('adminR').firestore();
      await assertSucceeds(adminClient.collection('chats').doc('group_remove_member').update({
        participants: ['ownerR', 'adminR'],
        memberCount: 2,
        updatedAt: new Date()
      }));
    });

    // Scenario 65: Non-owner admin removing owner is denied
    await test('Scenario 65: Non-owner admin removing owner is denied', async () => {
      const adminClient = testEnv.authenticatedContext('adminR').firestore();
      await assertFails(adminClient.collection('chats').doc('group_remove_member').update({
        participants: ['adminR'],
        memberCount: 1,
        updatedAt: new Date()
      }));
    });

    // Scenario 66: Valid legacy music record allows legitimate update
    await test('Scenario 66: Valid legacy music record allows legitimate metadata update', async () => {
      let legacyMusicId;
      await testEnv.withSecurityRulesDisabled(async (context) => {
        const doc = await context.firestore().collection('music').add({
          title: 'Legacy Vinyl',
          attribution: 'Uploaded by user vinylKing',
          createdAt: new Date()
        });
        legacyMusicId = doc.id;
      });
      const kingClient = testEnv.authenticatedContext('vinylKing').firestore();
      await assertSucceeds(kingClient.collection('music').doc(legacyMusicId).update({
        title: 'Legacy Vinyl (Remastered)'
      }));
    });

    // Scenario 67: Missing app_config document does not break read capability
    await test('Scenario 67: Querying non-existent app_config document succeeds without rule crash', async () => {
      const authClient = testEnv.authenticatedContext('anyUser').firestore();
      const docSnap = await authClient.collection('app_config').doc('nonexistent_doc').get();
      if (docSnap.exists) {
        throw new Error('Doc should not exist');
      }
    });

    console.log('\n====================================================');
    console.log(`TOTAL SCENARIOS TESTED: ${passed + failed}`);
    console.log(`PASSED: ${passed}`);
    console.log(`FAILED: ${failed}`);
    console.log('====================================================');

    if (failed > 0) {
      process.exit(1);
    }
  } finally {
    await testEnv.cleanup();
  }
}

runTestSuite().catch((e) => {
  console.error('Test suite uncaught error:', e);
  process.exit(1);
});
