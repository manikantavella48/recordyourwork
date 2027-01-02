import { fetchTodayPlan } from "../services/planner-api.js";
import { fetchMyWorkHours } from "../services/reports-api.js";
import { localDb } from "../storage/local-db.js";
import { syncEngine } from "../storage/sync-queue.js";
import { formatStatusBadge } from "./activity-status.js";
import { formatDateInZone, getCurrentHourInZone } from "./calendar.js";
import { startLiveClock } from "./clock.js";
import { renderWorkHourTrendSvg } from "./erp-charts.js";
import { initAppShell, normalizeRole } from "./navigation.js";
import { buildLocalReport, mergeActivities } from "./offline-analytics.js";
import { registerPageCleanup } from "./router.js";
import { escapeHtml } from "./validation.js";

const PROMPTS = [
  "Protect one uninterrupted deep-work block this hour.",
  "Small progress logged hourly builds unstoppable weekly momentum.",
  "Capture key insights as activity notes while they are fresh.",
  "Balance focused execution with intentional short breaks."
];

export async function initDashboardPage() {
  const user = await initAppShell("dashboard");
  if (!user) return;

  const tz = user.timezone || "Asia/Kolkata";
  const hour = getCurrentHourInZone(new Date(), tz);
  const greeting = hour < 12 ? "Good morning" : hour < 17 ? "Good afternoon" : "Good evening";
  const welcomeEl = document.getElementById("welcomeHeading");
  if (welcomeEl) {
    welcomeEl.textContent = `Welcome back, ${user.fullName}`;
  }
  const inspEl = document.getElementById("heroInspiration");
  if (inspEl) {
    inspEl.textContent = `${greeting}! ${PROMPTS[hour % PROMPTS.length]}`;
  }

  paintUserDepartmentSummary(user);
  wireQuickTemplates(tz, hour);
  initFocusSprintStudio(user, tz);

  const onSyncUpdated = () => {
    void renderLocalDashboard(user);
  };
  window.addEventListener("ryw:data-synced", onSyncUpdated);
  registerPageCleanup(() => window.removeEventListener("ryw:data-synced", onSyncUpdated));

  const stopClock = startLiveClock("liveClockBadge", tz, () => loadDashboard(user));
  registerPageCleanup(stopClock);

  await loadDashboard(user);
}

function wireQuickTemplates(tz, hour) {
  const today = formatDateInZone(new Date(), tz);
  const start = `${String(hour).padStart(2, "0")}:00`;
  const addMin = (mins) => {
    const total = Math.min(23 * 60 + 59, hour * 60 + mins);
    return `${String(Math.floor(total / 60)).padStart(2, "0")}:${String(total % 60).padStart(2, "0")}`;
  };
  const mappings = [
    ["tplDeepWork", "Deep Work", 60, "HIGH"],
    ["tplStandup", "Team Sync", 30, "MEDIUM"],
    ["tplStudy", "Study & Research", 45, "HIGH"],
    ["tplReview", "Daily Wrap-up & Notes", 30, "LOW"]
  ];
  for (const [id, title, mins, priority] of mappings) {
    const el = document.getElementById(id);
    if (el) {
      el.href = `/pages/add-activity.html?date=${encodeURIComponent(today)}&start=${encodeURIComponent(start)}&end=${encodeURIComponent(addMin(mins))}&title=${encodeURIComponent(title)}&priority=${priority}`;
    }
  }
}

async function renderLocalDashboard(user) {
  const tz = user.timezone || "Asia/Kolkata";
  const todayIso = formatDateInZone(new Date(), tz);
  const currentHour = getCurrentHourInZone(new Date(), tz);
  const [activities, allActivities, categories] = await Promise.all([
    localDb.getActivitiesByDate(todayIso, user.userId),
    localDb.getAllActivities(user.userId),
    localDb.getCategories()
  ]);

  const avg = activities.length
    ? activities.reduce((s, a) => s + Number(a.completionPercentage || 0), 0) / activities.length
    : 0;
  const summary = {
    totalActivities: activities.length,
    completedCount: activities.filter((a) => a.status === "COMPLETED").length,
    notStartedCount: activities.filter((a) => a.status === "NOT_STARTED").length,
    inProgressCount: activities.filter((a) => a.status === "IN_PROGRESS").length,
    partiallyCompletedCount: activities.filter((a) => a.status === "PARTIALLY_COMPLETED").length,
    totalPlannedMinutes: activities.reduce((acc, a) => acc + Number(a.plannedDurationMinutes || 60), 0),
    averageCompletionPercentage: avg
  };

  paintDashboard(activities, summary, todayIso, currentHour, !navigator.onLine);

  const dayRep = buildLocalReport(allActivities, categories, "DAILY", todayIso, tz);
  const weekRep = buildLocalReport(allActivities, categories, "WEEKLY", todayIso, tz);
  const monthRep = buildLocalReport(allActivities, categories, "MONTHLY", todayIso, tz);
  paintWorkHourAnalytics({
    todayActualHours: dayRep.actualProductiveHours,
    todayPlannedHours: dayRep.plannedHours,
    weeklyActualHours: weekRep.actualProductiveHours,
    weeklyPlannedHours: weekRep.plannedHours,
    monthlyActualHours: monthRep.actualProductiveHours,
    monthlyPlannedHours: monthRep.plannedHours,
    trendPoints: weekRep.trendPoints,
    activities: allActivities.slice().reverse()
  });
}

