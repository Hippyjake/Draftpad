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

function sampleNotePayload(overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    title: "Site Inspection",
    collection: "Work",
    content: "# Turbine 14\n- [x] Check bolts",
    contentHash: "a1b2c3d4e5f6",
    pinned: true,
    deleted: false,
    clientCreatedAt: Date.now() - 10000,
    clientUpdatedAt: Date.now() - 2000,
    deviceId: "device_abc",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test("Unauthenticated users cannot read or write Draftpad cloud collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("notes").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("notes").doc("note_1").set(sampleNotePayload()));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("templates").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("attachments").get());
});

test("Owner can create, list, update, and delete notes; cross-user access denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ref = aliceDb.collection("users").doc(ALICE_UID).collection("notes").doc("note_sync_1");

  await assertSucceeds(ref.set(sampleNotePayload()));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("notes").get());

  await assertSucceeds(
    ref.update({
      title: "Site Inspection Rev 2",
      contentHash: "ffeeddcc",
      clientUpdatedAt: Date.now() - 1000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable createdAt cannot be modified
  await assertFails(
    ref.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Ghost field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("notes").doc("note_sync_2").set(
      sampleNotePayload({ extraField: "nope" })
    )
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("notes").doc("note_sync_3").set(
      sampleNotePayload({ updatedAt: new Date(Date.now() + 60000) })
    )
  );

  // Bob cannot read or mutate Alice's note
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("notes").doc("note_sync_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("notes").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("notes").doc("note_sync_1").delete());

  await assertSucceeds(ref.delete());
});

test("Owner can store compressed photo attachment metadata and chunks within size bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);
  const metaRef = aliceDb.collection("users").doc(ALICE_UID).collection("attachments").doc("a1b2c3d4e5f60708");

  await assertSucceeds(
    metaRef.set({
      fileName: "photo_1.jpg",
      mimeType: "image/jpeg",
      byteSize: 1024,
      chunkCount: 1,
      contentHash: "deadbeef",
      deleted: false,
      clientUpdatedAt: Date.now() - 2000,
      deviceId: "device_abc",
      createdAt: now,
      updatedAt: now,
    })
  );

  const chunkRef = metaRef.collection("chunks").doc("0");
  await assertSucceeds(
    chunkRef.set({
      index: 0,
      dataBase64: "AAAA",
      contentHash: "deadbeef",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Oversized chunk rejected (> 520000 chars)
  await assertFails(
    metaRef.collection("chunks").doc("1").set({
      index: 1,
      dataBase64: "A".repeat(520001),
      contentHash: "deadbeef",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Cross-user chunk read denied
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("attachments").doc("a1b2c3d4e5f60708").collection("chunks").doc("0").get()
  );
});

test("Owner can create and update custom templates; invalid IDs rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("templates").doc("tpl_wind_1").set({
      name: "Wind Turbine Site",
      description: "Field checklist",
      defaultTitle: "Turbine Visit",
      collection: "Work",
      content: "# Site Check\n- [ ] Anemometer",
      contentHash: "hash123",
      deleted: false,
      clientCreatedAt: Date.now() - 5000,
      clientUpdatedAt: Date.now() - 2000,
      deviceId: "device_abc",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Invalid ID with dots rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("templates").doc("bad.id").set({
      name: "Bad",
      description: "",
      defaultTitle: "Bad",
      collection: "Inbox",
      content: "",
      contentHash: "hash123",
      deleted: false,
      clientCreatedAt: Date.now() - 5000,
      clientUpdatedAt: Date.now() - 2000,
      deviceId: "device_abc",
      createdAt: now,
      updatedAt: now,
    })
  );
});
