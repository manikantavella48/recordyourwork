import { searchActivities } from "../services/activity-api.js";
import { copyPlanToDate, fetchPlanForDate } from "../services/planner-api.js";
import { localDb } from "../storage/local-db.js";
import { syncEngine } from "../storage/sync-queue.js";
import { formatStatusBadge } from "./activity-status.js";
import { buildFallbackHourlySlots, formatDateInZone, formatReadableDate } from "./calendar.js";
import { startLiveClock } from "./clock.js";
import { bindDateNavigation } from "./date-navigation.js";
import { initAppShell } from "./navigation.js";
import { mergeActivities } from "./offline-analytics.js";
import { registerPageCleanup } from "./router.js";
import { escapeHtml } from "./validation.js";

export async function initDailyPlannerPage() {
  const user = await initAppShell("daily-planner");
  if (!user) return;

  const tz = user.timezone || "Asia/Kolkata";
  const urlParams = new URLSearchParams(window.location.search);
  let selectedDate = urlParams.get("date") || formatDateInZone(new Date(), tz);
  let renderSeq = 0;

  const stopClock = startLiveClock("liveClockBadge", tz, () => renderPlan());
  registerPageCleanup(stopClock);

  const onSyncUpdated = () => {
    void renderLocalOnly(selectedDate);
  };
  window.addEventListener("ryw:data-synced", onSyncUpdated);
  registerPageCleanup(() => window.removeEventListener("ryw:data-synced", onSyncUpdated));

  bindDateNavigation({
    getCurrentDate: () => selectedDate,
    getTimezone: () => tz,
    onSelectDate: (nextDate) => {
      selectedDate = nextDate;
      const url = new URL(window.location.href);
      url.searchParams.set("date", selectedDate);
      window.history.replaceState({ ...(window.history.state || {}), url: url.href }, "", url);
      void renderPlan();
    }
  });

  const searchForm = document.getElementById("searchForm");
  const clearSearchBtn = document.getElementById("clearSearchBtn");
  if (searchForm) {
    searchForm.addEventListener("submit", (e) => {
      e.preventDefault();
      void runSearch(user);
    });
  }
  if (clearSearchBtn) {
    clearSearchBtn.addEventListener("click", () => {
      document.getElementById("searchQuery").value = "";
      document.getElementById("searchFrom").value = "";
      document.getElementById("searchTo").value = "";
      document.getElementById("searchResultsSection").classList.add("hidden");
    });
  }

  const copyForm = document.getElementById("copyPlanForm");
  if (copyForm) {
    copyForm.addEventListener("submit", async (e) => {
      e.preventDefault();
      const targetDate = document.getElementById("copyTargetDate").value;
      const copyAlert = document.getElementById("copyPlanAlert");
      copyAlert.classList.add("hidden");
      try {
        if (!navigator.onLine) {
          const sourceList = await localDb.getActivitiesByDate(selectedDate, user.userId);
          for (const act of sourceList) {
            await syncEngine.saveActivityOfflineFirst(
              {
                title: act.title,
                description: act.description || "",
                activityDate: targetDate,
                startTime: act.startTime,
                endTime: act.endTime,
                categoryId: act.categoryId || null,
                priority: act.priority || "MEDIUM",
                status: "NOT_STARTED",
                completionPercentage: 0,
                remarks: act.remarks || ""
              },
              { isEdit: false, userId: user.userId, backgroundSync: true }
            );
          }
          copyAlert.textContent = `Copied ${sourceList.length} activities offline to ${targetDate}. Will sync automatically.`;
          copyAlert.className = "alert alert-success";
          selectedDate = targetDate;
          await renderPlan();
          return;
        }
        const res = await copyPlanToDate(selectedDate, targetDate);
        copyAlert.textContent = `Copied ${res.copiedCount} activities to ${res.targetDate}.`;
        copyAlert.className = "alert alert-success";
        selectedDate = targetDate;
        await renderPlan();
      } catch (err) {
        copyAlert.textContent = err.message;
        copyAlert.className = "alert alert-error";
      }
    });
  }

  const planNotesForm = document.getElementById("planNotesForm");
  if (planNotesForm) {
    planNotesForm.addEventListener("submit", async (e) => {
      e.preventDefault();
      const dailyGoal = document.getElementById("dailyGoalInput").value.trim();
      const dayNotes = document.getElementById("dayNotesInput").value.trim();
      const msgEl = document.getElementById("planNotesSavedMsg");
      const planKey = `plan:${user.userId}:${selectedDate}`;
      const existingCached = (await localDb.getCache(planKey)) || {};
      await localDb.setCache(planKey, { ...existingCached, dailyGoal, dayNotes });
      await syncEngine.enqueueAction(
        {
          actionType: "PLAN_NOTES",
          dedupeKey: planKey,
          isoDate: selectedDate,
          payload: { dailyGoal, dayNotes }
        },
        { backgroundSync: true }
      );
      if (msgEl) {
        msgEl.textContent = navigator.onLine ? "Saved!" : "Saved locally (will sync online)";
      }
    });
  }

  await renderPlan();

  async function renderLocalOnly(targetDate) {
    const todayIso = formatDateInZone(new Date(), tz);
    const planKey = `plan:${user.userId}:${targetDate}`;
    const [localActivities, cachedPlan] = await Promise.all([
      localDb.getActivitiesByDate(targetDate, user.userId),
      localDb.getCache(planKey)
    ]);
    const slots = cachedPlan?.hourlySlots || buildFallbackHourlySlots(targetDate, tz);
    paintPlanUi({
      targetDate,
      todayIso,
      activities: localActivities,
      slots,
      dailyGoal: cachedPlan?.dailyGoal || "",
      dayNotes: cachedPlan?.dayNotes || "",
      offlineMode: !navigator.onLine
    });
  }

  async function renderPlan() {
    const seq = ++renderSeq;
    const targetDate = selectedDate;

    const picker = document.getElementById("datePickerInput");
    if (picker) picker.value = targetDate;

    const addBtn = document.getElementById("addActivityTopBtn");
    if (addBtn) {
      addBtn.href = `/pages/add-activity.html?date=${encodeURIComponent(targetDate)}`;
    }

    // 1. Instant local-first render from IndexedDB
    await renderLocalOnly(targetDate);

    if (!navigator.onLine) {
      return;
    }

    // 2. Smooth background refresh from cloud
    void (async () => {
      try {
        await syncEngine.flushSyncQueue().catch(() => null);
        const planData = await fetchPlanForDate(targetDate);
        if (seq !== renderSeq || targetDate !== selectedDate) return;

        const queue = (await syncEngine.getSyncSummary()).items;
        const dirtyUuids = new Set(queue.map((i) => i.recordUuid));
        for (const act of planData.activities || []) {
          if (!dirtyUuids.has(act.activityUuid)) {
            await localDb.saveActivity({ ...act, syncState: "SYNCED" });
          }
        }

        const planKey = `plan:${user.userId}:${targetDate}`;
        const pendingActions = await localDb.getPendingActions();
        const hasPendingPlanNotes = pendingActions.some((a) => a.dedupeKey === planKey);
        const prevCachedPlan = await localDb.getCache(planKey);

        const effectiveGoal = hasPendingPlanNotes ? (prevCachedPlan?.dailyGoal ?? "") : (planData?.dailyGoal || "");
        const effectiveNotes = hasPendingPlanNotes ? (prevCachedPlan?.dayNotes ?? "") : (planData?.dayNotes || "");

        await localDb.setCache(planKey, {
          dailyGoal: effectiveGoal,
          dayNotes: effectiveNotes,
          hourlySlots: planData?.hourlySlots || null
        });

        const localActivities = await localDb.getActivitiesByDate(targetDate, user.userId);
        const mergedActivities = mergeActivities(planData?.activities || [], localActivities);
        const slots = planData?.hourlySlots || buildFallbackHourlySlots(targetDate, tz);
        const todayIso = formatDateInZone(new Date(), tz);

        paintPlanUi({
          targetDate,
          todayIso,
          activities: mergedActivities,
          slots,
          dailyGoal: effectiveGoal,
          dayNotes: effectiveNotes,
          offlineMode: false
        });
      } catch {
        // Keep local plan rendered quietly without blocking
      }
    })();
  }

  function paintPlanUi({ targetDate, todayIso, activities, slots, dailyGoal, dayNotes, offlineMode }) {
    document.getElementById("selectedDateHeading").textContent = formatReadableDate(targetDate);
    document.getElementById("selectedDateIso").textContent = targetDate;

    const dayTypeBadge = document.getElementById("dayTypeBadge");
    if (targetDate === todayIso) {
      dayTypeBadge.textContent = "Today";
      dayTypeBadge.className = "badge badge-info";
    } else if (targetDate < todayIso) {
      dayTypeBadge.textContent = "Historical Record";
      dayTypeBadge.className = "badge badge-warning";
    } else {
      dayTypeBadge.textContent = "Upcoming Plan";
      dayTypeBadge.className = "badge badge-success";
    }

    document.getElementById("offlineNotice")?.classList.toggle("hidden", !offlineMode);
    const goalInput = document.getElementById("dailyGoalInput");
    const notesInput = document.getElementById("dayNotesInput");
    if (goalInput && document.activeElement !== goalInput) goalInput.value = dailyGoal;
    if (notesInput && document.activeElement !== notesInput) notesInput.value = dayNotes;

    void renderConflictsPanel(renderPlan);
    renderPlannerDayStrip(slots, activities);
    renderTimetableGrid(slots, activities, targetDate, user.userId, () => renderLocalOnly(targetDate));
  }
}

