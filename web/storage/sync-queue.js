import { localDb } from "./local-db.js";
import { pullSyncChanges, pushSyncOperations } from "../services/sync-api.js";
import { apiRequest } from "../services/api.js";

export const SYNC_STATES = {
  LOCAL_ONLY: "LOCAL_ONLY",
  PENDING_SYNC: "PENDING_SYNC",
  SYNCED: "SYNCED",
  CONFLICT: "CONFLICT",
  SYNC_FAILED: "SYNC_FAILED"
};

export function generateUuid() {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return crypto.randomUUID();
  }
  return "xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx".replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0;
    const v = c === "x" ? r : (r & 0x3) | 0x8;
    return v.toString(16);
  });
}

export function normalizeTime(timeStr) {
  if (!timeStr) return "";
  return timeStr.length >= 5 ? timeStr.slice(0, 5) : timeStr;
}

export function hasLocalTimeOverlap(existingList, date, startTime, endTime, excludeUuid = null) {
  const s = normalizeTime(startTime);
  const e = normalizeTime(endTime);
  return (
    existingList.find((item) => {
      if (item.deletedAt || item.activityDate !== date) return false;
      if (excludeUuid && item.activityUuid === excludeUuid) return false;
      const is = normalizeTime(item.startTime);
      const ie = normalizeTime(item.endTime);
      return s < ie && e > is;
    }) || null
  );
}

export function computeBackoffMs(retryCount) {
  const base = 2000;
  const max = 60000;
  return Math.min(max, base * Math.pow(2, Math.max(0, retryCount)));
}

async function defaultActionRunner(action) {
  switch (action.actionType) {
    case "PLAN_NOTES":
      return apiRequest(`/api/plans/${encodeURIComponent(action.isoDate)}`, {
        method: "PUT",
        body: action.payload
      });
    case "GOAL_CREATE":
      return apiRequest("/api/goals", { method: "POST", body: action.payload });
    case "GOAL_PROGRESS":
      return apiRequest(`/api/goals/${encodeURIComponent(action.goalId)}/progress`, {
        method: "PATCH",
        body: { currentValue: action.currentValue }
      });
    case "GOAL_DELETE":
      return apiRequest(`/api/goals/${encodeURIComponent(action.goalId)}`, { method: "DELETE" });
    case "HABIT_CREATE":
      return apiRequest("/api/habits", { method: "POST", body: action.payload });
    case "HABIT_LOG": {
      let targetHabitId = action.habitId;
      if (String(targetHabitId).startsWith("local-") && action.habitTitle) {
        const habits = await apiRequest("/api/habits");
        const matched = (habits || []).find((h) => h.title === action.habitTitle);
        if (!matched) return null;
        targetHabitId = matched.habitId;
      }
      return apiRequest(`/api/habits/${encodeURIComponent(targetHabitId)}/logs`, {
        method: "POST",
        body: action.payload
      });
    }
    case "HABIT_DELETE":
      return apiRequest(`/api/habits/${encodeURIComponent(action.habitId)}`, { method: "DELETE" });
    case "USER_PROFILE_UPDATE":
      return apiRequest("/api/users/me", { method: "PUT", body: action.payload });
    default:
      return null;
  }
}

