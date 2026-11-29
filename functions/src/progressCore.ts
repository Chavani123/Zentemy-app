/** Reglas puras del progreso; no dependen de Firebase y se pueden probar localmente. */
export type JsonMap = Record<string, unknown>;
export type ProgressErrorCode = "invalid-argument" | "failed-precondition";

export class ProgressValidationError extends Error {
  readonly code: ProgressErrorCode;

  constructor(code: ProgressErrorCode, message: string) {
    super(message);
    this.code = code;
    this.name = "ProgressValidationError";
  }
}

const MAX_POINTS_PER_EVENT = 1000;
const MAX_COINS_PER_EVENT = 500;
const ID_PATTERN = /^[A-Za-z0-9_-]{1,128}$/;
const MAX_EVENT_JSON_LENGTH = 200_000;
const SET_FIELDS = [
  "attemptedLessons", "skippedLessonsAdded", "skippedLessonsRemoved", "skippedSectionsAdded",
  "skippedSectionsRemoved", "learnedWordIds", "storiesDone", "badges", "ownedSkins", "completedGameSections"
] as const;
const INT_FIELDS = [
  "points", "coins", "gamesPlayed", "memoramaWins",
  "perfectChallenges", "spokenWords"
] as const;
const SNAPSHOT_SETS = [
  "skippedLessons", "skippedSections", "learnedWordIds", "badges", "storiesDone", "ownedSkins",
  "attemptedLessons", "completedGameSections"
] as const;

function invalid(message: string): never {
  throw new ProgressValidationError("invalid-argument", message);
}

function failed(message: string): never {
  throw new ProgressValidationError("failed-precondition", message);
}

export function object(value: unknown): value is JsonMap {
  return value !== null && typeof value === "object" && !Array.isArray(value);
}

function boundedInt(value: unknown, min: number, max: number, field: string): number {
  if (!Number.isSafeInteger(value) || (value as number) < min || (value as number) > max) {
    invalid(`Campo fuera de rango: ${field}`);
  }
  return value as number;
}

