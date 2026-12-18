/**
 * Admissions Lead Management & WhatsApp Integration Test Suite
 * Validates phone formatting, message template generation, lead creation,
 * metrics calculation, status transitions, and security checks.
 */

import './load-env.js';
import assert from 'node:assert';
import { 
  validateIndianMobile, 
  generatePersonalizedWhatsAppMessage, 
  getPersonalizedWhatsAppEnquiryUrl, 
  DJ_COURSE_CONFIG, 
  ADMISSION_STATUSES 
} from './src/config/djCourseConfig.js';
import { leadService } from './src/services/leadService.js';

let passed = 0;
let failed = 0;

function test(name, fn) {
  try {
    fn();
    console.log(`  ✓ ${name}`);
    passed++;
  } catch (err) {
    console.error(`  ✗ ${name}`);
    console.error(`    ${err.message}`);
    failed++;
  }
}

async function testAsync(name, fn) {
  try {
    await fn();
    console.log(`  ✓ ${name}`);
    passed++;
  } catch (err) {
    console.error(`  ✗ ${name}`);
    console.error(`    ${err.message}`);
    failed++;
  }
}

console.log('--- RUNNING ADMISSIONS & LEAD MANAGEMENT TEST SUITE ---\n');

// ── 1. Indian Mobile Number Validation Tests ──
console.log('1. Indian Mobile Number Validation:');

test('Valid 10-digit mobile starting with 9', () => {
  const res = validateIndianMobile('9876543210');
  assert.strictEqual(res.isValid, true);
  assert.strictEqual(res.normalized, '9876543210');
  assert.strictEqual(res.formatted, '+91 98765 43210');
  assert.strictEqual(res.fullInternational, '919876543210');
});

test('Valid mobile with +91 prefix and spaces', () => {
  const res = validateIndianMobile('+91 70111 81219');
  assert.strictEqual(res.isValid, true);
  assert.strictEqual(res.normalized, '7011181219');
  assert.strictEqual(res.fullInternational, '917011181219');
});

test('Valid mobile with 0 prefix and dashes', () => {
  const res = validateIndianMobile('0-88888-99999');
  assert.strictEqual(res.isValid, true);
  assert.strictEqual(res.normalized, '8888899999');
});

test('Valid mobile starting with 6, 7, 8, 9', () => {
  assert.strictEqual(validateIndianMobile('6123456789').isValid, true);
  assert.strictEqual(validateIndianMobile('7123456789').isValid, true);
  assert.strictEqual(validateIndianMobile('8123456789').isValid, true);
  assert.strictEqual(validateIndianMobile('9123456789').isValid, true);
});

test('Reject invalid numbers (starts with 1, 2, 3, 4, 5)', () => {
  assert.strictEqual(validateIndianMobile('1234567890').isValid, false);
  assert.strictEqual(validateIndianMobile('2234567890').isValid, false);
  assert.strictEqual(validateIndianMobile('5234567890').isValid, false);
});

test('Reject invalid lengths or alphabets', () => {
  assert.strictEqual(validateIndianMobile('98765').isValid, false);
  assert.strictEqual(validateIndianMobile('9876543210123').isValid, false);
  assert.strictEqual(validateIndianMobile('abcdefghij').isValid, false);
  assert.strictEqual(validateIndianMobile('').isValid, false);
  assert.strictEqual(validateIndianMobile(null).isValid, false);
});

// ── 2. WhatsApp Message Template & URL Generation ──
console.log('\n2. WhatsApp Message Template & URL Generation:');

test('Generates personalized message template matching specification exactly', () => {
  const msg = generatePersonalizedWhatsAppMessage({
    fullName: 'Aryan Sharma',
    whatsappNumber: '+91 98765 43210'
  });

  const expected = `Hi! I'm interested in joining the DJ Training Course.\n\nName: Aryan Sharma\nWhatsApp: +91 98765 43210\nCourse Package: ₹1,00,000\nDuration: 5 Months\n\nPlease share the course syllabus, class schedule, admission process, and available details.`;
  assert.strictEqual(msg, expected);
});

test('Generates URL-encoded wa.me link with phone 917011181219', () => {
  const url = getPersonalizedWhatsAppEnquiryUrl({
    fullName: 'Priya Verma',
    whatsappNumber: '+91 70111 81219'
  });

  assert.ok(url.startsWith('https://wa.me/917011181219?text='));
  const decoded = decodeURIComponent(url.replace('https://wa.me/917011181219?text=', ''));
  assert.ok(decoded.includes('Name: Priya Verma'));
  assert.ok(decoded.includes('WhatsApp: +91 70111 81219'));
  assert.ok(decoded.includes('Course Package: ₹1,00,000'));
  assert.ok(decoded.includes('Duration: 5 Months'));
});

