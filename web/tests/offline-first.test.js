import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

import { createInMemoryStorage, createLocalDb } from "../storage/local-db.js";
import { SYNC_STATES, createSyncEngine } from "../storage/sync-queue.js";
import { buildLocalCalendarData, buildLocalReport, searchLocalNotesJoined } from "../js/offline-analytics.js";
import { getHomeRouteForRole, getNavItemsForRole, normalizeRole } from "../js/navigation.js";
import { clearSession, ensureAuthenticated, getCachedUser, refreshAccessToken, setSession } from "../services/api.js";

const WEB_ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");

function installMockBrowser({ online = true, fetchImpl = null } = {}) {
  const localMap = new Map();
  const sessionMap = new Map();
  const dispatchedEvents = [];

  const makeStorage = (map) => ({
    getItem: (k) => (map.has(k) ? map.get(k) : null),
    setItem: (k, v) => map.set(k, String(v)),
    removeItem: (k) => map.delete(k)
  });

  const prev = {
    window: globalThis.window,
    navigator: globalThis.navigator,
    fetch: globalThis.fetch,
    CustomEvent: globalThis.CustomEvent
  };

  globalThis.CustomEvent = class CustomEvent {
    constructor(type, init = {}) {
      this.type = type;
      this.detail = init.detail;
    }
  };
  globalThis.window = {
    location: { protocol: "https:", hostname: "recordyourwork.onrender.com", port: "", href: "https://recordyourwork.onrender.com/" },
    localStorage: makeStorage(localMap),
    sessionStorage: makeStorage(sessionMap),
    dispatchEvent: (ev) => dispatchedEvents.push(ev)
  };
  Object.defineProperty(globalThis, "navigator", {
    configurable: true,
    value: { onLine: online }
  });
  if (fetchImpl) {
    globalThis.fetch = fetchImpl;
  }

  return {
    localMap,
    sessionMap,
    dispatchedEvents,
    restore() {
      clearSession({ clearPersistent: true });
      globalThis.window = prev.window;
      Object.defineProperty(globalThis, "navigator", { configurable: true, value: prev.navigator });
      globalThis.fetch = prev.fetch;
      globalThis.CustomEvent = prev.CustomEvent;
    }
  };
}

test("Service worker uses cache-first stale-while-revalidate and caches offline-analytics.js", () => {
  const sw = fs.readFileSync(path.join(WEB_ROOT, "service-worker.js"), "utf8");
  assert.ok(sw.includes("/js/offline-analytics.js"));
  assert.ok(sw.includes("ignoreSearch: true"));
  assert.ok(sw.includes("getCanonicalCacheUrl"));
  assert.ok(sw.includes("isValidCacheCandidate"));
});

test("Offline coalescing merges CREATE+UPDATE, UPDATE+UPDATE, and drops CREATE+DELETE cleanly", async () => {
  const db = createLocalDb(createInMemoryStorage());
  let online = false;
  const pushedBatches = [];

  const engine = createSyncEngine({
    db,
    isOnlineFn: () => online,
    pushFn: async (ops) => {
      pushedBatches.push(ops);
      return {
        serverTime: "2027-01-02T10:00:00Z",
        results: ops.map((op) => ({
          clientOperationId: op.clientOperationId,
          recordUuid: op.recordUuid,
          entityType: op.entityType,
          syncStatus: SYNC_STATES.SYNCED,
          serverVersion: op.operation === "CREATE" ? 0 : 1,
          serverRecord: op.activity ? { ...op.activity, activityId: 101, version: op.operation === "CREATE" ? 0 : 1 } : null
        }))
      };
    },
    pullFn: async () => ({ serverTime: "2027-01-02T10:00:00Z", activities: [], notes: [] })
  });

  // 1. Offline CREATE then offline UPDATE -> remains single CREATE with updated title
  const created = await engine.saveActivityOfflineFirst(
    { title: "Draft Block", activityDate: "2027-01-02", startTime: "09:00", endTime: "10:00" },
    { isEdit: false, userId: 5 }
  );
  await engine.saveActivityOfflineFirst(
    {
      activityUuid: created.activityUuid,
      title: "Refined Block",
      activityDate: "2027-01-02",
      startTime: "09:00",
      endTime: "10:00",
      status: "COMPLETED",
      completionPercentage: 100
    },
    { isEdit: true, userId: 5 }
  );

  let q = await db.getQueueItems();
  assert.equal(q.length, 1);
  assert.equal(q[0].operation, "CREATE");
  assert.equal(q[0].activity.title, "Refined Block");
  assert.equal(q[0].activity.status, "COMPLETED");

  // 2. Second offline item: CREATE then DELETE -> queue drops CREATE cleanly
  const temp = await engine.saveActivityOfflineFirst(
    { title: "Temp Item", activityDate: "2027-01-02", startTime: "11:00", endTime: "12:00" },
    { isEdit: false, userId: 5 }
  );
  assert.equal((await db.getQueueItems()).length, 2);
  await engine.deleteActivityOfflineFirst(temp.activityUuid);
  assert.equal((await db.getQueueItems()).length, 1);

  // 3. Flush when online -> only the single CREATE pushes
  online = true;
  const flushRes = await engine.flushSyncQueue();
  assert.equal(flushRes.pushed, 1);
  assert.equal(pushedBatches[0].length, 1);

  // 4. Multiple offline UPDATEs on synced item -> coalesces keeping baseVersion=0
  online = false;
  await engine.saveActivityOfflineFirst(
    { activityUuid: created.activityUuid, title: "Edit 1", activityDate: "2027-01-02", startTime: "09:00", endTime: "10:00", version: 0 },
    { isEdit: true, userId: 5 }
  );
  await engine.saveActivityOfflineFirst(
    { activityUuid: created.activityUuid, title: "Edit 2", activityDate: "2027-01-02", startTime: "09:00", endTime: "10:00", version: 0 },
    { isEdit: true, userId: 5 }
  );

  q = await db.getQueueItems();
  assert.equal(q.length, 1);
  assert.equal(q[0].operation, "UPDATE");
  assert.equal(q[0].baseVersion, 0);
  assert.equal(q[0].activity.title, "Edit 2");
});