async function loadDashboard(user) {
  const tz = user.timezone || "Asia/Kolkata";
  const todayIso = formatDateInZone(new Date(), tz);
  const currentHour = getCurrentHourInZone(new Date(), tz);

  // 1. Instant local-first render from IndexedDB (never blocks on Render cold start or offline!)
  await renderLocalDashboard(user);

  if (!navigator.onLine) {
    return;
  }

  // 2. Smooth background refresh when online
  void (async () => {
    try {
      await syncEngine.flushSyncQueue().catch(() => null);
      const [plan, myHours] = await Promise.all([
        fetchTodayPlan(),
        fetchMyWorkHours({ period: "MONTHLY", date: todayIso }).catch(() => null)
      ]);
      const serverActivities = plan.activities || [];
      const queue = (await syncEngine.getSyncSummary()).items;
      const dirtyUuids = new Set(queue.map((i) => i.recordUuid));

      for (const act of serverActivities) {
        if (!dirtyUuids.has(act.activityUuid)) {
          await localDb.saveActivity({ ...act, syncState: "SYNCED" });
        }
      }

      const localActivities = await localDb.getActivitiesByDate(todayIso, user.userId);
      const merged = mergeActivities(serverActivities, localActivities);
      paintDashboard(merged, plan.summary, todayIso, currentHour, false);
      if (myHours) {
        paintWorkHourAnalytics(myHours);
      }
    } catch {
      // Keep local dashboard visible silently without blocking
      const offlineBanner = document.getElementById("offlineNotice");
      if (offlineBanner) {
        offlineBanner.classList.toggle("hidden", navigator.onLine !== false);
      }
    }
  })();
}

function paintDashboard(activities, summary, todayIso, currentHour, showOfflineBanner) {
  const pendingCount =
    (summary.notStartedCount || 0) +
    (summary.inProgressCount || 0) +
    (summary.partiallyCompletedCount || 0);

  setText("statTotalPlanned", String(summary.totalActivities || 0));
  setText("statCompleted", String(summary.completedCount || 0));
  setText("statPending", String(pendingCount));
  setText("statPlannedHours", `${((summary.totalPlannedMinutes || 0) / 60).toFixed(1)}h`);

  const pct = Math.round(summary.averageCompletionPercentage || 0);
  setText("heroCompletionPct", `${pct}%`);
  const ring = document.getElementById("heroProgressRing");
  if (ring) {
    const circumference = 157.08;
    ring.style.strokeDashoffset = String(circumference - (circumference * Math.min(100, Math.max(0, pct))) / 100);
  }

  renderDayStrip(activities, todayIso, currentHour);

  const offlineBanner = document.getElementById("offlineNotice");
  if (offlineBanner) {
    offlineBanner.classList.toggle("hidden", !showOfflineBanner);
  }

  const nowStr = `${String(currentHour).padStart(2, "0")}:00`;
  const nextStr = `${String((currentHour + 1) % 24).padStart(2, "0")}:00`;
  const currentActivities = activities.filter(
    (a) => a.startTime.slice(0, 5) < nextStr && a.endTime.slice(0, 5) > nowStr
  );
  const upcomingActivities = activities.filter((a) => a.startTime.slice(0, 5) >= nextStr);

  const currentSlotBox = document.getElementById("currentHourBox");
  if (currentSlotBox) {
    if (currentActivities.length === 0) {
      currentSlotBox.innerHTML = `<p style="color:var(--color-muted);margin:0;">No activity scheduled for the current hour (${nowStr}–${nextStr}).</p>`;
    } else {
      currentSlotBox.innerHTML = currentActivities.map(renderCompactActivity).join("");
    }
  }

  const upcomingBox = document.getElementById("upcomingList");
  if (upcomingBox) {
    if (upcomingActivities.length === 0) {
      upcomingBox.innerHTML = `<p style="color:var(--color-muted);margin:0;">No remaining scheduled activities for today.</p>`;
    } else {
      upcomingBox.innerHTML = upcomingActivities.slice(0, 6).map(renderCompactActivity).join("");
    }
  }
}

