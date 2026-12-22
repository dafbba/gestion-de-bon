const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE = "alice_uid_001";
const BOB = "bob_uid_002";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validBon(uid, overrides = {}) {
  const ts = new Date(Date.now() - 5000);
  return {
    userId: uid,
    dateLivraison: "15/06/2026",
    numeroBonComplet: "BL-2026-001",
    numRotationCamion: 1,
    chauffeur: "Karim",
    immatriculation: "12345-116-16",
    heureSortie: "08:30",
    quantiteDemandee: 8.0,
    quantiteLivreeCumul: 8.0,
    dosage: "350",
    client: "SPA Travaux",
    projet: "Bloc A",
    fournisseur: "COSIDER BETON",
    sourceFilename: "bon1.jpg",
    notes: "",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function validPaiement(uid, overrides = {}) {
  const ts = new Date(Date.now() - 5000);
  return {
    userId: uid,
    datePaiement: "16/06/2026",
    moisConcerne: "2026-06",
    fournisseur: "COSIDER BETON",
    montant: 150000,
    mode: "Virement",
    reference: "VIR-001",
    note: "Acompte",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function validTarif(uid, overrides = {}) {
  const ts = new Date(Date.now() - 5000);
  return {
    userId: uid,
    fournisseur: "Défaut",
    prix150: 0,
    prix200: 0,
    prix250: 9500,
    prix300: 10500,
    prix350: 11500,
    prix400: 12500,
    prixAutre: 11500,
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
  };
}

function validSettings(uid, overrides = {}) {
  const ts = new Date(Date.now() - 5000);
  return {
    userId: uid,
    pompeActive: true,
    forfaitPompe: 20000,
    seuilPompe: 40,
    prixSupPompe: 500,
    tvaPct: 19,
    toleranceEcartPct: 5,
    themeMode: "DARK",
    createdAt: ts,
    updatedAt: ts,
    ...overrides,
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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users are denied all access", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection(`users/${ALICE}/bons`).get());
  await assertFails(db.doc(`users/${ALICE}/bons/bon_1`).set(validBon(ALICE)));
  await assertFails(db.collection(`users/${ALICE}/paiements`).get());
  await assertFails(db.doc(`users/${ALICE}/settings/billing`).get());
});

test("Cross-user access is strictly denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc(`users/${BOB}/bons/bon_1`).set(validBon(BOB));
    await ctx.firestore().doc(`users/${BOB}/paiements/pay_1`).set(validPaiement(BOB));
  });
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  await assertFails(aliceDb.collection(`users/${BOB}/bons`).get());
  await assertFails(aliceDb.doc(`users/${BOB}/bons/bon_1`).get());
  await assertFails(aliceDb.doc(`users/${BOB}/bons/bon_1`).update({ notes: "hijack", updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(aliceDb.doc(`users/${BOB}/bons/bon_1`).delete());
  await assertFails(aliceDb.collection(`users/${BOB}/paiements`).get());
});

test("Owner can list empty collections and perform full bon lifecycle", async () => {
  const db = testEnv.authenticatedContext(ALICE).firestore();
  // Empty subcollection list succeeds
  await assertSucceeds(db.collection(`users/${ALICE}/bons`).get());

  // Create without @DocumentId id field succeeds
  await assertSucceeds(db.doc(`users/${ALICE}/bons/bon_1`).set(validBon(ALICE)));

  // Reject extra `id` field or ghost field
  await assertFails(db.doc(`users/${ALICE}/bons/bon_bad`).set({ ...validBon(ALICE), id: "bon_bad" }));
  await assertFails(db.doc(`users/${ALICE}/bons/bon_ghost`).set({ ...validBon(ALICE), isAdmin: true }));

  // Reject future timestamp
  await assertFails(db.doc(`users/${ALICE}/bons/bon_future`).set(validBon(ALICE, { createdAt: new Date(Date.now() + 60000) })));

  // Partial update preserving createdAt succeeds
  await assertSucceeds(db.doc(`users/${ALICE}/bons/bon_1`).update({
    notes: "Livré conforme",
    updatedAt: new Date(Date.now() - 1000),
  }));

  // Reject changing createdAt
  await assertFails(db.doc(`users/${ALICE}/bons/bon_1`).update({
    createdAt: new Date(Date.now() - 1000),
    updatedAt: new Date(Date.now() - 1000),
  }));

  // Delete succeeds
  await assertSucceeds(db.doc(`users/${ALICE}/bons/bon_1`).delete());
});

test("Paiements enforce mode enum and valid amounts", async () => {
  const db = testEnv.authenticatedContext(ALICE).firestore();
  await assertSucceeds(db.doc(`users/${ALICE}/paiements/pay_1`).set(validPaiement(ALICE)));
  await assertFails(db.doc(`users/${ALICE}/paiements/pay_bad_mode`).set(validPaiement(ALICE, { mode: "Crypto" })));
  await assertFails(db.doc(`users/${ALICE}/paiements/pay_neg`).set(validPaiement(ALICE, { montant: -500 })));
  await assertSucceeds(db.doc(`users/${ALICE}/paiements/pay_1`).update({
    montant: 200000,
    updatedAt: new Date(Date.now() - 1000),
  }));
});

test("Tarifs protect default row from deletion and enforce price bounds", async () => {
  const db = testEnv.authenticatedContext(ALICE).firestore();
  await assertSucceeds(db.doc(`users/${ALICE}/tarifs/default`).set(validTarif(ALICE)));
  await assertFails(db.doc(`users/${ALICE}/tarifs/default`).delete());
  await assertSucceeds(db.doc(`users/${ALICE}/tarifs/tarif_cosider`).set(validTarif(ALICE, { fournisseur: "COSIDER" })));
  await assertSucceeds(db.doc(`users/${ALICE}/tarifs/tarif_cosider`).delete());
  await assertFails(db.doc(`users/${ALICE}/tarifs/tarif_neg`).set(validTarif(ALICE, { fournisseur: "BAD", prix350: -10 })));
});

test("Settings allow only billing doc and validate themeMode", async () => {
  const db = testEnv.authenticatedContext(ALICE).firestore();
  await assertSucceeds(db.doc(`users/${ALICE}/settings/billing`).set(validSettings(ALICE)));
  await assertFails(db.doc(`users/${ALICE}/settings/other`).set(validSettings(ALICE)));
  await assertFails(db.doc(`users/${ALICE}/settings/billing`).update({ themeMode: "NEON", updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(db.doc(`users/${ALICE}/settings/billing`).delete());
  await assertSucceeds(db.doc(`users/${ALICE}/settings/billing`).update({
    themeMode: "LIGHT",
    updatedAt: new Date(Date.now() - 1000),
  }));
});