test("Pending actions queue replays when online and deduplicates by dedupeKey", async () => {
  const db = createLocalDb(createInMemoryStorage());
  let online = false;
  const ranActions = [];

  const engine = createSyncEngine({
    db,
    isOnlineFn: () => online,
    actionRunnerFn: async (action) => {
      ranActions.push(action);
    }
  });

  await engine.enqueueAction(
    { actionType: "PLAN_NOTES", dedupeKey: "plan:1:2027-01-02", isoDate: "2027-01-02", payload: { dailyGoal: "First", dayNotes: "" } },
    { backgroundSync: false }
  );
  await engine.enqueueAction(
    { actionType: "PLAN_NOTES", dedupeKey: "plan:1:2027-01-02", isoDate: "2027-01-02", payload: { dailyGoal: "Updated", dayNotes: "Done" } },
    { backgroundSync: false }
  );

  assert.equal((await engine.getSyncSummary()).totalQueued, 1);

  online = true;
  const res = await engine.flushPendingActions({ forceRetry: true });
  assert.equal(res.synced, 1);
  assert.equal(ranActions.length, 1);
  assert.equal(ranActions[0].payload.dailyGoal, "Updated");
  assert.equal((await engine.getSyncSummary()).totalQueued, 0);
});

test("Offline analytics builds calendar, reports, and joined notes accurately", () => {
  const categories = [{ categoryId: 1, categoryName: "Work", colorCode: "#2563EB" }];
  const activities = [
    {
      activityId: 10,
      activityUuid: "u-1",
      title: "Architecture",
      activityDate: "2027-01-02",
      startTime: "09:00",
      endTime: "11:00",
      categoryId: 1,
      status: "COMPLETED",
      completionPercentage: 100
    },
    {
      activityId: 11,
      activityUuid: "u-2",
      title: "Testing",
      activityDate: "2027-01-02",
      startTime: "14:00",
      endTime: "15:00",
      categoryId: 1,
      status: "PARTIALLY_COMPLETED",
      completionPercentage: 50
    }
  ];
  const notes = [
    {
      noteUuid: "n-1",
      activityUuid: "u-1",
      noteTitle: "Sync Plan",
      noteContent: "Cache-first service worker works offline",
      updatedAt: "2027-01-02T09:30:00Z"
    }
  ];

  const weekCal = buildLocalCalendarData(activities, "WEEK", "2027-01-02", "Asia/Kolkata");
  assert.equal(weekCal.days.length, 7);
  const jan2 = weekCal.days.find((d) => d.date === "2027-01-02");
  assert.equal(jan2.totalActivities, 2);
  assert.equal(jan2.completedCount, 1);
  assert.equal(jan2.completionPercentage, 75);

  const report = buildLocalReport(activities, categories, "MONTHLY", "2027-01-02", "Asia/Kolkata");
  assert.equal(report.totalActivities, 2);
  assert.equal(report.plannedHours, 3);
  assert.equal(report.completedHours, 2);
  assert.equal(report.actualProductiveHours, 2.5);
  assert.equal(report.categoryBreakdown[0].categoryName, "Work");

  const joined = searchLocalNotesJoined(notes, activities, "cache-first");
  assert.equal(joined.length, 1);
  assert.equal(joined[0].activityTitle, "Architecture");
  assert.equal(joined[0].activityDate, "2027-01-02");
});