function renderPlannerDayStrip(slots, activities) {
  const strip = document.getElementById("plannerDayStrip");
  if (!strip) return;
  strip.innerHTML = slots
    .map((slot) => {
      const slotStart = slot.startTime.slice(0, 5);
      const slotEnd = slot.endTime.slice(0, 5) === "23:59" ? "24:00" : slot.endTime.slice(0, 5);
      const matching = activities.filter((a) => a.startTime.slice(0, 5) < slotEnd && a.endTime.slice(0, 5) > slotStart);
      let cls = "";
      if (matching.length > 0) {
        cls = matching.every((m) => m.status === "COMPLETED") ? "completed" : "planned";
      }
      if (slot.currentHour) cls += " current";
      return `<a href="#hour-${slot.hourOfDay}" class="day-strip-cell ${cls}" title="${escapeHtml(slot.label)}">${String(slot.hourOfDay).padStart(2, "0")}</a>`;
    })
    .join("");
}

function renderTimetableGrid(slots, activities, selectedDate, userId, onLocalRefresh) {
  const grid = document.getElementById("timetableGrid");
  if (!grid) return;

  grid.innerHTML = slots
    .map((slot) => {
      const slotStart = slot.startTime.slice(0, 5);
      const slotEnd = slot.endTime.slice(0, 5) === "23:59" ? "24:00" : slot.endTime.slice(0, 5);

      const matching = activities.filter((a) => {
        const aStart = (a.startTime || "").slice(0, 5);
        const aEnd = (a.endTime || "").slice(0, 5);
        return aStart < slotEnd && aEnd > slotStart;
      });

      const contentHtml =
        matching.length === 0
          ? `<div class="empty-slot-action">
               <span>Available interval</span>
               <a class="btn btn-ghost btn-sm" href="/pages/add-activity.html?date=${encodeURIComponent(selectedDate)}&start=${encodeURIComponent(slotStart)}">+ Add</a>
             </div>`
          : matching.map((act) => renderActivityCard(act, slotStart, slotEnd)).join("");

      return `
        <div id="hour-${slot.hourOfDay}" class="hour-row ${matching.length > 0 ? "has-activity" : "is-inactive"} ${slot.currentHour ? "current-hour" : ""}" data-hour="${slot.hourOfDay}" data-hour-tone="${slot.hourOfDay % 6}">
          <div class="hour-label">
            <span>${escapeHtml(slot.label)}</span>
            ${slot.currentHour ? `<span class="badge badge-info" style="align-self:flex-start;"><span class="live-dot"></span>Now</span>` : ""}
          </div>
          <div class="hour-content">
            ${contentHtml}
          </div>
        </div>
      `;
    })
    .join("");

  grid.querySelectorAll("[data-quick-complete]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      const uuid = btn.getAttribute("data-quick-complete");
      const act = activities.find((a) => a.activityUuid === uuid);
      if (!act) return;
      await syncEngine.saveActivityOfflineFirst(
        { ...act, status: "COMPLETED", completionPercentage: 100 },
        { isEdit: true, userId: act.userId ?? userId, backgroundSync: true }
      );
      if (onLocalRefresh) await onLocalRefresh();
    });
  });
}