function validDay(value: unknown): value is string {
  if (typeof value !== "string" || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const date = new Date(`${value}T00:00:00.000Z`);
  return !Number.isNaN(date.getTime()) && date.toISOString().slice(0, 10) === value;
}

function validTimeZone(value: unknown): value is string {
  if (typeof value !== "string" || value.length === 0 || value.length > 100) return false;
  const fixedOffset = /^GMT([+-])(\d{2}):(\d{2})$/.exec(value);
  if (fixedOffset) {
    const hours = Number(fixedOffset[2]);
    const minutes = Number(fixedOffset[3]);
    return hours < 14 && minutes < 60 || hours === 14 && minutes === 0;
  }
  try {
    new Intl.DateTimeFormat("en-US", { timeZone: value }).format(0);
    return true;
  } catch { return false; }
}

function stringArray(value: unknown, field: string): string[] {
  if (!Array.isArray(value) || value.length > 500 || value.some(v => typeof v !== "string" || v.trim().length === 0 || v.length > 160)) {
    invalid(`Lista inválida: ${field}`);
  }
  return [...new Set(value as string[])];
}

export function validateSnapshot(raw: unknown): JsonMap {
  if (!object(raw)) invalid("Respaldo inválido.");
  if (typeof raw.name !== "string" || raw.name.trim().length === 0 || raw.name.length > 60) invalid("Nombre inválido.");
  if (typeof raw.selectedAvatar !== "string" || !["jar", "rabbit", "corn", "colibri"].includes(raw.selectedAvatar)) invalid("Skin desconocida.");
  const out: JsonMap = { name: raw.name.trim(), selectedAvatar: raw.selectedAvatar };
  const timeZoneId = raw.timeZoneId ?? "UTC";
  if (!validTimeZone(timeZoneId)) invalid("Zona horaria inválida.");
  out.timeZoneId = timeZoneId;
  for (const field of ["points", "coins", "streak", "bestStreak", "dailyCount", "gamesPlayed", "memoramaWins", "perfectChallenges", "spokenWords"] as const) {
    out[field] = boundedInt(raw[field] ?? 0, 0, 2_000_000_000, field);
  }
  for (const field of ["lastActiveDay", "dailyDay"] as const) {
    const value = raw[field];
    if (value !== null && value !== undefined && !validDay(value)) invalid(`Fecha inválida: ${field}`);
    out[field] = value ?? null;
  }
  for (const field of SNAPSHOT_SETS) out[field] = stringArray(raw[field] ?? [], field);
  if (raw.completedLessons !== undefined && raw.completedLessons !== null && !object(raw.completedLessons)) invalid("Lecciones inválidas.");
  const lessons = object(raw.completedLessons) ? raw.completedLessons : {};
  if (Object.keys(lessons).length > 1000) invalid("Demasiadas lecciones.");
  out.completedLessons = Object.fromEntries(Object.entries(lessons).map(([id, stars]) => [
    id, boundedInt(stars, 1, 3, "completedLessons")
  ]));
  out.lessonAttemptCounts = validateCountMap(raw.lessonAttemptCounts ?? {}, 1000, "lessonAttemptCounts");
  out.attemptedLessons = union(out.attemptedLessons, Object.keys(out.lessonAttemptCounts as JsonMap));
  return out;
}

function validateCountMap(value: unknown, limit: number, field: string): JsonMap {
  if (!object(value)) invalid(`Conteos inválidos: ${field}`);
  if (Object.keys(value).length > limit) invalid(`Demasiados conteos: ${field}`);
  return Object.fromEntries(Object.entries(value).map(([id, count]) => {
    if (id.trim().length === 0 || id.length > 160) invalid(`Identificador inválido: ${field}`);
    return [id, boundedInt(count, 1, 2_000_000_000, field)];
  }));
}

export function validateDelta(raw: unknown): JsonMap {
  if (!object(raw)) invalid("Evento sin cambios válidos.");
  const out: JsonMap = {};
  out.points = boundedInt(raw.points ?? 0, -MAX_POINTS_PER_EVENT, MAX_POINTS_PER_EVENT, "points");
  out.coins = boundedInt(raw.coins ?? 0, -MAX_COINS_PER_EVENT, MAX_COINS_PER_EVENT, "coins");
  out.streak = boundedInt(raw.streak ?? 0, 0, 2_000_000_000, "streak");
  out.bestStreak = boundedInt(raw.bestStreak ?? 0, 0, 2_000_000_000, "bestStreak");
  out.dailyCount = boundedInt(raw.dailyCount ?? 0, 0, 1, "dailyCount");
  for (const field of INT_FIELDS.filter(f => f !== "points" && f !== "coins")) out[field] = boundedInt(raw[field] ?? 0, -1000, 1000, field);
  for (const field of SET_FIELDS) out[field] = stringArray(raw[field] ?? [], field);
  if (raw.completedLessons !== undefined && raw.completedLessons !== null && !object(raw.completedLessons)) invalid("Lecciones inválidas.");
  const stars = object(raw.completedLessons) ? raw.completedLessons : {};
  if (Object.keys(stars).length > 100) invalid("Demasiadas lecciones en evento.");
  out.completedLessons = Object.fromEntries(Object.entries(stars).map(([id, value]) => [id, boundedInt(value, 1, 3, "completedLessons")]));
  out.lessonAttemptCounts = validateCountMap(raw.lessonAttemptCounts ?? {}, 100, "lessonAttemptCounts");
  out.attemptedLessons = union(out.attemptedLessons, Object.keys(out.lessonAttemptCounts as JsonMap));
  out.skippedLessonsRemoved = [...new Set([...(out.skippedLessonsRemoved as string[]), ...Object.keys(out.completedLessons as object)])];
  for (const field of ["name", "selectedAvatar", "lastActiveDay", "dailyDay"] as const) {
    const value = raw[field];
    if (value === null || value === undefined) continue;
    if (typeof value !== "string" || value.length > (field === "name" ? 60 : 160) || (field === "name" && value.trim().length === 0)) invalid(`Campo inválido: ${field}`);
    if (field === "selectedAvatar" && !["jar", "rabbit", "corn", "colibri"].includes(value)) invalid("Skin desconocida.");
    if ((field === "lastActiveDay" || field === "dailyDay") && value && !validDay(value)) invalid(`Fecha inválida: ${field}`);
    out[field] = value;
  }
  if (raw.timeZoneId !== undefined && raw.timeZoneId !== null) {
    if (!validTimeZone(raw.timeZoneId)) invalid("Zona horaria inválida.");
    out.timeZoneId = raw.timeZoneId;
  }
  return out;
}

export function validateEventEnvelope(rawEvent: unknown): { eventId: string; eventType: string; event: JsonMap } {
  if (!object(rawEvent) || typeof rawEvent.eventId !== "string" || !ID_PATTERN.test(rawEvent.eventId) ||
      typeof rawEvent.eventType !== "string" || typeof rawEvent.payloadJson !== "string" || rawEvent.payloadJson.length > MAX_EVENT_JSON_LENGTH) {
    invalid("Formato de evento inválido.");
  }
  let decoded: unknown;
  try { decoded = JSON.parse(rawEvent.payloadJson); }
  catch { invalid("JSON de evento inválido."); }
  if (!object(decoded) || decoded.eventId !== rawEvent.eventId || decoded.eventType !== rawEvent.eventType || !Number.isSafeInteger(decoded.createdAt)) {
    invalid("Identidad de evento inconsistente.");
  }
  return { eventId: rawEvent.eventId, eventType: rawEvent.eventType, event: decoded };
}

function union(a: unknown, b: unknown): string[] {
  return [...new Set([...(Array.isArray(a) ? a.filter(x => typeof x === "string") : []), ...(Array.isArray(b) ? b.filter(x => typeof x === "string") : [])])];
}

export function mergeBaseline(old: JsonMap, incoming: JsonMap): JsonMap {
  const result: JsonMap = { ...old, ...incoming };
  for (const field of ["points", "coins", "streak", "bestStreak", "dailyCount", "gamesPlayed", "memoramaWins", "perfectChallenges", "spokenWords"] as const) {
    result[field] = Math.max(Number(old[field] ?? 0), Number(incoming[field] ?? 0));
  }
  for (const field of SNAPSHOT_SETS) result[field] = union(old[field], incoming[field]);
  const completed = { ...(object(old.completedLessons) ? old.completedLessons : {}) };
  for (const [id, stars] of Object.entries(object(incoming.completedLessons) ? incoming.completedLessons : {})) completed[id] = Math.max(Number(completed[id] ?? 0), Number(stars));
  result.completedLessons = completed;
  const attemptCounts = { ...(object(old.lessonAttemptCounts) ? old.lessonAttemptCounts : {}) };
  for (const [id, count] of Object.entries(object(incoming.lessonAttemptCounts) ? incoming.lessonAttemptCounts : {})) {
    attemptCounts[id] = Math.max(Number(attemptCounts[id] ?? 0), Number(count));
  }
  result.lessonAttemptCounts = attemptCounts;
  result.attemptedLessons = union(result.attemptedLessons, Object.keys(attemptCounts));
  result.skippedLessons = (result.skippedLessons as string[]).filter(id => !(id in (result.completedLessons as object)));
  const oldActivity = typeof old.lastActiveDay === "string" ? old.lastActiveDay : null;
  const newActivity = typeof incoming.lastActiveDay === "string" ? incoming.lastActiveDay : null;
  const latestActivity = (newActivity ?? "") > (oldActivity ?? "") ? incoming : old;
  result.lastActiveDay = oldActivity || newActivity ? latestActivity.lastActiveDay : null;
  result.streak = Number(latestActivity.streak ?? 0);
  result.timeZoneId = latestActivity.timeZoneId ?? incoming.timeZoneId ?? old.timeZoneId ?? "UTC";
  const oldDailyDay = typeof old.dailyDay === "string" ? old.dailyDay : null;
  const newDailyDay = typeof incoming.dailyDay === "string" ? incoming.dailyDay : null;
  const latestDaily = (newDailyDay ?? "") > (oldDailyDay ?? "") ? incoming : old;
  result.dailyDay = oldDailyDay || newDailyDay ? latestDaily.dailyDay : null;
  result.dailyCount = Math.max(Number(old.dailyCount ?? 0), Number(incoming.dailyCount ?? 0));
  return result;
}

export function applyDelta(old: JsonMap, delta: JsonMap, firstDailyCompletion = true): JsonMap {
  const result: JsonMap = { ...old };
  for (const field of INT_FIELDS) {
    const value = Number(old[field] ?? 0) + Number(delta[field] ?? 0);
    if (value < 0 || value > 2_000_000_000) failed(`El progreso quedaría inválido: ${field}`);
    result[field] = value;
  }
  const oldDailyDay = typeof old.dailyDay === "string" ? old.dailyDay : null;
  const nextDailyDay = typeof delta.dailyDay === "string" ? delta.dailyDay : null;
  result.dailyDay = nextDailyDay && (!oldDailyDay || nextDailyDay > oldDailyDay) ? nextDailyDay : oldDailyDay;
  result.dailyCount = Number(old.dailyCount ?? 0) + (nextDailyDay && Number(delta.dailyCount ?? 0) > 0 && firstDailyCompletion ? 1 : 0);
  result.bestStreak = Math.max(Number(old.bestStreak ?? 0), Number(delta.bestStreak ?? 0));
  const oldActivityDay = typeof old.lastActiveDay === "string" ? old.lastActiveDay : null;
  if (typeof delta.lastActiveDay === "string" && (!oldActivityDay || delta.lastActiveDay > oldActivityDay)) {
    result.lastActiveDay = delta.lastActiveDay;
    result.streak = Number(delta.streak ?? 0);
  }
  for (const field of ["attemptedLessons", "skippedLessonsAdded", "skippedSectionsAdded", "learnedWordIds", "storiesDone", "badges", "ownedSkins", "completedGameSections"] as const) {
    const target = field === "skippedLessonsAdded" ? "skippedLessons" : field === "skippedSectionsAdded" ? "skippedSections" : field;
    result[target] = union(old[target], delta[field]);
  }
  for (const [field, target] of [["skippedLessonsRemoved", "skippedLessons"], ["skippedSectionsRemoved", "skippedSections"]] as const) {
    const removed = new Set(delta[field] as string[]);
    result[target] = union(old[target], []).filter(id => !removed.has(id));
  }
  const completed = { ...(object(old.completedLessons) ? old.completedLessons : {}) };
  for (const [id, stars] of Object.entries(object(delta.completedLessons) ? delta.completedLessons : {})) completed[id] = Math.max(Number(completed[id] ?? 0), Number(stars));
  result.completedLessons = completed;
  const attemptCounts = { ...(object(old.lessonAttemptCounts) ? old.lessonAttemptCounts : {}) };
  for (const [id, count] of Object.entries(object(delta.lessonAttemptCounts) ? delta.lessonAttemptCounts : {})) {
    attemptCounts[id] = Math.max(Number(attemptCounts[id] ?? 0), Number(count));
  }
  result.lessonAttemptCounts = attemptCounts;
  result.attemptedLessons = union(result.attemptedLessons, [...(delta.attemptedLessons as string[]), ...Object.keys(attemptCounts)]);
  result.skippedLessons = (result.skippedLessons as string[]).filter(id => !(id in completed));
  for (const field of ["name", "selectedAvatar", "timeZoneId"] as const) if (delta[field] !== undefined) result[field] = delta[field];
  return result;
}