test("Persistent session opens immediately offline and preserves session on 503 Render cold-start", async () => {
  const mock = installMockBrowser({
    online: false,
    fetchImpl: async () => new Response("Service Unavailable", { status: 503 })
  });

  try {
    setSession(
      {
        accessToken: "jwt-1",
        user: { userId: 7, fullName: "Manikanta", theme: "DARK", timezone: "Asia/Kolkata" }
      },
      { remember: true }
    );

    // Simulate closing tab (sessionStorage wiped) while localStorage keeps persistent user
    mock.sessionMap.clear();
    // Clear in-memory module cache by calling clearSession({ clearPersistent: false })
    clearSession({ clearPersistent: false });

    const offlineUser = await ensureAuthenticated({ redirectTo: "/pages/login.html" });
    assert.equal(offlineUser.userId, 7);
    assert.equal(offlineUser.fullName, "Manikanta");

    // Simulate server waking up with 503 while online -> must NOT wipe persistent user
    Object.defineProperty(globalThis, "navigator", { configurable: true, value: { onLine: true } });
    const refreshed = await refreshAccessToken({ timeoutMs: 2000 });
    assert.equal(refreshed, null);
    assert.equal(getCachedUser()?.userId, 7);

    // Simulate real 401 -> DOES clear persistent user and fires auth-expired event
    globalThis.fetch = async () => new Response("Unauthorized", { status: 401 });
    await refreshAccessToken({ timeoutMs: 2000 });
    assert.equal(getCachedUser(), null);
    assert.ok(mock.dispatchedEvents.some((e) => e.type === "ryw:auth-expired"));
  } finally {
    mock.restore();
  }
});

test("RBAC navigation helpers enforce role home routes and menu scopes", () => {
  assert.equal(normalizeRole("USER"), "FACULTY");
  assert.equal(getHomeRouteForRole("ADMIN"), "/pages/admin-dashboard.html");
  assert.equal(getHomeRouteForRole("PRINCIPAL"), "/pages/principal-dashboard.html");
  assert.equal(getHomeRouteForRole("HOD"), "/pages/hod-dashboard.html");
  assert.equal(getHomeRouteForRole("FACULTY"), "/pages/dashboard.html");
  assert.equal(getHomeRouteForRole("USER"), "/pages/dashboard.html");

  const adminIds = getNavItemsForRole("ADMIN").map((i) => i.id);
  assert.ok(adminIds.includes("admin-dashboard"));
  assert.ok(adminIds.includes("departments"));
  assert.ok(adminIds.includes("users"));
  assert.ok(adminIds.includes("admin"));

  const principalIds = getNavItemsForRole("PRINCIPAL").map((i) => i.id);
  assert.ok(principalIds.includes("principal-dashboard"));
  assert.ok(principalIds.includes("departments"));
  assert.ok(principalIds.includes("users"));
  assert.ok(!principalIds.includes("admin"));

  const hodIds = getNavItemsForRole("HOD").map((i) => i.id);
  assert.ok(hodIds.includes("hod-dashboard"));
  assert.ok(hodIds.includes("users"));
  assert.ok(hodIds.includes("erp-reports"));
  assert.ok(!hodIds.includes("departments"));
  assert.ok(!hodIds.includes("admin"));

  const facultyIds = getNavItemsForRole("FACULTY").map((i) => i.id);
  assert.ok(facultyIds.includes("dashboard"));
  assert.ok(facultyIds.includes("daily-planner"));
  assert.ok(!facultyIds.includes("admin-dashboard"));
  assert.ok(!facultyIds.includes("principal-dashboard"));
  assert.ok(!facultyIds.includes("hod-dashboard"));
  assert.ok(!facultyIds.includes("departments"));
  assert.ok(!facultyIds.includes("users"));
  assert.ok(!facultyIds.includes("erp-reports"));
  assert.ok(!facultyIds.includes("admin"));
});

test("buildLocalReport does not double-count overlapping actual work hours", () => {
  const overlapping = [
    {
      activityId: 1,
      activityUuid: "ov-1",
      userId: 5,
      title: "Morning Lecture",
      activityDate: "2027-01-05",
      startTime: "09:00",
      endTime: "11:00",
      status: "COMPLETED",
      completionPercentage: 100
    },
    {
      activityId: 2,
      activityUuid: "ov-2",
      userId: 5,
      title: "Overlapping Lab Mentoring",
      activityDate: "2027-01-05",
      startTime: "10:00",
      endTime: "12:00",
      status: "COMPLETED",
      completionPercentage: 100
    }
  ];
  const rep = buildLocalReport(overlapping, [], "DAILY", "2027-01-05", "Asia/Kolkata");
  assert.equal(rep.plannedHours, 4);
  // Union of [09:00, 11:00] and [10:00, 12:00] is [09:00, 12:00] = 3 hours
  assert.equal(rep.actualProductiveHours, 3);
});
