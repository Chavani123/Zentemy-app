import { readFile } from "node:fs/promises";
import { fileURLToPath } from "node:url";
import test, { after, before } from "node:test";
import { assertFails, assertSucceeds, initializeTestEnvironment } from "@firebase/rules-unit-testing";
import { deleteDoc, doc, getDoc, serverTimestamp, setDoc } from "firebase/firestore";

const rulesPath = fileURLToPath(new URL("../firestore.rules", import.meta.url));
let environment;

before(async () => {
  environment = await initializeTestEnvironment({
    projectId: "zentemi-rules-test",
    firestore: { rules: await readFile(rulesPath, "utf8") }
  });
});

after(async () => {
  await environment?.cleanup();
});

const ownProgress = () => ({ json: JSON.stringify({ points: 12 }), schema: 1, updatedAt: serverTimestamp() });

test("verified user can read/write only the established progress document", async () => {
  const owner = environment.authenticatedContext("user-a", { email_verified: true }).firestore();
  const progress = doc(owner, "users/user-a/data/progress");
  await assertSucceeds(setDoc(progress, ownProgress()));
  await assertSucceeds(getDoc(progress));
  await assertFails(setDoc(doc(owner, "users/user-a/data/profile"), { name: "private" }));
  await assertFails(setDoc(doc(owner, "users/user-a/progress/current"), { points: 12 }));
});

test("user A cannot read or change user B progress and unverified users are denied", async () => {
  const dbA = environment.authenticatedContext("user-a", { email_verified: true }).firestore();
  const dbUnverified = environment.authenticatedContext("user-a", { email_verified: false }).firestore();
  await assertFails(getDoc(doc(dbA, "users/user-b/data/progress")));
  await assertFails(setDoc(doc(dbA, "users/user-b/data/progress"), ownProgress()));
  await assertFails(setDoc(doc(dbUnverified, "users/user-a/data/progress"), ownProgress()));
});

test("progress schema is restricted and event receipts are immutable and idempotent", async () => {
  const owner = environment.authenticatedContext("user-a", { email_verified: true }).firestore();
  await assertFails(setDoc(doc(owner, "users/user-a/data/progress"), { ...ownProgress(), privateKey: "x" }));
  const receipt = doc(owner, "users/user-a/syncEvents/event-1");
  await assertSucceeds(setDoc(receipt, {
    eventId: "event-1", eventType: "progress_delta", createdAt: Date.now(), processedAt: serverTimestamp()
  }));
  await assertFails(setDoc(receipt, {
    eventId: "event-1", eventType: "progress_delta", createdAt: Date.now(), processedAt: serverTimestamp()
  }));
  await assertSucceeds(deleteDoc(receipt));
});

test("unauthenticated clients cannot access progress", async () => {
  const anonymous = environment.unauthenticatedContext().firestore();
  await assertFails(getDoc(doc(anonymous, "users/user-a/data/progress")));
  await assertFails(setDoc(doc(anonymous, "users/user-a/data/progress"), ownProgress()));
});
