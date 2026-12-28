const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_host_01";
const BOB_UID = "bob_helper_02";
const CAROL_UID = "carol_outsider_03";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const SAMPLE_HASH_A = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
const SAMPLE_HASH_B = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
const SAMPLE_SALT = "11223344556677889900aabbccddeeff";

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

test("Unauthenticated users cannot read or write any collection", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("directory").doc(SAMPLE_HASH_A).get());
  await assertFails(db.collection("conversations").get());
  await assertFails(db.collection("shareSessions").doc("SC123456").get());
});

test("Users collection isolates PII strictly to owner", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@gmail.com",
      displayName: "Alice",
      phoneNumber: "01711111111",
      bluetoothName: "AlicePhone",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Owner partial update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      bluetoothName: "AliceGalaxy",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Cross-user read & write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hacked" }));

  // Ghost field denied
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Future timestamp denied
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      email: "bob@gmail.com",
      displayName: "Bob",
      phoneNumber: "",
      bluetoothName: "",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Directory supports exact-hash get but forbids listing and cross-user overwrite", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("directory").doc(SAMPLE_HASH_A).set({
      ownerUid: ALICE_UID,
      displayName: "Alice",
      lookupType: "phone",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Exact hash lookup allowed for signed-in user
  await assertSucceeds(bobDb.collection("directory").doc(SAMPLE_HASH_A).get());
  // Bulk listing/scraping forbidden
  await assertFails(bobDb.collection("directory").get());
  // Cross-user overwrite forbidden
  await assertFails(
    bobDb.collection("directory").doc(SAMPLE_HASH_A).update({
      displayName: "Spoofed",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Conversations & messages enforce participant isolation and immutable messages", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL_UID).firestore();
  const now = new Date(Date.now() - 2000);
  const participants = [ALICE_UID, BOB_UID].sort();

  await assertSucceeds(
    aliceDb.collection("conversations").doc("c_123456").set({
      participantUids: participants,
      initiatorUid: ALICE_UID,
      creatorDisplayName: "Alice",
      peerDisplayName: "Bob",
      contactPhone: "01722222222",
      contactMethod: "phone",
      lastMessage: "Hello",
      activeSessionId: "",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Filtered Kotlin query succeeds for participant, unfiltered fails
  await assertSucceeds(
    bobDb.collection("conversations").where("participantUids", "array-contains", BOB_UID).get()
  );
  await assertFails(bobDb.collection("conversations").get());
  await assertFails(carolDb.collection("conversations").doc("c_123456").get());

  // Valid message write
  await assertSucceeds(
    bobDb.collection("conversations").doc("c_123456").collection("messages").doc("m_1").set({
      conversationId: "c_123456",
      senderUid: BOB_UID,
      senderName: "Bob",
      participantUids: participants,
      text: "Hi Alice!",
      messageType: "text",
      createdAt: now,
    })
  );

  // Outsider cannot write or list messages
  await assertFails(
    carolDb.collection("conversations").doc("c_123456").collection("messages").doc("m_2").set({
      conversationId: "c_123456",
      senderUid: CAROL_UID,
      senderName: "Carol",
      participantUids: participants,
      text: "Intrusion",
      messageType: "text",
      createdAt: now,
    })
  );
  // Outsider cannot read message directly, list unfiltered, or query Bob's UID
  await assertFails(
    carolDb.collection("conversations").doc("c_123456").collection("messages").doc("m_1").get()
  );
  await assertFails(
    carolDb.collection("conversations").doc("c_123456").collection("messages").get()
  );
  await assertFails(
    carolDb.collection("conversations").doc("c_123456").collection("messages")
      .where("participantUids", "array-contains", BOB_UID).get()
  );

  // Messages are immutable
  await assertFails(
    bobDb.collection("conversations").doc("c_123456").collection("messages").doc("m_1").update({
      text: "Edited",
    })
  );
});

test("ShareSession state machine enforces consent flow, terminal lock, and frame authorization", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL_UID).firestore();
  const now = new Date(Date.now() - 3000);
  const code = "SCAB1234";

  await assertSucceeds(
    aliceDb.collection("shareSessions").doc(code).set({
      sessionCode: code,
      hostUid: ALICE_UID,
      hostName: "Alice",
      hostChannel: "gmail",
      hostDeviceLabel: "alice@gmail.com",
      helperUid: "",
      helperName: "",
      pinSalt: SAMPLE_SALT,
      pinHash: SAMPLE_HASH_A,
      verifyCodeSalt: SAMPLE_SALT,
      verifyCodeHash: SAMPLE_HASH_B,
      status: "waiting_helper",
      callState: "idle",
      pointerX: 0.5,
      pointerY: 0.5,
      pointerAction: "",
      pointerSeq: 0,
      sharingPaused: false,
      frameCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Scoped queries match Kotlin repository
  await assertSucceeds(aliceDb.collection("shareSessions").where("hostUid", "==", ALICE_UID).get());
  await assertFails(carolDb.collection("shareSessions").get());

  // Helper cannot jump straight to active without pin_verified
  await assertFails(
    bobDb.collection("shareSessions").doc(code).update({
      helperUid: BOB_UID,
      helperName: "Bob",
      status: "active",
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Helper joins -> pin_verified
  await assertSucceeds(
    bobDb.collection("shareSessions").doc(code).update({
      helperUid: BOB_UID,
      helperName: "Bob",
      status: "pin_verified",
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Outsider Carol cannot hijack Bob's session
  await assertFails(carolDb.collection("shareSessions").doc(code).get());
  await assertFails(
    carolDb.collection("shareSessions").doc(code).update({
      status: "active",
      updatedAt: new Date(Date.now() - 1500),
    })
  );

  // Bob verifies 6-digit code -> active
  await assertSucceeds(
    bobDb.collection("shareSessions").doc(code).update({
      status: "active",
      updatedAt: new Date(Date.now() - 1500),
    })
  );

  // Bob sends live guidance pointer
  await assertSucceeds(
    bobDb.collection("shareSessions").doc(code).update({
      pointerX: 0.42,
      pointerY: 0.78,
      pointerAction: "Tap here",
      pointerSeq: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Host publishes latest frame; Bob can read, Carol cannot
  await assertSucceeds(
    aliceDb.collection("shareSessions").doc(code).collection("frames").doc("latest").set({
      hostUid: ALICE_UID,
      helperUid: BOB_UID,
      frameBase64: "dGVzdA==",
      width: 360,
      height: 640,
      frameSeq: 1,
      updatedAt: new Date(Date.now() - 900),
    })
  );
  await assertSucceeds(bobDb.collection("shareSessions").doc(code).collection("frames").doc("latest").get());
  await assertFails(carolDb.collection("shareSessions").doc(code).collection("frames").doc("latest").get());
  await assertFails(
    bobDb.collection("shareSessions").doc(code).collection("frames").doc("latest").update({
      frameBase64: "ZmFrZQ==",
      updatedAt: new Date(Date.now() - 800),
    })
  );

  // Host ends session -> terminal state locked!
  await assertSucceeds(
    aliceDb.collection("shareSessions").doc(code).update({
      status: "ended",
      callState: "ended",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    bobDb.collection("shareSessions").doc(code).update({
      pointerAction: "After close",
      pointerSeq: 2,
      updatedAt: new Date(Date.now() - 400),
    })
  );
});
