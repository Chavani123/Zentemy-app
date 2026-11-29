import assert from "node:assert/strict";
import test from "node:test";
import {
  applyDelta,
  mergeBaseline,
  ProgressValidationError,
  validateDelta,
  validateEventEnvelope,
  validateSnapshot
} from "../src/progressCore.ts";

test("rejects rewards outside the server's per-event limits", () => {
  assert.throws(() => validateDelta({ points: 1001 }), ProgressValidationError);
  assert.throws(() => validateDelta({ coins: 501 }), ProgressValidationError);
});

test("rejects invalid profile fields, calendar dates and list shapes", () => {
  assert.throws(() => validateSnapshot({ name: "", selectedAvatar: "jar" }), /Nombre inválido/);
  assert.throws(() => validateSnapshot({ name: "Explorador", selectedAvatar: "jar", dailyDay: "2025-02-30" }), /Fecha inválida/);
  assert.throws(() => validateDelta({ selectedAvatar: "admin" }), /Skin desconocida/);
  assert.throws(() => validateDelta({ learnedWordIds: "word-id" }), /Lista inválida/);
  assert.throws(() => validateDelta({ lessonAttemptCounts: { "lesson-a": -1 } }), /Campo fuera de rango/);
  assert.throws(() => validateSnapshot({ name: "Explorador", selectedAvatar: "jar", timeZoneId: "Mars/Olympus" }), /Zona horaria inválida/);
  assert.deepEqual(validateSnapshot({ name: "Explorador", selectedAvatar: "jar", lessonAttemptCounts: { "lesson-a": 3 } }).lessonAttemptCounts, { "lesson-a": 3 });
});

test("checks outer and serialized event identity before processing", () => {
  const payloadJson = JSON.stringify({ eventId: "event-1", eventType: "progress_delta", createdAt: 123, delta: {} });
  assert.throws(() => validateEventEnvelope({ eventId: "event-1", eventType: "progress_reset", payloadJson }), /Identidad de evento inconsistente/);
  assert.throws(() => validateEventEnvelope({ eventId: "event-1", eventType: "progress_delta", payloadJson: "{" }), /JSON de evento inválido/);
});

test("merges progress without lowering scores and resolves completed lessons", () => {
  const merged = mergeBaseline(
    { points: 120, coins: 50, learnedWordIds: ["w1"], completedLessons: { l1: 1 }, lessonAttemptCounts: { l1: 2 }, skippedLessons: ["l2"] },
    { points: 80, coins: 70, learnedWordIds: ["w2"], completedLessons: { l1: 3, l2: 2 }, lessonAttemptCounts: { l1: 4, l2: 1 }, skippedLessons: ["l1"] }
  );
  assert.equal(merged.points, 120);
  assert.equal(merged.coins, 70);
  assert.deepEqual(new Set(merged.learnedWordIds), new Set(["w1", "w2"]));
  assert.deepEqual(merged.completedLessons, { l1: 3, l2: 2 });
  assert.deepEqual(merged.lessonAttemptCounts, { l1: 4, l2: 1 });
  assert.deepEqual(merged.skippedLessons, []);
});

test("keeps streak and daily count from their respective latest days", () => {
  const merged = mergeBaseline(
    { lastActiveDay: "2025-01-02", streak: 2, dailyDay: "2025-01-02", dailyCount: 1, timeZoneId: "America/Tijuana" },
    { lastActiveDay: "2025-01-01", streak: 8, dailyDay: "2025-01-01", dailyCount: 6, timeZoneId: "America/Mexico_City" }
  );
  assert.equal(merged.lastActiveDay, "2025-01-02");
  assert.equal(merged.streak, 2);
  assert.equal(merged.dailyDay, "2025-01-02");
  assert.equal(merged.dailyCount, 6);
  assert.equal(merged.timeZoneId, "America/Tijuana");
});

test("increments the lifetime daily count once for a new unique day", () => {
  const dailyEvent = validateDelta({ dailyDay: "2025-01-03", dailyCount: 1 });
  const first = applyDelta({ dailyDay: "2025-01-02", dailyCount: 4 }, dailyEvent, true);
  const duplicate = applyDelta(first, dailyEvent, false);
  assert.equal(first.dailyCount, 5);
  assert.equal(first.dailyDay, "2025-01-03");
  assert.equal(duplicate.dailyCount, 5);
});

test("ignores late activity for the current streak but keeps the longest streak", () => {
  const late = validateDelta({ lastActiveDay: "2025-01-01", streak: 4, bestStreak: 7 });
  const current = applyDelta({ lastActiveDay: "2025-01-02", streak: 5, bestStreak: 5 }, late);
  assert.equal(current.lastActiveDay, "2025-01-02");
  assert.equal(current.streak, 5);
  assert.equal(current.bestStreak, 7);

  const newer = validateDelta({ lastActiveDay: "2025-01-03", streak: 1, bestStreak: 7 });
  const advanced = applyDelta(current, newer);
  assert.equal(advanced.lastActiveDay, "2025-01-03");
  assert.equal(advanced.streak, 1);
});

test("applies counter deltas and keeps completed progress coherent", () => {
  const delta = validateDelta({ points: 20, coins: -2, completedLessons: { "lesson-a": 2 }, lessonAttemptCounts: { "lesson-a": 3 }, learnedWordIds: ["word-a"] });
  const next = applyDelta({ points: 10, coins: 4, skippedLessons: ["lesson-a"] }, delta);
  assert.equal(next.points, 30);
  assert.equal(next.coins, 2);
  assert.equal(next.dailyCount, 0);
  assert.deepEqual(next.skippedLessons, []);
  assert.deepEqual(next.learnedWordIds, ["word-a"]);
  assert.equal(next.completedLessons["lesson-a"], 2);
  assert.equal(next.lessonAttemptCounts["lesson-a"], 3);
  assert.deepEqual(next.attemptedLessons, ["lesson-a"]);
  assert.throws(() => applyDelta({ coins: 3 }, validateDelta({ coins: -4 })), /progreso quedaría inválido/);
});