function renderActivityCard(act, slotStart, slotEnd) {
  const aStart = (act.startTime || "").slice(0, 5);
  const aEnd = (act.endTime || "").slice(0, 5);
  const spansMultiple = aStart < slotStart || aEnd > slotEnd;
  const borderColor = act.categoryColor || "#2459A6";
  const pct = Number(act.completionPercentage ?? 0);
  const idQuery =
    act.activityId != null
      ? `id=${encodeURIComponent(act.activityId)}`
      : `uuid=${encodeURIComponent(act.activityUuid)}`;

  return `
    <div class="activity-chip ${spansMultiple ? "spanning" : ""}" style="border-left-color:${escapeHtml(borderColor)};">
      <div class="activity-chip-main">
        <a class="activity-chip-title" href="/pages/activity-details.html?${idQuery}">${escapeHtml(act.title)}</a>
        <div class="activity-chip-meta">
          <span>${escapeHtml(aStart)} – ${escapeHtml(aEnd)}</span>
          ${act.categoryName ? `<span>${escapeHtml(act.categoryName)}</span>` : ""}
          <span>Priority: ${escapeHtml(act.priority || "MEDIUM")}</span>
          <span>${pct}%</span>
          ${formatStatusBadge(act.status)}
          ${spansMultiple ? `<span class="badge badge-info">Multi-hour block</span>` : ""}
          ${act.syncState && act.syncState !== "SYNCED" ? `<span class="badge badge-warning">${escapeHtml(act.syncState)}</span>` : ""}
        </div>
        <div class="chip-progress-bar" aria-hidden="true">
          <div class="chip-progress-fill ${act.status === "COMPLETED" ? "done" : ""}" style="width:${Math.min(100, Math.max(0, pct))}%"></div>
        </div>
        ${act.description ? `<div style="font-size:0.82rem;color:var(--color-muted);">${escapeHtml(act.description)}</div>` : ""}
      </div>
      <div class="activity-chip-actions">
        ${act.status !== "COMPLETED" ? `<button type="button" class="btn btn-primary btn-sm" data-quick-complete="${escapeHtml(act.activityUuid)}">Done</button>` : ""}
        <a class="btn btn-secondary btn-sm" href="/pages/activity-details.html?${idQuery}">Details &amp; Notes</a>
        <a class="btn btn-ghost btn-sm" href="/pages/edit-activity.html?${idQuery}">Edit</a>
      </div>
    </div>
  `;
}

