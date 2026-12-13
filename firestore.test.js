const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validScanPayload(userId, timestamp = new Date(Date.now() - 1000)) {
  return {
    userId,
    extractedQuestion: "2x + 3 = 9",
    topic: "Linear Algebra",
    steps: [
      {
        stepNumber: 1,
        title: "Subtract 3 from both sides",
        explanation: "Isolate the term containing x.",
        expression: "2x = 6",
      },
      {
        stepNumber: 2,
        title: "Divide by 2",
        explanation: "Solve for x.",
        expression: "x = 3",
      },
    ],
    finalAnswer: "x = 3",
    createdAt: timestamp,
    updatedAt: timestamp,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot list, get, create, update, or delete scans", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/scans`).get());
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/scans`).doc("scan_1").get()
  );
  await assertFails(
    unauthDb
      .collection(`users/${ALICE_UID}/scans`)
      .doc("scan_1")
      .set(validScanPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/scans`).doc("scan_1").delete()
  );
});

test("Owner can create, list, orderBy, update allowed fields, and delete scans", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Empty collection list query must succeed (mirrors FirestoreScanRepository.observeScans)
  await assertSucceeds(
    aliceDb
      .collection(`users/${ALICE_UID}/scans`)
      .orderBy("createdAt", "desc")
      .get()
  );

  // Create scan (mirrors FirestoreScanRepository.saveSolution)
  await assertSucceeds(
    aliceDb
      .collection(`users/${ALICE_UID}/scans`)
      .doc("scan_1")
      .set(validScanPayload(ALICE_UID, created))
  );

  // List non-empty collection with orderBy
  await assertSucceeds(
    aliceDb
      .collection(`users/${ALICE_UID}/scans`)
      .orderBy("createdAt", "desc")
      .get()
  );

  // Partial update of mutable fields succeeds while createdAt stays unchanged
  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/scans`).doc("scan_1").update({
      topic: "Algebra Basics",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Owner delete succeeds
  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/scans`).doc("scan_1").delete()
  );
});

test("Rejects @DocumentId id injection, ghost fields, future timestamps, and immutable field edits", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb
      .collection(`users/${ALICE_UID}/scans`)
      .doc("scan_1")
      .set(validScanPayload(ALICE_UID, created))
  );

  // Reject storing @DocumentId 'id' inside document fields
  await assertFails(
    aliceDb
      .collection(`users/${ALICE_UID}/scans`)
      .doc("scan_2")
      .set({
        id: "scan_2",
        ...validScanPayload(ALICE_UID, created),
      })
  );

  // Reject ghost field / shadow update
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/scans`).doc("scan_1").update({
      isVerified: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject mutating createdAt
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/scans`).doc("scan_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp (> request.time)
  await assertFails(
    aliceDb
      .collection(`users/${ALICE_UID}/scans`)
      .doc("scan_future")
      .set(validScanPayload(ALICE_UID, new Date(Date.now() + 60000)))
  );

  // Reject invalid/oversized document ID
  const hugeId = "a".repeat(200);
  await assertFails(
    aliceDb
      .collection(`users/${ALICE_UID}/scans`)
      .doc(hugeId)
      .set(validScanPayload(ALICE_UID, created))
  );
});

test("Cross-user access and UID spoofing are strictly denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context
      .firestore()
      .collection(`users/${BOB_UID}/scans`)
      .doc("bob_scan")
      .set(validScanPayload(BOB_UID, new Date(Date.now() - 10000)));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection(`users/${BOB_UID}/scans`).get());
  await assertFails(
    aliceDb.collection(`users/${BOB_UID}/scans`).doc("bob_scan").get()
  );
  await assertFails(
    aliceDb
      .collection(`users/${BOB_UID}/scans`)
      .doc("bob_scan")
      .update({ topic: "Hijacked", updatedAt: new Date(Date.now() - 1000) })
  );
  await assertFails(
    aliceDb.collection(`users/${BOB_UID}/scans`).doc("bob_scan").delete()
  );

  // Alice cannot write a document under her own path with Bob's userId
  await assertFails(
    aliceDb
      .collection(`users/${ALICE_UID}/scans`)
      .doc("spoof_scan")
      .set(validScanPayload(BOB_UID))
  );
});
