import { getApps, initializeApp } from "firebase-admin/app";
import { FieldValue, getFirestore, Timestamp } from "firebase-admin/firestore";
import { HttpsError, onCall } from "firebase-functions/v2/https";
import { createHash } from "node:crypto";
import {
  applyDelta as applyProgressDelta,
  mergeBaseline,
  object,
  ProgressValidationError,
  validateDelta as validateProgressDelta,
  validateEventEnvelope as validateProgressEventEnvelope,
  validateSnapshot as validateProgressSnapshot,
  type JsonMap
} from "./progressCore.js";

function firestoreDb() {
  const app = getApps()[0] ?? initializeApp();
  return getFirestore(app);
}

const MAX_BATCH = 10;
const enforceAppCheck = process.env.FUNCTIONS_EMULATOR !== "true";
const DELETE_GUARD_MS = 2 * 60 * 60 * 1000;

function mapValidationError<T>(operation: () => T): T {
  try { return operation(); }
  catch (error) {
    if (error instanceof ProgressValidationError) throw new HttpsError(error.code, error.message);
    throw error;
  }
}

const validateSnapshot = (raw: unknown) => mapValidationError(() => validateProgressSnapshot(raw));
const validateDelta = (raw: unknown) => mapValidationError(() => validateProgressDelta(raw));
const validateEventEnvelope = (raw: unknown) => mapValidationError(() => validateProgressEventEnvelope(raw));
const applyDelta = (old: JsonMap, delta: JsonMap, firstDailyCompletion = true) => mapValidationError(() => applyProgressDelta(old, delta, firstDailyCompletion));

function deletionGuardRef(db: ReturnType<typeof getFirestore>, uid: string) {
  const digest = createHash("sha256").update(uid).digest("hex");
  return db.collection("accountDeletionGuards").doc(digest);
}

export const syncProgressBatch = onCall({ enforceAppCheck, maxInstances: 10 }, async request => {
  if (!request.auth) throw new HttpsError("unauthenticated", "Inicia sesión para sincronizar.");
  if (request.auth.token.email_verified !== true) throw new HttpsError("permission-denied", "Verifica el correo de la persona adulta responsable.");
  if (enforceAppCheck && !request.app) throw new HttpsError("failed-precondition", "Se requiere una instancia verificada de Zentemi.");
  const db = firestoreDb();
  const body = request.data as JsonMap;
  if (!object(body) || !Array.isArray(body.events) || body.events.length === 0 || body.events.length > MAX_BATCH) {
    throw new HttpsError("invalid-argument", "Lote inválido.");
  }
  const uid = request.auth.uid;
  const userRef = db.collection("users").doc(uid);
  const guardRef = deletionGuardRef(db, uid);
  const accepted: string[] = [];
  const duplicates: string[] = [];
  for (const rawEvent of body.events) {
    const { eventId, eventType, event } = validateEventEnvelope(rawEvent);
    const snapshot = eventType === "progress_snapshot" || eventType === "progress_reset" ? validateSnapshot(event.snapshot) : null;
    const delta = eventType === "progress_delta" ? validateDelta(event.delta) : null;
    if (!snapshot && !delta) throw new HttpsError("invalid-argument", "Tipo de evento no permitido.");
    const dailyDay = eventType === "progress_delta" && delta?.dailyCount === 1
      ? delta.dailyDay as string | null
      : eventType === "progress_snapshot" && (snapshot?.dailyCount as number) > 0
        ? snapshot?.dailyDay as string | null
        : null;
    const receiptRef = userRef.collection("progressEvents").doc(eventId);
    const stateRef = userRef.collection("progress").doc("current");
    const dailyRef = dailyDay ? userRef.collection("dailyCompletions").doc(dailyDay) : null;
    const duplicate = await db.runTransaction(async tx => {
      const guard = await tx.get(guardRef);
      if (guard.exists) {
        const expiresAt = guard.get("expiresAt") as Timestamp | undefined;
        if (expiresAt && expiresAt.toMillis() > Date.now()) throw new HttpsError("failed-precondition", "La cuenta está en proceso de eliminación.");
      }
      const receipt = await tx.get(receiptRef);
      if (receipt.exists) return true;
      const state = await tx.get(stateRef);
      const current = state.exists ? state.data() as JsonMap : {};
      const dailyCompletion = dailyRef ? await tx.get(dailyRef) : null;
      const generation = Number.isSafeInteger(current.progressGeneration) && Number(current.progressGeneration) >= 0
        ? Number(current.progressGeneration) : 0;
      const dailyAlreadyCounted = dailyCompletion?.exists && dailyCompletion.get("generation") === generation;
      let next: JsonMap;
      if (eventType === "progress_snapshot" && snapshot) next = { ...mergeBaseline(current, snapshot), progressGeneration: generation };
      else if (eventType === "progress_delta" && delta) next = { ...applyDelta(current, delta, !dailyAlreadyCounted), progressGeneration: generation };
      else if (eventType === "progress_reset" && snapshot) next = { ...snapshot, progressGeneration: generation + 1 };
      else throw new HttpsError("invalid-argument", "Tipo de evento no permitido.");
      if (guard.exists) tx.delete(guardRef);
      tx.set(stateRef, next);
      if (dailyRef && !dailyAlreadyCounted) tx.set(dailyRef, { generation, recordedAt: FieldValue.serverTimestamp() });
      tx.create(receiptRef, { eventType, createdAt: event.createdAt, processedAt: FieldValue.serverTimestamp() });
      tx.set(userRef, { updatedAt: FieldValue.serverTimestamp() }, { merge: true });
      return false;
    });
    (duplicate ? duplicates : accepted).push(eventId);
  }
  return { accepted, duplicates };
});

