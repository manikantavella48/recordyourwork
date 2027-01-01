import test from "node:test";
import assert from "node:assert/strict";

import { validateActivityForm, validateEmail, validatePasswordStrength } from "../js/validation.js";
import { buildFallbackHourlySlots, formatDateInZone, shiftIsoDate } from "../js/calendar.js";
import { createInMemoryStorage, createLocalDb } from "../storage/local-db.js";
import { SYNC_STATES, createSyncEngine, hasLocalTimeOverlap } from "../storage/sync-queue.js";

test("Validation rules enforce Phase 2 and Phase 3 constraints", () => {
  assert.equal(validateEmail("user@example.com"), true);
  assert.equal(validateEmail("bad-email"), false);

  assert.equal(validatePasswordStrength("weak"), "Password must be between 8 and 72 characters.");
  assert.ok(validatePasswordStrength("alllowercase1"));
  assert.equal(validatePasswordStrength("StrongPass1"), null);

  const overnightErrs = validateActivityForm({
    title: "Late Shift",
    activityDate: "2026-12-31",
    startTime: "23:00",
    endTime: "01:00",
    status: "NOT_STARTED",
    completionPercentage: 0
  });
  assert.ok(overnightErrs.endTime);

  const partialErrs = validateActivityForm({
    title: "Report",
    activityDate: "2026-12-31",
    startTime: "10:00",
    endTime: "11:00",
    status: "PARTIALLY_COMPLETED",
    completionPercentage: 100
  });
  assert.ok(partialErrs.completionPercentage);

  const validErrs = validateActivityForm({
    title: "Report",
    activityDate: "2026-12-31",
    startTime: "10:00",
    endTime: "11:00",
    status: "PARTIALLY_COMPLETED",
    completionPercentage: 65
  });
  assert.deepEqual(validErrs, {});
});

test("Calendar fallback generates 24 slots and highlights only today", () => {
  const tz = "Asia/Kolkata";
  const today = formatDateInZone(new Date(), tz);
  const tomorrow = shiftIsoDate(today, 1);

  const todaySlots = buildFallbackHourlySlots(today, tz);
  assert.equal(todaySlots.length, 24);
  assert.equal(todaySlots.filter((s) => s.currentHour).length, 1);

  const tomorrowSlots = buildFallbackHourlySlots(tomorrow, tz);
  assert.equal(tomorrowSlots.length, 24);
  assert.equal(tomorrowSlots.filter((s) => s.currentHour).length, 0);
});

test("Offline queue stores changes immediately, prevents overlaps, retries, and surfaces conflicts", async () => {
  const db = createLocalDb(createInMemoryStorage());
  let online = false;
  let pushCalls = [];

  const engine = createSyncEngine({
    db,
    isOnlineFn: () => online,
    pushFn: async (ops) => {
      pushCalls.push(ops);
      return {
        serverTime: "2026-12-31T12:00:00Z",
        results: ops.map((op) => {
          if (op.operation === "UPDATE") {
            return {
              clientOperationId: op.clientOperationId,
              recordUuid: op.recordUuid,
              entityType: op.entityType,
              syncStatus: SYNC_STATES.CONFLICT,
              serverVersion: 2,
              message: "Version conflict on server",
              serverRecord: { ...op.activity, activityId: 42, version: 2, title: "Server Title" }
            };
          }
          return {
            clientOperationId: op.clientOperationId,
            recordUuid: op.recordUuid,
            entityType: op.entityType,
            syncStatus: SYNC_STATES.SYNCED,
            serverVersion: 0,
            serverRecord: { ...op.activity, activityId: 42, version: 0 }
          };
        })
      };
    },
    pullFn: async () => ({ serverTime: "2026-12-31T12:00:00Z", activities: [], notes: [] })
  });

  // 1. Offline create saves locally and queues PENDING_SYNC
  const created = await engine.saveActivityOfflineFirst(
    {
      title: "Offline Deep Work",
      activityDate: "2026-12-31",
      startTime: "09:00",
      endTime: "10:00"
    },
    { isEdit: false, userId: 7 }
  );

  assert.equal(created.syncState, SYNC_STATES.PENDING_SYNC);
  const summaryBefore = await engine.getSyncSummary();
  assert.equal(summaryBefore.pendingCount, 1);

  // 2. Local overlap detection rejects overlapping offline entry
  await assert.rejects(
    engine.saveActivityOfflineFirst(
      {
        title: "Overlapping Offline Call",
        activityDate: "2026-12-31",
        startTime: "09:30",
        endTime: "10:30"
      },
      { isEdit: false, userId: 7 }
    ),
    /overlaps/
  );

  // 3. Reconnect and flush queue -> SYNCED
  online = true;
  const flush1 = await engine.flushSyncQueue();
  assert.equal(flush1.pushed, 1);
  assert.equal(pushCalls.length, 1);

  const syncedAct = await db.getActivityByUuid(created.activityUuid);
  assert.equal(syncedAct.syncState, SYNC_STATES.SYNCED);
  assert.equal(syncedAct.activityId, 42);

  // 4. Stale update returns CONFLICT and keeps conflict visible in queue
  await engine.saveActivityOfflineFirst(
    {
      activityUuid: created.activityUuid,
      title: "Local Edit",
      activityDate: "2026-12-31",
      startTime: "09:00",
      endTime: "10:00",
      version: 0
    },
    { isEdit: true, userId: 7 }
  );

  const summaryConflict = await engine.getSyncSummary();
  assert.equal(summaryConflict.conflictCount, 1);
  const conflictOpId = summaryConflict.conflicts[0].clientOperationId;

  // 5. Resolving with Use Server Version updates local DB and clears queue
  await engine.resolveConflictUseServer(conflictOpId);
  const resolvedAct = await db.getActivityByUuid(created.activityUuid);
  assert.equal(resolvedAct.title, "Server Title");
  assert.equal(resolvedAct.syncState, SYNC_STATES.SYNCED);
  assert.equal((await engine.getSyncSummary()).totalQueued, 0);

  // Verify helper handles adjacent non-overlapping slots
  assert.equal(
    hasLocalTimeOverlap([resolvedAct], "2026-12-31", "10:00", "10:30"),
    null
  );
});
