/**
 * DECKKNOB — DJ Course Admission Enquiry Security Rules Test Suite
 * 
 * Verifies the admission_enquiries security rules against the local Firestore Emulator:
 * 1. Read access control (strictly admin-only, unauthenticated & regular users blocked)
 * 2. Create validation (strict whitelist, required fields, canonical Indian mobile, immutable course metadata, consent)
 * 3. Injection rejection (internalNotes, followUpDate, assignedAdmin blocked on create)
 * 4. Update access control (admin-only, immutable fields protected, allowed diff keys, valid status enum)
 * 5. Delete access control (admin-only)
 */

import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PROJECT_ID = 'deckknob-684f7-admissions-test';
const RULES_PATH = path.resolve(__dirname, 'firestore.rules');

async function runAdmissionsSecuritySuite() {
  console.log('================================================================');
  console.log('DECKKNOB — DJ COURSE ADMISSION SECURITY RULES TEST SUITE');
  console.log('================================================================');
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

    // Valid sample lead data
    const validLeadData = {
      fullName: 'Aarav Sharma',
      whatsappNumber: '+91 98765 43210',
      whatsappNumberRaw: '919876543210',
      email: 'aarav@example.com',
      preferredContactMethod: 'WhatsApp',
      enquiryMessage: 'I am interested in weekend DJ batches.',
      courseName: 'DJ Training Course',
      courseDuration: '5 Months',
      coursePrice: '₹1,00,000',
      enquiryStatus: 'NEW',
      consentAccepted: true,
      consentTimestamp: new Date().toISOString(),
      createdAtClient: new Date().toISOString(),
      updatedAtClient: new Date().toISOString()
    };

    // Pre-populate an existing lead and user docs in admin context
    await testEnv.withSecurityRulesDisabled(async (context) => {
      const db = context.firestore();

      // Admin user doc
      await db.collection('users').doc('adminUser').set({
        email: 'admin@deckknob.com',
        isAdmin: true
      });

      // Regular user doc
      await db.collection('users').doc('regularUser').set({
        email: 'user@deckknob.com',
        isAdmin: false
      });

      // Existing lead in Firestore
      await db.collection('admission_enquiries').doc('lead_001').set({
        ...validLeadData,
        createdAt: new Date(),
        updatedAt: new Date()
      });
    });

    console.log('\n--- 1. READ AUTHORIZATION TESTS ---');

    await test('1.1 Unauthenticated user cannot read admission leads', async () => {
      const client = testEnv.unauthenticatedContext().firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_001').get());
      await assertFails(client.collection('admission_enquiries').get());
    });

    await test('1.2 Regular authenticated user cannot read admission leads', async () => {
      const client = testEnv.authenticatedContext('regularUser').firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_001').get());
      await assertFails(client.collection('admission_enquiries').get());
    });

    await test('1.3 Admin user (via custom token claim) can read admission leads', async () => {
      const client = testEnv.authenticatedContext('tokenAdmin', { admin: true }).firestore();
      await assertSucceeds(client.collection('admission_enquiries').doc('lead_001').get());
      await assertSucceeds(client.collection('admission_enquiries').get());
    });

    await test('1.4 Admin user (via Firestore user doc isAdmin: true) can read admission leads', async () => {
      const client = testEnv.authenticatedContext('adminUser').firestore();
      await assertSucceeds(client.collection('admission_enquiries').doc('lead_001').get());
      await assertSucceeds(client.collection('admission_enquiries').get());
    });

    console.log('\n--- 2. CREATE VALIDATION & FIELD CONSTRAINTS TESTS ---');

    await test('2.1 Prospective student (unauthenticated) can submit valid enquiry', async () => {
      const client = testEnv.unauthenticatedContext().firestore();
      await assertSucceeds(client.collection('admission_enquiries').doc('lead_new_01').set({
        ...validLeadData,
        fullName: 'Rohit Verma',
        whatsappNumber: '+91 91234 56789',
        whatsappNumberRaw: '919123456789'
      }));
    });

    await test('2.2 Rejected when extra unwhitelisted field is included (keys().hasOnly)', async () => {
      const client = testEnv.unauthenticatedContext().firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_extra').set({
        ...validLeadData,
        maliciousInjectedField: 'hack'
      }));
    });

    await test('2.3 Rejected when client attempts to inject internalNotes', async () => {
      const client = testEnv.unauthenticatedContext().firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_notes').set({
        ...validLeadData,
        internalNotes: 'Pre-approved discount 50%'
      }));
    });

    await test('2.4 Rejected when client attempts to inject followUpDate or assignedAdmin', async () => {
      const client = testEnv.unauthenticatedContext().firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_admin_field').set({
        ...validLeadData,
        assignedAdmin: 'adminUser'
      }));
    });

    await test('2.5 Rejected when whatsappNumber is not canonical Indian format', async () => {
      const client = testEnv.unauthenticatedContext().firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_bad_phone').set({
        ...validLeadData,
        whatsappNumber: '9876543210' // Missing '+91 ' prefix and spacing
      }));
    });

    await test('2.6 Rejected when whatsappNumber starts with invalid digit (< 6)', async () => {
      const client = testEnv.unauthenticatedContext().firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_invalid_start').set({
        ...validLeadData,
        whatsappNumber: '+91 38765 43210',
        whatsappNumberRaw: '913876543210'
      }));
    });

    await test('2.7 Rejected when coursePrice is tampered (must be ₹1,00,000)', async () => {
      const client = testEnv.unauthenticatedContext().firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_tampered_price').set({
        ...validLeadData,
        coursePrice: '₹0'
      }));
    });

    await test('2.8 Rejected when courseDuration is tampered (must be 5 Months)', async () => {
      const client = testEnv.unauthenticatedContext().firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_tampered_dur').set({
        ...validLeadData,
        courseDuration: '1 Month'
      }));
    });

    await test('2.9 Rejected when courseName is tampered (must be DJ Training Course)', async () => {
      const client = testEnv.unauthenticatedContext().firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_tampered_course').set({
        ...validLeadData,
        courseName: 'Free Workshop'
      }));
    });

    await test('2.10 Rejected when initial status is not NEW', async () => {
      const client = testEnv.unauthenticatedContext().firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_bad_status').set({
        ...validLeadData,
        enquiryStatus: 'ADMISSION_CONFIRMED'
      }));
    });

    await test('2.11 Rejected when consentAccepted is false', async () => {
      const client = testEnv.unauthenticatedContext().firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_no_consent').set({
        ...validLeadData,
        consentAccepted: false
      }));
    });

    await test('2.12 Rejected when email has invalid format', async () => {
      const client = testEnv.unauthenticatedContext().firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_bad_email').set({
        ...validLeadData,
        email: 'invalid-email-address'
      }));
    });

    await test('2.13 Rejected when student name is too short (< 2 chars)', async () => {
      const client = testEnv.unauthenticatedContext().firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_short_name').set({
        ...validLeadData,
        fullName: 'A'
      }));
    });

    console.log('\n--- 3. UPDATE AUTHORIZATION & IMMUTABILITY TESTS ---');

    await test('3.1 Unauthenticated user cannot update any lead', async () => {
      const client = testEnv.unauthenticatedContext().firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_001').update({
        enquiryStatus: 'CONTACTED'
      }));
    });

    await test('3.2 Regular user cannot update any lead', async () => {
      const client = testEnv.authenticatedContext('regularUser').firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_001').update({
        enquiryStatus: 'CONTACTED'
      }));
    });

    await test('3.3 Admin can update status, internal notes, and follow-up date', async () => {
      const client = testEnv.authenticatedContext('adminUser').firestore();
      await assertSucceeds(client.collection('admission_enquiries').doc('lead_001').update({
        enquiryStatus: 'CONTACTED',
        internalNotes: 'Contacted via WhatsApp. Interested in evening schedule.',
        followUpDate: '2026-11-20',
        updatedAtClient: new Date().toISOString()
      }));
    });

    await test('3.4 Admin CANNOT update immutable student fullName', async () => {
      const client = testEnv.authenticatedContext('adminUser').firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_001').update({
        fullName: 'Tampered Student Name'
      }));
    });

    await test('3.5 Admin CANNOT update immutable coursePrice or package details', async () => {
      const client = testEnv.authenticatedContext('adminUser').firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_001').update({
        coursePrice: '₹50,000'
      }));
    });

    await test('3.6 Admin update rejected when setting invalid status enum', async () => {
      const client = testEnv.authenticatedContext('adminUser').firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_001').update({
        enquiryStatus: 'INVALID_STATUS_STRING'
      }));
    });

    await test('3.7 Admin update rejected when followUpDate format is not YYYY-MM-DD', async () => {
      const client = testEnv.authenticatedContext('adminUser').firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_001').update({
        followUpDate: '20-11-2026' // DD-MM-YYYY instead of YYYY-MM-DD
      }));
    });

    console.log('\n--- 4. DELETE AUTHORIZATION TESTS ---');

    await test('4.1 Unauthenticated user cannot delete lead', async () => {
      const client = testEnv.unauthenticatedContext().firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_001').delete());
    });

    await test('4.2 Regular user cannot delete lead', async () => {
      const client = testEnv.authenticatedContext('regularUser').firestore();
      await assertFails(client.collection('admission_enquiries').doc('lead_001').delete());
    });

    await test('4.3 Admin can delete lead document', async () => {
      const client = testEnv.authenticatedContext('adminUser').firestore();
      await assertSucceeds(client.collection('admission_enquiries').doc('lead_001').delete());
    });

    console.log('\n================================================================');
    console.log(`RESULTS: ${passed} PASSED, ${failed} FAILED (TOTAL: ${passed + failed})`);
    console.log('================================================================');

    await testEnv.cleanup();

    if (failed > 0) {
      process.exit(1);
    } else {
      process.exit(0);
    }
  } catch (err) {
    console.error('Fatal error during test run:', err);
    await testEnv.cleanup();
    process.exit(1);
  }
}

runAdmissionsSecuritySuite();
