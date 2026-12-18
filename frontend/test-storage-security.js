import { readFileSync } from 'node:fs';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { ref, uploadString, getBytes, deleteObject } from 'firebase/storage';

const PROJECT_ID = 'deckknob-684f7';
const storageRules = readFileSync('storage.rules', 'utf8');

async function run() {
  const testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    storage: { rules: storageRules, host: '127.0.0.1', port: 9199 },
  });

  const unauthStorage = testEnv.unauthenticatedContext().storage();
  const storageA = testEnv.authenticatedContext('userA').storage();
  const storageB = testEnv.authenticatedContext('userB').storage();

  let passed = 0;
  let failed = 0;
  async function check(name, fn) {
    try {
      await fn();
      passed++;
      console.log(`PASS: ${name}`);
    } catch (e) {
      failed++;
      console.error(`FAIL: ${name} -> ${e?.message || e}`);
    }
  }

  await check('Owner upload to events/userA/banner.jpg allowed', async () => {
    await assertSucceeds(uploadString(ref(storageA, 'events/userA/banner.jpg'), 'fake-img', 'raw', { contentType: 'image/jpeg' }));
  });
  await check('Non-owner upload/overwrite to events/userA/banner.jpg denied', async () => {
    await assertFails(uploadString(ref(storageB, 'events/userA/banner.jpg'), 'evil', 'raw', { contentType: 'image/jpeg' }));
  });
  await check('Non-owner delete of events/userA/banner.jpg denied', async () => {
    await assertFails(deleteObject(ref(storageB, 'events/userA/banner.jpg')));
  });
  await check('Disallowed MIME type (text/html) denied on posts/userA/xss.html', async () => {
    await assertFails(uploadString(ref(storageA, 'posts/userA/xss.html'), '<script>1</script>', 'raw', { contentType: 'text/html' }));
  });
  await check('Unauthenticated read on group_media denied', async () => {
    await assertSucceeds(uploadString(ref(storageA, 'group_media/grp1/pic.jpg'), 'img', 'raw', { contentType: 'image/jpeg' }));
    await assertFails(getBytes(ref(unauthStorage, 'group_media/grp1/pic.jpg')));
  });

  await testEnv.cleanup();
  console.log(`\nSTORAGE_SUMMARY: passed=${passed} failed=${failed}`);
  if (failed > 0) process.exit(1);
}

run().catch((err) => { console.error(err); process.exit(1); });