// ── 3. Lead Creation & Validation Tests ──
console.log('\n3. Lead Creation & Validation:');

await testAsync('Rejects lead without full name or with short name', async () => {
  await assert.rejects(
    async () => {
      await leadService.createLead({
        fullName: 'A',
        whatsappNumber: '9876543210',
        consentAccepted: true
      });
    },
    /valid full name/
  );
});

await testAsync('Rejects lead without consent', async () => {
  await assert.rejects(
    async () => {
      await leadService.createLead({
        fullName: 'Aryan Sharma',
        whatsappNumber: '9876543210',
        consentAccepted: false
      });
    },
    /consent/i
  );
});

await testAsync('Rejects invalid email format if email provided', async () => {
  await assert.rejects(
    async () => {
      await leadService.createLead({
        fullName: 'Aryan Sharma',
        whatsappNumber: '9876543210',
        email: 'invalid-email',
        consentAccepted: true
      });
    },
    /valid email/i
  );
});

await testAsync('Creates standardized lead record successfully', async () => {
  // Mock localStorage in Node
  const storage = new Map();
  global.localStorage = {
    getItem: (k) => storage.get(k) || null,
    setItem: (k, v) => storage.set(k, v),
    removeItem: (k) => storage.delete(k)
  };

  const lead = await leadService.createLead({
    fullName: 'Test Candidate',
    whatsappNumber: '9876543210',
    email: 'test@example.com',
    preferredContactMethod: 'WhatsApp',
    enquiryMessage: 'Weekend batches preferred.',
    consentAccepted: true
  });

  assert.strictEqual(lead.fullName, 'Test Candidate');
  assert.strictEqual(lead.whatsappNumber, '+91 98765 43210');
  assert.strictEqual(lead.email, 'test@example.com');
  assert.strictEqual(lead.preferredContactMethod, 'WhatsApp');
  assert.strictEqual(lead.enquiryStatus, 'NEW');
  assert.strictEqual(lead.courseName, 'DJ Training Course');
  assert.strictEqual(lead.coursePrice, '₹1,00,000');
  assert.strictEqual(lead.courseDuration, '5 Months');
  assert.strictEqual(lead.consentAccepted, true);
  assert.ok(lead.leadId);
});

// ── 4. Metrics Computation & Status Progression ──
console.log('\n4. Metrics Computation & Status Progression:');

test('Computes aggregate metrics correctly across status lifecycle', () => {
  const sampleLeads = [
    { leadId: '1', enquiryStatus: 'NEW' },
    { leadId: '2', enquiryStatus: 'NEW' },
    { leadId: '3', enquiryStatus: 'CONTACTED' },
    { leadId: '4', enquiryStatus: 'FOLLOW_UP_REQUIRED' },
    { leadId: '5', enquiryStatus: 'INTERESTED' },
    { leadId: '6', enquiryStatus: 'ADMISSION_CONFIRMED' },
    { leadId: '7', enquiryStatus: 'CLOSED' }
  ];

  const m = leadService.computeMetrics(sampleLeads);
  assert.strictEqual(m.total, 7);
  assert.strictEqual(m.newCount, 2);
  assert.strictEqual(m.contacted, 1);
  assert.strictEqual(m.followUpRequired, 1);
  assert.strictEqual(m.interested, 1);
  assert.strictEqual(m.confirmed, 1);
  assert.strictEqual(m.closed, 1);
});

await testAsync('Updates lead status, internal notes and follow-up date', async () => {
  const updated = await leadService.updateLead('lead_test_123', {
    enquiryStatus: 'ADMISSION_CONFIRMED',
    internalNotes: 'Payment verified, batch allocated.',
    followUpDate: '2026-12-01'
  });

  assert.strictEqual(updated.enquiryStatus, 'ADMISSION_CONFIRMED');
  assert.strictEqual(updated.internalNotes, 'Payment verified, batch allocated.');
  assert.strictEqual(updated.followUpDate, '2026-12-01');
});

// ── Summary ──
console.log(`\n========================================`);
console.log(`RESULTS: ${passed} PASSED, ${failed} FAILED`);
console.log(`========================================\n`);

if (failed > 0) process.exit(1);
