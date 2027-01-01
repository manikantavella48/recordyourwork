import { searchActivities, updateActivityStatus } from "../services/activity-api.js";
import { copyPlanToDate, fetchPlanForDate, updatePlanNotes } from "../services/planner-api.js";
import { localDb } from "../storage/local-db.js";
import { syncEngine } from "../storage/sync-queue.js";
import { formatStatusBadge } from "./activity-status.js";
import { buildFallbackHourlySlots, formatDateInZone, formatReadableDate } from "./calendar.js";
import { startLiveClock } from "./clock.js";
import { bindDateNavigation } from "./date-navigation.js";
import { initAppShell } from "./navigation.js";
import { getSkeletonHtml, registerPageCleanup } from "./router.js";
import { escapeHtml } from "./validation.js";

export async function initDailyPlannerPage() {
  const user = await initAppShell("daily-planner");
  if (!user) return;

  const tz = user.timezone || "Asia/Kolkata";
  const urlParams = new URLSearchParams(window.location.search);
  let selectedDate = urlParams.get("date") || formatDateInZone(new Date(), tz);

  const stopClock = startLiveClock("liveClockBadge", tz, () => renderPlan());
  registerPageCleanup(stopClock);

  bindDateNavigation({
    getCurrentDate: () => selectedDate,
    getTimezone: () => tz,
    onSelectDate: (nextDate) => {
      selectedDate = nextDate;
      const url = new URL(window.location.href);
      url.searchParams.set("date", selectedDate);
      window.history.replaceState({ ...(window.history.state || {}), url: url.href }, "", url);
      renderPlan();
    }
  });

  const searchForm = document.getElementById("searchForm");
  const clearSearchBtn = document.getElementById("clearSearchBtn");
  if (searchForm) {
    searchForm.addEventListener("submit", (e) => {
      e.preventDefault();
      runSearch(user);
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
      try {
        await updatePlanNotes(selectedDate, { dailyGoal, dayNotes });
        if (msgEl) msgEl.textContent = "Saved!";
      } catch (err) {
        if (msgEl) msgEl.textContent = err.message;
      }
    });
  }

  await renderPlan();

  async function renderPlan() {
    const picker = document.getElementById("datePickerInput");
    if (picker) picker.value = selectedDate;

    const addBtn = document.getElementById("addActivityTopBtn");
    if (addBtn) {
      addBtn.href = `/pages/add-activity.html?date=${encodeURIComponent(selectedDate)}`;
    }

    const todayIso = formatDateInZone(new Date(), tz);
    const gridEl = document.getElementById("timetableGrid");
    if (gridEl && gridEl.children.length === 0) {
      gridEl.innerHTML = getSkeletonHtml("cards");
    }
    let planData = null;
    let offlineMode = false;

    try {
      await syncEngine.flushSyncQueue().catch(() => null);
      planData = await fetchPlanForDate(selectedDate);
      for (const act of planData.activities || []) {
        const pendingOp = (await syncEngine.getSyncSummary()).items.find(
          (i) => i.recordUuid === act.activityUuid
        );
        if (!pendingOp) {
          await localDb.saveActivity({ ...act, syncState: "SYNCED" });
        }
      }
    } catch {
      offlineMode = true;
    }

    const localActivities = await localDb.getActivitiesByDate(selectedDate, user.userId);
    const mergedActivities = mergeActivities(planData?.activities || [], localActivities);
    const slots = planData?.hourlySlots || buildFallbackHourlySlots(selectedDate, tz);

    document.getElementById("selectedDateHeading").textContent = formatReadableDate(selectedDate);
    document.getElementById("selectedDateIso").textContent = selectedDate;

    const dayTypeBadge = document.getElementById("dayTypeBadge");
    if (selectedDate === todayIso) {
      dayTypeBadge.textContent = "Today";
      dayTypeBadge.className = "badge badge-info";
    } else if (selectedDate < todayIso) {
      dayTypeBadge.textContent = "Historical Record";
      dayTypeBadge.className = "badge badge-warning";
    } else {
      dayTypeBadge.textContent = "Upcoming Plan";
      dayTypeBadge.className = "badge badge-success";
    }

    document.getElementById("offlineNotice")?.classList.toggle("hidden", !offlineMode);
    const goalInput = document.getElementById("dailyGoalInput");
    const notesInput = document.getElementById("dayNotesInput");
    if (goalInput) goalInput.value = planData?.dailyGoal || "";
    if (notesInput) notesInput.value = planData?.dayNotes || "";
    const msgEl = document.getElementById("planNotesSavedMsg");
    if (msgEl) msgEl.textContent = "";

    await renderConflictsPanel(renderPlan);
    renderPlannerDayStrip(slots, mergedActivities);
    renderTimetableGrid(slots, mergedActivities, selectedDate, renderPlan);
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

function mergeActivities(serverActivities, localActivities) {
  const byUuid = new Map();
  for (const act of serverActivities) {
    byUuid.set(act.activityUuid, act);
  }
  for (const localAct of localActivities) {
    if (localAct.deletedAt) {
      byUuid.delete(localAct.activityUuid);
    } else if (!byUuid.has(localAct.activityUuid) || localAct.syncState !== "SYNCED") {
      byUuid.set(localAct.activityUuid, localAct);
    }
  }
  return Array.from(byUuid.values()).sort((a, b) =>
    (a.startTime || "").localeCompare(b.startTime || "")
  );
}

function renderTimetableGrid(slots, activities, selectedDate, onRefresh) {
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
      if (act.activityId != null && navigator.onLine) {
        const updated = await updateActivityStatus(act.activityId, {
          status: "COMPLETED",
          completionPercentage: 100,
          remarks: act.remarks || null,
          version: act.version
        });
        await localDb.saveActivity({ ...updated, syncState: "SYNCED" });
      } else {
        await syncEngine.saveActivityOfflineFirst(
          { ...act, status: "COMPLETED", completionPercentage: 100 },
          { isEdit: true, userId: act.userId }
        );
      }
      if (onRefresh) await onRefresh();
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

  let items = [];
  try {
    const page = await searchActivities({ q, from, to, page: 0, size: 30 });
    items = page.content || [];
  } catch {
    items = await localDb.searchLocalActivities(q, from, to, user.userId);
  }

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
