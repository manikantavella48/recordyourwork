import { fetchMonthCalendar, fetchWeekCalendar } from "../services/calendar-api.js";
import { localDb } from "../storage/local-db.js";
import { formatDateInZone, shiftIsoDate } from "./calendar.js";
import { initAppShell } from "./navigation.js";
import { buildLocalCalendarData } from "./offline-analytics.js";
import { registerPageCleanup } from "./router.js";
import { escapeHtml } from "./validation.js";

export async function initCalendarPage() {
  const user = await initAppShell("calendar");
  if (!user) return;

  const tz = user.timezone || "Asia/Kolkata";
  let viewType = "MONTH";
  let anchorDate = formatDateInZone(new Date(), tz);
  let renderSeq = 0;

  const btnWeek = document.getElementById("viewWeekBtn");
  const btnMonth = document.getElementById("viewMonthBtn");
  const btnPrev = document.getElementById("calPrevBtn");
  const btnToday = document.getElementById("calTodayBtn");
  const btnNext = document.getElementById("calNextBtn");
  const titleEl = document.getElementById("calendarTitle");
  const gridEl = document.getElementById("calendarGrid");
  const alertEl = document.getElementById("calendarAlert");

  btnWeek.addEventListener("click", () => {
    viewType = "WEEK";
    btnWeek.className = "btn btn-primary btn-sm";
    btnMonth.className = "btn btn-ghost btn-sm";
    void render();
  });

  btnMonth.addEventListener("click", () => {
    viewType = "MONTH";
    btnMonth.className = "btn btn-primary btn-sm";
    btnWeek.className = "btn btn-ghost btn-sm";
    void render();
  });

  btnPrev.addEventListener("click", () => {
    anchorDate = viewType === "WEEK" ? shiftIsoDate(anchorDate, -7) : shiftMonth(anchorDate, -1);
    void render();
  });

  btnNext.addEventListener("click", () => {
    anchorDate = viewType === "WEEK" ? shiftIsoDate(anchorDate, 7) : shiftMonth(anchorDate, 1);
    void render();
  });

  btnToday.addEventListener("click", () => {
    anchorDate = formatDateInZone(new Date(), tz);
    void render();
  });

  function cacheKeyFor(vt, anchor) {
    if (vt === "WEEK") {
      return `calendar:${user.userId}:WEEK:${anchor}`;
    }
    const [y, m] = anchor.split("-");
    return `calendar:${user.userId}:MONTH:${y}-${m}`;
  }

  function formatHeading(vt, data, anchor) {
    if (vt === "WEEK") {
      return `Week (${data.startDate} to ${data.endDate})`;
    }
    const [y, m] = anchor.split("-").map(Number);
    return new Intl.DateTimeFormat("en-US", { month: "long", year: "numeric", timeZone: "UTC" })
      .format(new Date(Date.UTC(y, m - 1, 1)));
  }

  function paintCalendar(data, vt, anchor) {
    titleEl.textContent = formatHeading(vt, data, anchor);
    gridEl.innerHTML = data.days
      .map(
        (d, idx) => `
      <a href="/pages/daily-planner.html?date=${encodeURIComponent(d.date)}"
         class="calendar-day-card ${d.today ? "is-today" : ""} ${d.totalActivities > 0 ? "has-events" : ""} ${!(d.inCurrentMonth || vt === "WEEK") ? "outside-month" : ""}"
         data-cal-tone="${idx % 6}">
        <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:6px;gap:6px;">
          <strong style="font-size:0.9rem;">${escapeHtml(d.dayOfWeek)} ${escapeHtml(d.date.slice(8))}</strong>
          ${d.today ? `<span class="badge badge-info">Today</span>` : ""}
        </div>
        <div style="font-size:0.8rem;color:var(--color-muted);">
          ${d.totalActivities} activities
        </div>
        <div style="font-size:0.78rem;margin-top:4px;color:${d.completedCount > 0 ? "var(--color-success)" : "var(--color-muted)"};font-weight:${d.completedCount > 0 ? "600" : "500"};">
          ${d.completedCount} completed · ${Math.round(d.completionPercentage)}%
        </div>
      </a>`
      )
      .join("");
  }

  async function renderLocal(vt, anchor) {
    const [allActivities, cached] = await Promise.all([
      localDb.getAllActivities(user.userId),
      localDb.getCache(cacheKeyFor(vt, anchor))
    ]);
    const localComputed = buildLocalCalendarData(allActivities, vt, anchor, tz);
    // Prefer localComputed whenever we have local activities or offline edits; supplement missing days from cached server response
    if (cached && allActivities.length === 0) {
      paintCalendar(cached, vt, anchor);
    } else {
      paintCalendar(localComputed, vt, anchor);
    }
  }

  async function render() {
    const seq = ++renderSeq;
    const vt = viewType;
    const anchor = anchorDate;
    alertEl.classList.add("hidden");

    // 1. Instant local-first render
    await renderLocal(vt, anchor);

    if (!navigator.onLine) {
      return;
    }

    // 2. Smooth background refresh
    void (async () => {
      try {
        let data;
        if (vt === "WEEK") {
          data = await fetchWeekCalendar(anchor);
        } else {
          const [y, m] = anchor.split("-").map(Number);
          data = await fetchMonthCalendar(y, m);
        }
        await localDb.setCache(cacheKeyFor(vt, anchor), data);
        if (seq !== renderSeq || vt !== viewType || anchor !== anchorDate) return;

        // If user has unsynced local changes, merge via localComputed for affected days
        const allLocal = await localDb.getAllActivities(user.userId);
        const hasDirty = allLocal.some((a) => a.syncState && a.syncState !== "SYNCED");
        if (hasDirty) {
          const localComputed = buildLocalCalendarData(allLocal, vt, anchor, tz);
          const dirtyDates = new Set(allLocal.filter((a) => a.syncState !== "SYNCED").map((a) => a.activityDate));
          const mergedDays = data.days.map((serverDay) => {
            if (!dirtyDates.has(serverDay.date)) return serverDay;
            return localComputed.days.find((ld) => ld.date === serverDay.date) || serverDay;
          });
          paintCalendar({ ...data, days: mergedDays }, vt, anchor);
        } else {
          paintCalendar(data, vt, anchor);
        }
      } catch {
        // Keep local calendar visible silently
      }
    })();
  }

  const onSyncUpdated = () => {
    void renderLocal(viewType, anchorDate);
  };
  window.addEventListener("ryw:data-synced", onSyncUpdated);
  registerPageCleanup(() => window.removeEventListener("ryw:data-synced", onSyncUpdated));

  await render();
}

function shiftMonth(isoDate, deltaMonths) {
  const [y, m] = isoDate.split("-").map(Number);
  const dt = new Date(Date.UTC(y, m - 1 + deltaMonths, 1));
  return dt.toISOString().slice(0, 10);
}