function renderDayStrip(activities, todayIso, currentHour) {
  const strip = document.getElementById("dashboardDayStrip");
  if (!strip) return;

  const cells = [];
  for (let h = 0; h < 24; h++) {
    const s = `${String(h).padStart(2, "0")}:00`;
    const e = h === 23 ? "24:00" : `${String(h + 1).padStart(2, "0")}:00`;
    const matching = activities.filter((a) => a.startTime.slice(0, 5) < e && a.endTime.slice(0, 5) > s);
    let cls = "";
    if (matching.length > 0) {
      cls = matching.every((m) => m.status === "COMPLETED") ? "completed" : "planned";
    }
    if (h === currentHour) cls += " current";

    const tooltip = matching.length > 0 ? matching.map((m) => m.title).join(", ") : "Available";
    cells.push(
      `<a class="day-strip-cell ${cls}" href="/pages/daily-planner.html?date=${encodeURIComponent(todayIso)}#hour-${h}" title="${escapeHtml(s + ": " + tooltip)}">
        <span>${String(h).padStart(2, "0")}</span>
      </a>`
    );
  }
  strip.innerHTML = cells.join("");
}

function initFocusSprintStudio(user, tz) {
  const textEl = document.getElementById("focusTimerText");
  const ringEl = document.getElementById("focusRingCircle");
  const toggleBtn = document.getElementById("focusToggleBtn");
  const resetBtn = document.getElementById("focusResetBtn");
  const logBtn = document.getElementById("focusLogBtn");
  const statusEl = document.getElementById("focusStatusMsg");
  const titleEl = document.getElementById("focusTitleInput");
  if (!textEl || !toggleBtn) return;

  let totalSeconds = 25 * 60;
  let remainingSeconds = totalSeconds;
  let timerId = null;

  registerPageCleanup(() => {
    if (timerId) {
      clearInterval(timerId);
      timerId = null;
    }
  });

  function renderTimer() {
    const m = Math.floor(remainingSeconds / 60);
    const s = remainingSeconds % 60;
    textEl.textContent = `${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`;
    if (ringEl) {
      const circ = 326.73;
      const ratio = totalSeconds > 0 ? remainingSeconds / totalSeconds : 0;
      ringEl.style.strokeDashoffset = String(circ * (1 - ratio));
    }
  }

  document.querySelectorAll("[data-focus-mins]").forEach((btn) => {
    btn.addEventListener("click", () => {
      clearInterval(timerId);
      timerId = null;
      toggleBtn.textContent = "Start";
      totalSeconds = Number(btn.getAttribute("data-focus-mins")) * 60;
      remainingSeconds = totalSeconds;
      if (statusEl) statusEl.textContent = "";
      renderTimer();
    });
  });

  toggleBtn.addEventListener("click", () => {
    if (timerId) {
      clearInterval(timerId);
      timerId = null;
      toggleBtn.textContent = "Resume";
      return;
    }
    toggleBtn.textContent = "Pause";
    timerId = setInterval(() => {
      if (remainingSeconds <= 1) {
        clearInterval(timerId);
        timerId = null;
        remainingSeconds = 0;
        toggleBtn.textContent = "Start";
        if (statusEl) statusEl.textContent = "Sprint complete! Click 'Log Completed' to record it.";
        renderTimer();
        return;
      }
      remainingSeconds--;
      renderTimer();
    }, 1000);
  });

  resetBtn.addEventListener("click", () => {
    clearInterval(timerId);
    timerId = null;
    remainingSeconds = totalSeconds;
    toggleBtn.textContent = "Start";
    if (statusEl) statusEl.textContent = "";
    renderTimer();
  });

  logBtn.addEventListener("click", async () => {
    const now = new Date();
    const today = formatDateInZone(now, tz);
    const mins = Math.max(5, Math.round(totalSeconds / 60));
    const endHour = getCurrentHourInZone(now, tz);
    const startMin = Math.max(0, endHour * 60);
    const endMin = Math.min(23 * 60 + 59, startMin + mins);
    const fmt = (t) => `${String(Math.floor(t / 60)).padStart(2, "0")}:${String(t % 60).padStart(2, "0")}`;

    try {
      await syncEngine.saveActivityOfflineFirst(
        {
          title: (titleEl?.value || "Focused Work Sprint").trim(),
          activityDate: today,
          startTime: fmt(startMin),
          endTime: fmt(endMin),
          priority: "HIGH",
          status: "COMPLETED",
          completionPercentage: 100,
          remarks: `Logged via Focus Sprint Studio (${mins} min)`
        },
        { isEdit: false, userId: user.userId, backgroundSync: true }
      );
      if (statusEl) statusEl.textContent = "Sprint logged to today's timetable!";
      await renderLocalDashboard(user);
    } catch (err) {
      if (statusEl) statusEl.textContent = err.message;
    }
  });

  renderTimer();
}