export function createSyncEngine({
  db = localDb,
  pushFn = pushSyncOperations,
  pullFn = pullSyncChanges,
  actionRunnerFn = defaultActionRunner,
  isOnlineFn = () => (typeof navigator !== "undefined" ? navigator.onLine : true),
  nowFn = () => Date.now()
} = {}) {
  let flushing = false;
  let bgSyncPromise = null;
  const listeners = new Set();

  function emit(eventName, detail = {}) {
    for (const fn of listeners) {
      try {
        fn(eventName, detail);
      } catch {
        // Ignore listener errors
      }
    }
    if (typeof window !== "undefined" && typeof window.dispatchEvent === "function") {
      window.dispatchEvent(new CustomEvent(`ryw:${eventName}`, { detail }));
    }
  }

  function subscribe(listener) {
    if (typeof listener !== "function") return () => {};
    listeners.add(listener);
    return () => listeners.delete(listener);
  }

  async function findReconcilableOp(recordUuid) {
    const queue = await db.getQueueItems();
    return (
      queue.find(
        (q) =>
          q.recordUuid === recordUuid &&
          (q.syncState === SYNC_STATES.PENDING_SYNC || q.syncState === SYNC_STATES.SYNC_FAILED)
      ) || null
    );
  }

  function triggerBackgroundSync({ forceRetry = true } = {}) {
    if (!isOnlineFn()) return Promise.resolve({ skipped: true });
    if (bgSyncPromise) return bgSyncPromise;
    bgSyncPromise = (async () => {
      try {
        emit("sync-status", { state: "syncing" });
        const pushRes = await flushSyncQueue({ forceRetry });
        const actionsRes = await flushPendingActions({ forceRetry });
        let pullRes = null;
        try {
          pullRes = await pullServerChanges();
        } catch {
          pullRes = null;
        }
        const detail = { ...pushRes, actionsSynced: actionsRes.synced, pulled: Boolean(pullRes) };
        emit("sync-status", { state: "idle", ...detail });
        if (pushRes.pushed > 0 || actionsRes.synced > 0 || pullRes) {
          emit("data-synced", detail);
        }
        return detail;
      } finally {
        bgSyncPromise = null;
      }
    })();
    return bgSyncPromise;
  }

  async function saveActivityOfflineFirst(payload, { isEdit = false, userId = null, backgroundSync = false } = {}) {
    const existingForDate = await db.getActivitiesByDate(payload.activityDate, userId);
    const uuid = payload.activityUuid || generateUuid();
    const conflict = hasLocalTimeOverlap(
      existingForDate,
      payload.activityDate,
      payload.startTime,
      payload.endTime,
      isEdit ? uuid : null
    );
    if (conflict) {
      const err = new Error(
        `Time interval ${payload.startTime}-${payload.endTime} overlaps with '${conflict.title}' (${conflict.startTime}-${conflict.endTime})`
      );
      err.status = 409;
      throw err;
    }

    const nowIso = new Date(nowFn()).toISOString();
    const existingRecord = isEdit ? await db.getActivityByUuid(uuid) : null;
    const localRecord = {
      ...(existingRecord || {}),
      ...payload,
      activityUuid: uuid,
      userId: userId ?? existingRecord?.userId ?? null,
      version: payload.version ?? existingRecord?.version ?? 0,
      status: payload.status || existingRecord?.status || "NOT_STARTED",
      completionPercentage:
        payload.completionPercentage ??
        (payload.status === "COMPLETED" ? 100 : existingRecord?.completionPercentage ?? 0),
      syncState: SYNC_STATES.PENDING_SYNC,
      updatedAt: nowIso
    };

    await db.saveActivity(localRecord);

    const activityBody = {
      activityUuid: uuid,
      title: localRecord.title,
      description: localRecord.description || null,
      activityDate: localRecord.activityDate,
      startTime: normalizeTime(localRecord.startTime),
      endTime: normalizeTime(localRecord.endTime),
      categoryId: localRecord.categoryId || null,
      priority: localRecord.priority || "MEDIUM",
      status: localRecord.status,
      completionPercentage: localRecord.completionPercentage,
      actualStart: localRecord.actualStart || null,
      actualEnd: localRecord.actualEnd || null,
      remarks: localRecord.remarks || null,
      version: isEdit ? localRecord.version : null
    };

    const existingPendingOp = await findReconcilableOp(uuid);
    if (existingPendingOp && (existingPendingOp.operation === "CREATE" || existingPendingOp.operation === "UPDATE")) {
      const preservedOp = existingPendingOp.operation;
      const preservedBaseVersion = preservedOp === "CREATE" ? null : existingPendingOp.baseVersion;
      await db.enqueueOperation({
        ...existingPendingOp,
        baseVersion: preservedBaseVersion,
        activity: {
          ...activityBody,
          version: preservedBaseVersion
        },
        syncState: SYNC_STATES.PENDING_SYNC,
        retryCount: 0,
        nextRetryAt: 0,
        lastError: null
      });
    } else {
      await db.enqueueOperation({
        clientOperationId: generateUuid(),
        entityType: "ACTIVITY",
        operation: isEdit ? "UPDATE" : "CREATE",
        recordUuid: uuid,
        baseVersion: isEdit ? localRecord.version : null,
        activity: activityBody,
        syncState: SYNC_STATES.PENDING_SYNC,
        retryCount: 0,
        nextRetryAt: 0,
        createdAt: nowIso
      });
    }

    if (isOnlineFn()) {
      if (backgroundSync) {
        void triggerBackgroundSync({ forceRetry: true });
      } else {
        await flushSyncQueue();
      }
    }
    return db.getActivityByUuid(uuid);
  }

  async function deleteActivityOfflineFirst(activityUuid, { backgroundSync = false } = {}) {
    const existing = await db.getActivityByUuid(activityUuid);
    if (!existing) return;
    const nowIso = new Date(nowFn()).toISOString();
    await db.saveActivity({
      ...existing,
      deletedAt: nowIso,
      syncState: SYNC_STATES.PENDING_SYNC,
      updatedAt: nowIso
    });

    const existingPendingOp = await findReconcilableOp(activityUuid);
    if (existingPendingOp && existingPendingOp.operation === "CREATE") {
      // Never synced to server: drop queued CREATE completely
      await db.removeQueueItem(existingPendingOp.clientOperationId);
    } else if (existingPendingOp && existingPendingOp.operation === "UPDATE") {
      await db.enqueueOperation({
        ...existingPendingOp,
        operation: "DELETE",
        activity: null,
        syncState: SYNC_STATES.PENDING_SYNC,
        retryCount: 0,
        nextRetryAt: 0,
        lastError: null
      });
    } else {
      await db.enqueueOperation({
        clientOperationId: generateUuid(),
        entityType: "ACTIVITY",
        operation: "DELETE",
        recordUuid: activityUuid,
        baseVersion: existing.version ?? 0,
        syncState: SYNC_STATES.PENDING_SYNC,
        retryCount: 0,
        nextRetryAt: 0,
        createdAt: nowIso
      });
    }

    if (isOnlineFn()) {
      if (backgroundSync) {
        void triggerBackgroundSync({ forceRetry: true });
      } else {
        await flushSyncQueue();
      }
    }
  }

  async function saveNoteOfflineFirst({
    activityId,
    activityUuid,
    noteUuid,
    noteTitle,
    noteContent,
    version = 0,
    isEdit = false,
    userId = null,
    backgroundSync = false
  }) {
    const uuid = noteUuid || generateUuid();
    const nowIso = new Date(nowFn()).toISOString();
    const existing = isEdit ? await db.getNoteByIdOrUuid(uuid) : null;
    const record = {
      ...(existing || {}),
      noteUuid: uuid,
      activityId: activityId ?? existing?.activityId ?? null,
      activityUuid: activityUuid ?? existing?.activityUuid ?? null,
      userId: userId ?? existing?.userId ?? null,
      noteTitle: noteTitle || null,
      noteContent,
      version: version ?? existing?.version ?? 0,
      syncState: SYNC_STATES.PENDING_SYNC,
      createdAt: existing?.createdAt || nowIso,
      updatedAt: nowIso
    };
    await db.saveNote(record);

    const noteBody = {
      noteUuid: uuid,
      noteTitle: record.noteTitle,
      noteContent: record.noteContent,
      version: isEdit ? record.version : null
    };

    const existingPendingOp = await findReconcilableOp(uuid);
    if (existingPendingOp && (existingPendingOp.operation === "CREATE" || existingPendingOp.operation === "UPDATE")) {
      const preservedOp = existingPendingOp.operation;
      const preservedBaseVersion = preservedOp === "CREATE" ? null : existingPendingOp.baseVersion;
      await db.enqueueOperation({
        ...existingPendingOp,
        baseVersion: preservedBaseVersion,
        activityId: record.activityId,
        activityUuid: record.activityUuid,
        note: { ...noteBody, version: preservedBaseVersion },
        syncState: SYNC_STATES.PENDING_SYNC,
        retryCount: 0,
        nextRetryAt: 0,
        lastError: null
      });
    } else {
      await db.enqueueOperation({
        clientOperationId: generateUuid(),
        entityType: "NOTE",
        operation: isEdit ? "UPDATE" : "CREATE",
        recordUuid: uuid,
        baseVersion: isEdit ? record.version : null,
        activityId: record.activityId,
        activityUuid: record.activityUuid,
        note: noteBody,
        syncState: SYNC_STATES.PENDING_SYNC,
        retryCount: 0,
        nextRetryAt: 0,
        createdAt: nowIso
      });
    }

    if (isOnlineFn()) {
      if (backgroundSync) {
        void triggerBackgroundSync({ forceRetry: true });
      } else {
        await flushSyncQueue();
      }
    }
    return db.getNoteByIdOrUuid(uuid);
  }

  async function deleteNoteOfflineFirst(noteUuid, { backgroundSync = false } = {}) {
    const existing = await db.getNoteByIdOrUuid(noteUuid);
    if (!existing) return;
    const nowIso = new Date(nowFn()).toISOString();
    await db.saveNote({
      ...existing,
      deletedAt: nowIso,
      syncState: SYNC_STATES.PENDING_SYNC,
      updatedAt: nowIso
    });

    const existingPendingOp = await findReconcilableOp(noteUuid);
    if (existingPendingOp && existingPendingOp.operation === "CREATE") {
      await db.removeQueueItem(existingPendingOp.clientOperationId);
    } else if (existingPendingOp && existingPendingOp.operation === "UPDATE") {
      await db.enqueueOperation({
        ...existingPendingOp,
        operation: "DELETE",
        note: null,
        syncState: SYNC_STATES.PENDING_SYNC,
        retryCount: 0,
        nextRetryAt: 0,
        lastError: null
      });
    } else {
      await db.enqueueOperation({
        clientOperationId: generateUuid(),
        entityType: "NOTE",
        operation: "DELETE",
        recordUuid: noteUuid,
        baseVersion: existing.version ?? 0,
        syncState: SYNC_STATES.PENDING_SYNC,
        retryCount: 0,
        nextRetryAt: 0,
        createdAt: nowIso
      });
    }

    if (isOnlineFn()) {
      if (backgroundSync) {
        void triggerBackgroundSync({ forceRetry: true });
      } else {
        await flushSyncQueue();
      }
    }
  }

  async function enqueueAction(action, { backgroundSync = true } = {}) {
    const now = nowFn();
    const record = {
      actionId: action.actionId || generateUuid(),
      dedupeKey: action.dedupeKey || null,
      retryCount: 0,
      nextRetryAt: 0,
      createdAt: new Date(now).toISOString(),
      ...action
    };

    if (record.dedupeKey) {
      const existing = await db.getPendingActions();
      for (const item of existing) {
        if (item.dedupeKey === record.dedupeKey) {
          await db.removePendingAction(item.actionId);
        }
      }
    }

    await db.enqueuePendingAction(record);
    if (backgroundSync && isOnlineFn()) {
      void triggerBackgroundSync({ forceRetry: true });
    }
    return record;
  }

  async function flushPendingActions({ forceRetry = false } = {}) {
    if (!isOnlineFn() || typeof db.getPendingActions !== "function") {
      return { synced: 0, failed: 0 };
    }
    const now = nowFn();
    const actions = await db.getPendingActions();
    let synced = 0;
    let failed = 0;

    for (const action of actions) {
      if (!forceRetry && (action.nextRetryAt || 0) > now) {
        continue;
      }
      try {
        await actionRunnerFn(action);
        await db.removePendingAction(action.actionId);
        synced++;
      } catch (err) {
        // Drop permanent 4xx validation/not-found errors after logging? No, drop 404 on delete, keep network errors
        if (err && err.status === 404 && (action.actionType === "GOAL_DELETE" || action.actionType === "HABIT_DELETE")) {
          await db.removePendingAction(action.actionId);
          synced++;
          continue;
        }
        if (err && err.status >= 400 && err.status < 500 && err.status !== 401 && err.status !== 429) {
          await db.removePendingAction(action.actionId);
          continue;
        }
        failed++;
        const nextRetryCount = (action.retryCount || 0) + 1;
        await db.enqueuePendingAction({
          ...action,
          retryCount: nextRetryCount,
          nextRetryAt: now + computeBackoffMs(nextRetryCount),
          lastError: err?.message || "Sync failed"
        });
      }
    }
    return { synced, failed };
  }

  async function flushSyncQueue({ forceRetry = false } = {}) {
    if (flushing || !isOnlineFn()) {
      return { pushed: 0, conflicts: 0, failed: 0 };
    }
    flushing = true;
    try {
      const now = nowFn();
      const allQueue = await db.getQueueItems();
      const eligible = allQueue.filter(
        (item) =>
          item.syncState === SYNC_STATES.PENDING_SYNC ||
          (item.syncState === SYNC_STATES.SYNC_FAILED && (forceRetry || (item.nextRetryAt || 0) <= now))
      );

      if (eligible.length === 0) {
        return { pushed: 0, conflicts: 0, failed: 0 };
      }

      const payloadOps = eligible.map((item) => ({
        clientOperationId: item.clientOperationId,
        entityType: item.entityType,
        operation: item.operation,
        recordUuid: item.recordUuid,
        baseVersion: item.baseVersion ?? null,
        activityId: item.activityId ?? null,
        activityUuid: item.activityUuid ?? null,
        activity: item.activity ?? null,
        note: item.note ?? null
      }));

      let response;
      try {
        response = await pushFn(payloadOps);
      } catch (networkErr) {
        for (const item of eligible) {
          const nextRetryCount = (item.retryCount || 0) + 1;
          await db.enqueueOperation({
            ...item,
            syncState: SYNC_STATES.SYNC_FAILED,
            retryCount: nextRetryCount,
            nextRetryAt: now + computeBackoffMs(nextRetryCount),
            lastError: networkErr.message
          });
        }
        return { pushed: 0, conflicts: 0, failed: eligible.length };
      }

      let synced = 0;
      let conflicts = 0;
      let failed = 0;

      for (const result of response.results || []) {
        const queued = eligible.find((q) => q.clientOperationId === result.clientOperationId);
        if (!queued) continue;

        if (result.syncStatus === SYNC_STATES.SYNCED) {
          synced++;
          if (result.entityType === "ACTIVITY" && result.serverRecord) {
            await db.saveActivity({ ...result.serverRecord, syncState: SYNC_STATES.SYNCED });
          } else if (result.entityType === "NOTE" && result.serverRecord) {
            await db.saveNote({
              ...result.serverRecord,
              activityUuid: queued.activityUuid || null,
              syncState: SYNC_STATES.SYNCED
            });
          }
          await db.removeQueueItem(queued.clientOperationId);
        } else if (result.syncStatus === SYNC_STATES.CONFLICT) {
          conflicts++;
          await db.enqueueOperation({
            ...queued,
            syncState: SYNC_STATES.CONFLICT,
            lastError: result.message,
            serverRecord: result.serverRecord || null,
            serverVersion: result.serverVersion ?? null
          });
          if (queued.entityType === "ACTIVITY") {
            const localAct = await db.getActivityByUuid(queued.recordUuid);
            if (localAct) {
              await db.saveActivity({ ...localAct, syncState: SYNC_STATES.CONFLICT });
            }
          }
        } else {
          failed++;
          const nextRetryCount = (queued.retryCount || 0) + 1;
          await db.enqueueOperation({
            ...queued,
            syncState: SYNC_STATES.SYNC_FAILED,
            retryCount: nextRetryCount,
            nextRetryAt: now + computeBackoffMs(nextRetryCount),
            lastError: result.message
          });
        }
      }

      return { pushed: synced, conflicts, failed };
    } finally {
      flushing = false;
    }
  }

  async function pullServerChanges() {
    if (!isOnlineFn()) return null;
    const since = await db.getMeta("lastPullAt");
    const pulled = await pullFn(since);
    if (!pulled) return null;

    const queue = await db.getQueueItems();
    const dirtyUuids = new Set(queue.map((q) => q.recordUuid));

    for (const act of pulled.activities || []) {
      if (!dirtyUuids.has(act.activityUuid)) {
        await db.saveActivity({ ...act, syncState: SYNC_STATES.SYNCED });
      }
    }
    for (const note of pulled.notes || []) {
      if (!dirtyUuids.has(note.noteUuid)) {
        await db.saveNote({ ...note, syncState: SYNC_STATES.SYNCED });
      }
    }
    if (pulled.serverTime) {
      await db.setMeta("lastPullAt", pulled.serverTime);
    }
    return pulled;
  }

  async function resolveConflictUseServer(clientOperationId) {
    const queue = await db.getQueueItems();
    const item = queue.find((q) => q.clientOperationId === clientOperationId);
    if (!item) return;
    if (item.entityType === "ACTIVITY" && item.serverRecord) {
      await db.saveActivity({ ...item.serverRecord, syncState: SYNC_STATES.SYNCED });
    } else if (item.entityType === "NOTE" && item.serverRecord) {
      await db.saveNote({ ...item.serverRecord, syncState: SYNC_STATES.SYNCED });
    }
    await db.removeQueueItem(clientOperationId);
  }

  async function resolveConflictKeepLocal(clientOperationId) {
    const queue = await db.getQueueItems();
    const item = queue.find((q) => q.clientOperationId === clientOperationId);
    if (!item || item.serverVersion == null) return;

    const updatedOp = {
      ...item,
      baseVersion: item.serverVersion,
      syncState: SYNC_STATES.PENDING_SYNC,
      activity: item.activity ? { ...item.activity, version: item.serverVersion } : item.activity,
      note: item.note ? { ...item.note, version: item.serverVersion } : item.note
    };
    await db.enqueueOperation(updatedOp);
    if (item.entityType === "ACTIVITY") {
      const localAct = await db.getActivityByUuid(item.recordUuid);
      if (localAct) {
        await db.saveActivity({
          ...localAct,
          version: item.serverVersion,
          syncState: SYNC_STATES.PENDING_SYNC
        });
      }
    }
    return flushSyncQueue({ forceRetry: true });
  }

  async function getSyncSummary() {
    const queue = await db.getQueueItems();
    const actions = typeof db.getPendingActions === "function" ? await db.getPendingActions() : [];
    return {
      totalQueued: queue.length + actions.length,
      pendingCount: queue.filter((q) => q.syncState === SYNC_STATES.PENDING_SYNC).length + actions.length,
      failedCount: queue.filter((q) => q.syncState === SYNC_STATES.SYNC_FAILED).length,
      conflictCount: queue.filter((q) => q.syncState === SYNC_STATES.CONFLICT).length,
      conflicts: queue.filter((q) => q.syncState === SYNC_STATES.CONFLICT),
      items: queue,
      pendingActions: actions
    };
  }

  return {
    subscribe,
    triggerBackgroundSync,
    saveActivityOfflineFirst,
    deleteActivityOfflineFirst,
    saveNoteOfflineFirst,
    deleteNoteOfflineFirst,
    enqueueAction,
    flushPendingActions,
    flushSyncQueue,
    pullServerChanges,
    resolveConflictUseServer,
    resolveConflictKeepLocal,
    getSyncSummary
  };
}

export const syncEngine = createSyncEngine();
