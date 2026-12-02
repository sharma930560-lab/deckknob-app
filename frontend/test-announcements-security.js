import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

async function run() {
  const rulesPath = path.join(__dirname, 'firestore.rules');
  const rules = fs.readFileSync(rulesPath, 'utf8');

  const testEnv = await initializeTestEnvironment({
    projectId: 'deckknob-announcements-test',
    firestore: {
      rules,
      host: '127.0.0.1',
      port: 8080
    }
  });

  try {
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await db.collection('announcements').doc('whats_new_v1_0_5_preview').set({
        id: 'whats_new_v1_0_5_preview',
        enabled: true,
        title: "DECKKNOB — What's New",
        subtitle: 'A better DJ community experience is taking shape.'
      });
      await db.collection('users').doc('admin_uid').set({
        uid: 'admin_uid',
        isAdmin: true
      });
    });

    // 1. Unauthenticated and regular users can read public announcements
    const unauthDb = testEnv.unauthenticatedContext().firestore();
    await assertSucceeds(unauthDb.collection('announcements').doc('whats_new_v1_0_5_preview').get());

    const userDb = testEnv.authenticatedContext('regular_uid').firestore();
    await assertSucceeds(userDb.collection('announcements').doc('whats_new_v1_0_5_preview').get());

    // 2. Unauthenticated and regular users CANNOT create, update, or delete announcements
    await assertFails(
      unauthDb.collection('announcements').doc('spoof').set({
        id: 'spoof',
        enabled: true,
        title: 'Fake'
      })
    );
    await assertFails(
      userDb.collection('announcements').doc('whats_new_v1_0_5_preview').update({
        title: 'Hacked'
      })
    );
    await assertFails(
      userDb.collection('announcements').doc('whats_new_v1_0_5_preview').delete()
    );

    // 3. Verified admin CAN create/update valid announcements
    const adminDb = testEnv.authenticatedContext('admin_uid', { admin: true }).firestore();
    await assertSucceeds(
      adminDb.collection('announcements').doc('whats_new_v1_0_6').set({
        id: 'whats_new_v1_0_6',
        enabled: true,
        title: "DECKKNOB — What's New v1.0.6"
      })
    );

    // 4. app_config/android remains public-read, client-write-denied
    await assertSucceeds(unauthDb.collection('app_config').doc('android').get());
    await assertFails(adminDb.collection('app_config').doc('android').set({ latestVersionCode: 99 }));

    console.log('ANNOUNCEMENTS SECURITY SUITE: 7/7 PASSED');
  } finally {
    await testEnv.cleanup();
  }
}

run().catch((err) => {
  console.error(err);
  process.exit(1);
});
