const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_ultron_1";
const BOB_UID = "bob_ultron_2";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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

test("Unauthenticated user cannot read or write any ULTRON collection", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(
    db.collection("users").doc(ALICE_UID).collection("conversations").get()
  );
  await assertFails(
    db.collection("users").doc(ALICE_UID).collection("memories").doc("m1").set({
      userId: ALICE_UID,
      memoryKey: "lang",
      memoryValue: "Sinhala",
      category: "PREFERENCE",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("User profile create, partial update, immutable guard, and cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Kasun",
      preferredLanguage: "SINHALA",
      responseStyle: "FRIENDLY",
      wakeWordPhrase: "Hey ULTRON",
      memoryEnabled: true,
      saveHistory: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update allowed
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredLanguage: "MIXED",
      updatedAt: updated,
    })
  );

  // Reject ghost field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: updated,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      wakeWordPhrase: "ULTRON",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: updated,
      updatedAt: updated,
    })
  );

  // Cross-user isolation
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: updated,
    })
  );
});

test("Conversations support owner create, list, delete; deny update and @DocumentId id key", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("msg_1")
      .set({
        userId: ALICE_UID,
        role: "USER",
        text: "YouTube open කරන්න",
        actionType: "OPEN_APP",
        actionSummary: "YouTube විවෘත කළා",
        offlineSource: false,
        createdAt: now,
      })
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("msg_2")
      .set({
        id: "msg_2",
        userId: ALICE_UID,
        role: "USER",
        text: "Bad payload",
        actionType: "NONE",
        offlineSource: false,
        createdAt: now,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .orderBy("createdAt", "desc")
      .get()
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("msg_1")
      .update({ text: "tampered" })
  );

  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .get()
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("conversations")
      .doc("msg_1")
      .delete()
  );
});

test("Memories and custom commands enforce schema bounds and ownership", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").set({
      userId: ALICE_UID,
      memoryKey: "ප්‍රියතම යෙදුම",
      memoryValue: "YouTube",
      category: "PREFERENCE",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").update({
      memoryValue: "WhatsApp",
      updatedAt: updated,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_bad").set({
      userId: ALICE_UID,
      memoryKey: "bad",
      memoryValue: "value",
      category: "UNKNOWN_ENUM",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("commands").doc("cmd_1").set({
      userId: ALICE_UID,
      triggerPhrase: "රෑ වුණා",
      actionType: "TORCH_ON",
      target: "",
      enabled: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("commands").doc("cmd_1").update({
      enabled: false,
      updatedAt: updated,
    })
  );
});
