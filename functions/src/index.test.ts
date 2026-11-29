import assert from "node:assert/strict";
import test from "node:test";
import { validation } from "./index.js";

test("rejects unbounded reward deltas", () => {
  assert.throws(() => validation.validateDelta({ points: 1001 }), /Campo fuera de rango/);
  assert.throws(() => validation.validateDelta({ coins: 501 }), /Campo fuera de rango/);
});

test("rejects malformed and unsupported skin data", () => {
  assert.throws(() => validation.validateDelta({ selectedAvatar: "admin" }), /Skin desconocida/);
  assert.throws(() => validation.validateDelta({ learnedWordIds: "word-id" }), /Lista inválida/);
});

test("rejects invalid snapshot profile and calendar dates", () => {
  assert.throws(() => validation.validateSnapshot({ name: "", selectedAvatar: "jar" }), /Nombre inválido/);
  assert.throws(() => validation.validateSnapshot({ name: "Explorador", selectedAvatar: "jar", dailyDay: "2025-02-30" }), /Fecha inválida/);
});

test("rejects event envelopes whose outer identity differs from the payload", () => {
  const payload = JSON.stringify({ eventId: "event-1", eventType: "progress_delta", createdAt: 123, delta: {} });
  assert.throws(() => validation.validateEventEnvelope({ eventId: "event-1", eventType: "progress_reset", payloadJson: payload }), /Identidad de evento inconsistente/);
  assert.throws(() => validation.validateEventEnvelope({ eventId: "event-1", eventType: "progress_delta", payloadJson: "{" }), /JSON de evento inválido/);
});

test("merges snapshots without lowering scores and unions learning progress", () => {
  const merged = validation.mergeBaseline(
    { points: 120, coins: 50, learnedWordIds: ["w1"], completedLessons: { l1: 1 }, skippedLessons: ["l2"] },
    { points: 80, coins: 70, learnedWordIds: ["w2"], completedLessons: { l1: 3, l2: 2 }, skippedLessons: ["l1"] }
  );
  assert.equal(merged.points, 120);
  assert.equal(merged.coins, 70);
  assert.deepEqual(new Set(merged.learnedWordIds as string[]), new Set(["w1", "w2"]));
  assert.deepEqual(merged.completedLessons, { l1: 3, l2: 2 });
  assert.deepEqual(merged.skippedLessons, []);
});

test("keeps streak and daily count from their newest respective activity days", () => {
  const merged = validation.mergeBaseline(
    { lastActiveDay: "2025-01-02", streak: 2, dailyDay: "2025-01-02", dailyCount: 1, timeZoneId: "America/Tijuana" },
    { lastActiveDay: "2025-01-01", streak: 8, dailyDay: "2025-01-01", dailyCount: 6, timeZoneId: "America/Mexico_City" }
  );
  assert.equal(merged.lastActiveDay, "2025-01-02");
  assert.equal(merged.streak, 2);
  assert.equal(merged.dailyDay, "2025-01-02");
  assert.equal(merged.dailyCount, 6);
  assert.equal(merged.timeZoneId, "America/Tijuana");
});

test("applies sets and counters while removing skipped lessons completed later", () => {
  const next = validation.applyDelta(
    { points: 10, coins: 4, skippedLessons: ["lesson-a"] },
    { points: 20, coins: -2, completedLessons: { "lesson-a": 2 }, learnedWordIds: ["word-a"], skippedLessonsRemoved: ["lesson-a"] }
  );
  assert.equal(next.points, 30);
  assert.equal(next.coins, 2);
  assert.deepEqual(next.skippedLessons, []);
  assert.deepEqual(next.learnedWordIds, ["word-a"]);
  assert.equal((next.completedLessons as Record<string, number>)["lesson-a"], 2);
});

test("rejects a delta that would reduce cloud coins below zero", () => {
  assert.throws(() => validation.applyDelta({ coins: 3 }, validation.validateDelta({ coins: -4 })), /progreso quedaría inválido/);
});