function renderCompactActivity(a) {
  const idParam = a.activityId != null ? `id=${encodeURIComponent(a.activityId)}` : `uuid=${encodeURIComponent(a.activityUuid)}`;
  return `
    <div class="activity-chip" style="margin-bottom:8px;">
      <div class="activity-chip-main">
        <a class="activity-chip-title" href="/pages/activity-details.html?${idParam}">${escapeHtml(a.title)}</a>
        <div class="activity-chip-meta">
          <span>${escapeHtml(a.startTime.slice(0, 5))} – ${escapeHtml(a.endTime.slice(0, 5))}</span>
          <span>${escapeHtml(a.priority || "MEDIUM")}</span>
          ${formatStatusBadge(a.status)}
        </div>
      </div>
      <a class="btn btn-secondary btn-sm" href="/pages/activity-details.html?${idParam}">Open</a>
    </div>
  `;
}

function paintUserDepartmentSummary(user) {
  const role = normalizeRole(user.role);
  const deptLabel = user.departmentCode
    ? `${user.departmentCode}${user.departmentName ? " — " + user.departmentName : ""}`
    : "Unassigned Department";
  setText("statDeptSummary", deptLabel);
  setText("statRoleSub", `${role}${user.designation ? " · " + user.designation : ""}${user.employeeId ? " · " + user.employeeId : ""}`);
}

function paintWorkHourAnalytics(metrics) {
  setText("statActualHours", `${Number(metrics.todayActualHours || 0).toFixed(1)}h`);
  setText("statActualSub", `Planned today: ${Number(metrics.todayPlannedHours || 0).toFixed(1)}h`);
  setText("statWeeklyHours", `${Number(metrics.weeklyActualHours || 0).toFixed(1)}h`);
  setText("statWeeklySub", `Weekly planned: ${Number(metrics.weeklyPlannedHours || 0).toFixed(1)}h`);
  setText("statMonthlyHours", `${Number(metrics.monthlyActualHours || 0).toFixed(1)}h`);
  setText("statMonthlySub", `Monthly planned: ${Number(metrics.monthlyPlannedHours || 0).toFixed(1)}h`);

  renderWorkHourTrendSvg(
    document.getElementById("facultyPersonalTrendChart"),
    metrics.trendPoints || [],
    "Log activities to build your personal progress chart."
  );

  const historyEl = document.getElementById("facultyHistoryList");
  if (historyEl) {
    const recent = (metrics.activities || []).slice(0, 8);
    if (recent.length === 0) {
      historyEl.innerHTML = `<p style="color:var(--color-muted);margin:0;">No recent activity history recorded yet.</p>`;
    } else {
      historyEl.innerHTML = recent.map(renderHistoryRow).join("");
    }
  }
}

function renderHistoryRow(a) {
  const idParam = a.activityId != null ? `id=${encodeURIComponent(a.activityId)}` : `uuid=${encodeURIComponent(a.activityUuid)}`;
  return `
    <div class="activity-chip" style="margin-bottom:8px;">
      <div class="activity-chip-main">
        <a class="activity-chip-title" href="/pages/activity-details.html?${idParam}">${escapeHtml(a.title)}</a>
        <div class="activity-chip-meta">
          <span>${escapeHtml(a.activityDate || "")} · ${escapeHtml((a.startTime || "").slice(0, 5))}–${escapeHtml((a.endTime || "").slice(0, 5))}</span>
          ${formatStatusBadge(a.status)}
        </div>
      </div>
      <a class="btn btn-secondary btn-sm" href="/pages/activity-details.html?${idParam}">View</a>
    </div>
  `;
}

function setText(id, val) {
  const el = document.getElementById(id);
  if (el) el.textContent = val;
}
