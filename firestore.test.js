const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_jarvis_1";
const BOB_UID = "bob_jarvis_2";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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

function validMessage(uid, overrides = {}) {
  const past = new Date(Date.now() - 2000);
  return {
    userId: uid,
    role: "user",
    content: "JARVIS, open YouTube",
    languageCode: "en-IN",
    handledByModule: "app_launcher",
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validPrefs(uid, overrides = {}) {
  const past = new Date(Date.now() - 2000);
  return {
    userId: uid,
    preferredName: "Sir",
    languageMode: "AUTO",
    wakeWordEnabled: true,
    backgroundServiceEnabled: false,
    lockScreenEnabled: true,
    autoSpeakResponses: true,
    speechRate: 1.0,
    speechPitch: 0.95,
    enabledModules: ["app_launcher", "device_settings", "bilingual_voice", "system_diagnostics"],
    customInstructions: "Keep answers concise and sharp.",
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

test("Unauthenticated users cannot read or write messages or preferences", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("messages").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("messages").doc("msg1").set(validMessage(ALICE_UID)));
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("preferences").doc("profile").get());
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("preferences").doc("profile").set(validPrefs(ALICE_UID)));
});

test("Owner can create, list, update content, and delete messages; invalid payloads fail", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = alice.collection("users").doc(ALICE_UID).collection("messages").doc("msg_1");

  await assertSucceeds(ref.set(validMessage(ALICE_UID)));
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("messages").get());
  await assertSucceeds(
    ref.update({
      content: "JARVIS, YouTube kholo",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("messages").doc("msg_2").set(
      validMessage(ALICE_UID, { isAdmin: true })
    )
  );
  // Reject @DocumentId `id` field
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("messages").doc("msg_3").set(
      validMessage(ALICE_UID, { id: "msg_3" })
    )
  );
  // Reject future timestamp
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("messages").doc("msg_4").set(
      validMessage(ALICE_UID, { createdAt: new Date(Date.now() + 60000) })
    )
  );
  // Reject immutable createdAt edit
  await assertFails(
    ref.update({ createdAt: new Date(Date.now() - 500), updatedAt: new Date(Date.now() - 500) })
  );

  await assertSucceeds(ref.delete());
});

test("Owner can manage preferences and invalid bounds fail", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const prefRef = alice.collection("users").doc(ALICE_UID).collection("preferences").doc("profile");

  await assertSucceeds(prefRef.set(validPrefs(ALICE_UID)));
  await assertSucceeds(
    prefRef.update({
      languageMode: "HINDI",
      preferredName: "Boss",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    prefRef.update({
      languageMode: "SPANISH",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    prefRef.update({
      speechRate: 4.0,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    prefRef.update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Cross-user access is strictly denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(BOB_UID).collection("messages").doc("b_msg").set(validMessage(BOB_UID));
    await db.collection("users").doc(BOB_UID).collection("preferences").doc("profile").set(validPrefs(BOB_UID));
  });

  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(alice.collection("users").doc(BOB_UID).collection("messages").doc("b_msg").get());
  await assertFails(alice.collection("users").doc(BOB_UID).collection("messages").get());
  await assertFails(alice.collection("users").doc(BOB_UID).collection("messages").doc("b_msg").delete());
  await assertFails(alice.collection("users").doc(BOB_UID).collection("preferences").doc("profile").get());
  await assertFails(alice.collection("users").doc(BOB_UID).collection("preferences").doc("profile").set(validPrefs(ALICE_UID)));
});