export const getProgress = onCall({ enforceAppCheck, maxInstances: 10 }, async request => {
  if (!request.auth) throw new HttpsError("unauthenticated", "Inicia sesión para recuperar el progreso.");
  if (request.auth.token.email_verified !== true) throw new HttpsError("permission-denied", "Verifica el correo de la persona adulta responsable.");
  if (enforceAppCheck && !request.app) throw new HttpsError("failed-precondition", "Se requiere una instancia verificada de Zentemi.");
  const db = firestoreDb();
  const guardRef = deletionGuardRef(db, request.auth.uid);
  const progressRef = db.collection("users").doc(request.auth.uid).collection("progress").doc("current");
  const progress = await db.runTransaction(async tx => {
    const guard = await tx.get(guardRef);
    if (guard.exists) {
      const expiresAt = guard.get("expiresAt") as Timestamp | undefined;
      if (expiresAt && expiresAt.toMillis() > Date.now()) throw new HttpsError("failed-precondition", "La cuenta está en proceso de eliminación.");
    }
    const doc = await tx.get(progressRef);
    if (guard.exists) tx.delete(guardRef);
    return doc.exists ? doc.data() : {};
  });
  return { progressJson: JSON.stringify(progress) };
});

export const deleteCloudAccountData = onCall({ enforceAppCheck, maxInstances: 2 }, async request => {
  if (!request.auth) throw new HttpsError("unauthenticated", "Inicia sesión para eliminar tus datos.");
  const authTime = request.auth.token.auth_time;
  const nowSeconds = Math.floor(Date.now() / 1000);
  if (request.auth.token.email_verified !== true || typeof authTime !== "number" || authTime > nowSeconds + 60 || nowSeconds - authTime > 300) {
    throw new HttpsError("failed-precondition", "Verifica el correo e inicia sesión nuevamente antes de eliminar la cuenta.");
  }
  if (enforceAppCheck && !request.app) throw new HttpsError("failed-precondition", "Se requiere una instancia verificada de Zentemi.");
  const db = firestoreDb();
  const uid = request.auth.uid;
  const guardRef = deletionGuardRef(db, uid);
  await guardRef.set({ expiresAt: Timestamp.fromMillis(Date.now() + DELETE_GUARD_MS) });
  await db.recursiveDelete(db.collection("users").doc(uid));
  return { deleted: true };
});

export const validation = { validateSnapshot, validateDelta, validateEventEnvelope, applyDelta, mergeBaseline };