async function renderConflictsPanel(onResolved) {
  const panel = document.getElementById("syncConflictPanel");
  if (!panel) return;
  const summary = await syncEngine.getSyncSummary();
  if (summary.conflictCount === 0) {
    panel.classList.add("hidden");
    panel.innerHTML = "";
    return;
  }

  panel.classList.remove("hidden");
  panel.innerHTML = `
    <strong>Sync Conflict Detected (${summary.conflictCount})</strong>
    <p style="margin:6px 0 12px;font-size:0.875rem;">
      A record was edited on another device. Choose whether to keep your local edit or accept the server copy.
    </p>
    ${summary.conflicts
      .map(
        (c) => `
      <div class="note-card" style="background:var(--color-surface);margin-bottom:8px;">
        <div><strong>${escapeHtml(c.entityType)}</strong> (${escapeHtml(c.recordUuid)})</div>
        <div style="font-size:0.82rem;color:var(--color-muted);margin:4px 0 8px;">${escapeHtml(c.lastError || "Version mismatch")}</div>
        <div class="quick-actions">
          <button type="button" class="btn btn-primary btn-sm" data-keep-local="${escapeHtml(c.clientOperationId)}">Keep Mine</button>
          <button type="button" class="btn btn-secondary btn-sm" data-use-server="${escapeHtml(c.clientOperationId)}">Use Server Version</button>
        </div>
      </div>`
      )
      .join("")}
  `;

  panel.querySelectorAll("[data-keep-local]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      await syncEngine.resolveConflictKeepLocal(btn.getAttribute("data-keep-local"));
      await onResolved();
    });
  });

  panel.querySelectorAll("[data-use-server]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      await syncEngine.resolveConflictUseServer(btn.getAttribute("data-use-server"));
      await onResolved();
    });
  });
}

async function runSearch(user) {
  const q = document.getElementById("searchQuery").value.trim();
  const from = document.getElementById("searchFrom").value;
  const to = document.getElementById("searchTo").value;
  const section = document.getElementById("searchResultsSection");
  const container = document.getElementById("searchResultsList");
  section.classList.remove("hidden");

  // Instant local search first
  const localItems = await localDb.searchLocalActivities(q, from, to, user.userId);
  paintSearchResults(container, localItems);

  if (!navigator.onLine) return;

  try {
    const page = await searchActivities({ q, from, to, page: 0, size: 30 });
    const serverItems = page.content || [];
    paintSearchResults(container, serverItems.length >= localItems.length ? serverItems : localItems);
  } catch {
    // Keep local search results
  }
}

function paintSearchResults(container, items) {
  if (items.length === 0) {
    container.innerHTML = `<p style="color:var(--color-muted);margin:0;">No matching activities found.</p>`;
    return;
  }

  container.innerHTML = items
    .map((a) => {
      const idQuery = a.activityId != null ? `id=${encodeURIComponent(a.activityId)}` : `uuid=${encodeURIComponent(a.activityUuid)}`;
      return `
      <div class="activity-chip" style="margin-bottom:8px;">
        <div class="activity-chip-main">
          <a class="activity-chip-title" href="/pages/activity-details.html?${idQuery}">${escapeHtml(a.title)}</a>
          <div class="activity-chip-meta">
            <span>${escapeHtml(a.activityDate)}</span>
            <span>${escapeHtml(a.startTime.slice(0, 5))}–${escapeHtml(a.endTime.slice(0, 5))}</span>
            ${formatStatusBadge(a.status)}
          </div>
        </div>
        <a class="btn btn-secondary btn-sm" href="/pages/daily-planner.html?date=${encodeURIComponent(a.activityDate)}">Open Day</a>
      </div>`;
    })
    .join("");
}
