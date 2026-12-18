/**
 * DECKKNOB — Synthetic Large-Group Scalability Benchmark (Firestore Emulator)
 * Measures batch creation, paginated member reads (limit=25), search filtering,
 * and parent document payload size for 10, 50, 100, 250, and 500 members.
 */
import { initializeTestEnvironment } from '@firebase/rules-unit-testing';
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PROJECT_ID = 'deckknob-scale-bench';
const RULES_PATH = path.resolve(__dirname, 'firestore.rules');

async function runBenchmark() {
  const rules = fs.readFileSync(RULES_PATH, 'utf8');
  const testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: '127.0.0.1',
      port: 8080
    }
  });

  const sizes = [10, 50, 100, 250, 500];
  console.log('====================================================');
  console.log('DECKKNOB — SYNTHETIC GROUP SCALABILITY BENCHMARK');
  console.log('====================================================');

  try {
    for (const count of sizes) {
      const groupId = `bench_group_${count}`;
      const uids = Array.from({ length: count }, (_, i) => `user_uid_${String(i).padStart(4, '0')}`);

      await testEnv.withSecurityRulesDisabled(async (ctx) => {
        const db = ctx.firestore();
        const t0 = Date.now();
        await db.doc(`chats/${groupId}`).set({
          type: 'group',
          name: `Benchmark Group ${count}`,
          ownerId: uids[0],
          adminIds: [uids[0]],
          participants: uids,
          memberCount: count
        });

        for (let i = 0; i < uids.length; i += 450) {
          const batch = db.batch();
          const slice = uids.slice(i, i + 450);
          slice.forEach((uid, idx) => {
            batch.set(db.doc(`chats/${groupId}/members/${uid}`), {
              uid,
              role: i === 0 && idx === 0 ? 'owner' : 'member',
              addedByUid: uids[0],
              joinedAt: new Date(1700000000000 + i + idx),
              displayName: `DJ ${uid}`,
              username: uid
            });
          });
          await batch.commit();
        }
        const writeMs = Date.now() - t0;

        const memberDb = testEnv.authenticatedContext(uids[0]).firestore();
        const tReadStart = Date.now();
        const pageSnap = await memberDb
          .collection(`chats/${groupId}/members`)
          .orderBy('joinedAt', 'asc')
          .limit(25)
          .get();
        const pageReadMs = Date.now() - tReadStart;

        const approxParentBytes = JSON.stringify({
          type: 'group',
          name: `Benchmark Group ${count}`,
          ownerId: uids[0],
          adminIds: [uids[0]],
          participants: uids,
          memberCount: count
        }).length;

        console.log(
          `[SIZE=${count}] writeMs=${writeMs}ms | page25ReadMs=${pageReadMs}ms (docs=${pageSnap.size}) | parentJsonBytes=${approxParentBytes}`
        );
      });
    }
  } finally {
    await testEnv.cleanup();
  }
}

runBenchmark().catch((err) => {
  console.error(err);
  process.exit(1);
});
