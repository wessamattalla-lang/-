const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_tech_01";
const BOB_UID = "bob_tech_02";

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

function buildValidProjectPayload(uid) {
  const now = new Date(Date.now() - 1000);
  return {
    userId: uid,
    siteName: "معرض النور التجاري",
    spaceType: "متجر",
    roomWidthMeters: 8.5,
    roomLengthMeters: 12.0,
    ceilingHeightMeters: 3.2,
    cableType: "RG59+Power",
    totalCableMeters: 64.5,
    dvrPositionX: 0.15,
    dvrPositionY: 0.15,
    aiSummary: "تغطية كاملة للمدخل والكاشير والمخزن باستخدام 4 كاميرات.",
    cameras: [
      {
        label: "كاميرا 1 - المدخل",
        xNorm: 0.5,
        yNorm: 0.08,
        angleDeg: 90.0,
        fovDeg: 95.0,
        rangeMeters: 10.0,
        cableMeters: 14.2,
        cameraType: "Dome 5MP",
      },
    ],
    materials: [
      {
        name: "كاميرا مراقبة 5MP خارجي/داخلي",
        quantity: 4,
        unit: "قطعة",
        category: "كاميرات",
      },
    ],
    createdAt: now,
    updatedAt: now,
  };
}

function buildValidChannelListPayload(uid) {
  const now = new Date(Date.now() - 1000);
  return {
    userId: uid,
    listName: "ملف نايل سات عربي مرتب",
    processorType: "SUNPLUS_1506",
    satelliteName: "Nilesat 7.0°W",
    sourceFileName: "nilesat_1506.bin",
    channels: [
      {
        number: 1,
        name: "Al Jazeera",
        frequency: 10971,
        polarity: "V",
        symbolRate: 27500,
        category: "أخبار",
        favorite: true,
        scrambled: false,
      },
    ],
    createdAt: now,
    updatedAt: now,
  };
}

test("Unauthenticated user cannot read or write cctvProjects or channelLists", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("cctvProjects").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("cctvProjects")
      .doc("proj_1")
      .set(buildValidProjectPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("channelLists").get()
  );
});

test("Owner can create, list, partial update, and delete valid cctvProjects", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ref = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("cctvProjects")
    .doc("proj_01");

  await assertSucceeds(ref.set(buildValidProjectPayload(ALICE_UID)));

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("cctvProjects")
      .get()
  );

  await assertSucceeds(
    ref.update({
      siteName: "معرض النور - فرع 2",
      totalCableMeters: 72.0,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field & immutable createdAt overwrite
  await assertFails(
    ref.update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertFails(
    ref.update({
      createdAt: new Date(Date.now() - 200),
      updatedAt: new Date(Date.now() - 200),
    })
  );
  await assertSucceeds(ref.delete());
});

test("Rejects cctvProject with extra id field or invalid dimensions", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const badIdPayload = buildValidProjectPayload(ALICE_UID);
  badIdPayload.id = "proj_02";
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("cctvProjects")
      .doc("proj_02")
      .set(badIdPayload)
  );

  const badWidthPayload = buildValidProjectPayload(ALICE_UID);
  badWidthPayload.roomWidthMeters = -5;
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("cctvProjects")
      .doc("proj_03")
      .set(badWidthPayload)
  );
});

test("Owner can create, update, and list channelLists; cross-user access is denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  const aliceListRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("channelLists")
    .doc("list_01");

  await assertSucceeds(aliceListRef.set(buildValidChannelListPayload(ALICE_UID)));
  await assertSucceeds(
    aliceListRef.update({
      processorType: "GX6605S",
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Bob cannot read, list, update, or delete Alice's channelLists or cctvProjects
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("channelLists").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("channelLists")
      .doc("list_01")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("channelLists")
      .doc("list_01")
      .delete()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("cctvProjects")
      .doc("proj_01")
      .set(buildValidProjectPayload(BOB_UID))
  );
});
