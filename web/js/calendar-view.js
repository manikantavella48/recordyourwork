import { fetchMonthCalendar, fetchWeekCalendar } from "../services/calendar-api.js";
import { formatDateInZone, shiftIsoDate } from "./calendar.js";
import { initAppShell } from "./navigation.js";
import { getSkeletonHtml } from "./router.js";
import { escapeHtml } from "./validation.js";

export async function initCalendarPage() {
  const user = await initAppShell("calendar");
  if (!user) return;

  const tz = user.timezone || "Asia/Kolkata";
  let viewType = "MONTH";
  let anchorDate = formatDateInZone(new Date(), tz);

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
    render();
  });

  btnMonth.addEventListener("click", () => {
    viewType = "MONTH";
    btnMonth.className = "btn btn-primary btn-sm";
    btnWeek.className = "btn btn-ghost btn-sm";
    render();
  });

  btnPrev.addEventListener("click", () => {
    anchorDate = viewType === "WEEK" ? shiftIsoDate(anchorDate, -7) : shiftMonth(anchorDate, -1);
    render();
  });

  btnNext.addEventListener("click", () => {
    anchorDate = viewType === "WEEK" ? shiftIsoDate(anchorDate, 7) : shiftMonth(anchorDate, 1);
    render();
  });

  btnToday.addEventListener("click", () => {
    anchorDate = formatDateInZone(new Date(), tz);
    render();
  });

  async function render() {
    alertEl.classList.add("hidden");
    if (gridEl && gridEl.children.length === 0) {
      gridEl.innerHTML = getSkeletonHtml("cards");
    }
    try {
      let data;
      if (viewType === "WEEK") {
        data = await fetchWeekCalendar(anchorDate);
        titleEl.textContent = `Week (${data.startDate} to ${data.endDate})`;
      } else {
        const [y, m] = anchorDate.split("-").map(Number);
        data = await fetchMonthCalendar(y, m);
        titleEl.textContent = new Intl.DateTimeFormat("en-US", { month: "long", year: "numeric", timeZone: "UTC" })
          .format(new Date(Date.UTC(y, m - 1, 1)));
      }

      gridEl.innerHTML = data.days
        .map(
          (d, idx) => `
        <a href="/pages/daily-planner.html?date=${encodeURIComponent(d.date)}"
           class="calendar-day-card ${d.today ? "is-today" : ""} ${d.totalActivities > 0 ? "has-events" : ""} ${!(d.inCurrentMonth || viewType === "WEEK") ? "outside-month" : ""}"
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
    } catch (err) {
      alertEl.textContent = err.message;
      alertEl.className = "alert alert-error";
    }
  }

  await render();
}

function shiftMonth(isoDate, deltaMonths) {
  const [y, m] = isoDate.split("-").map(Number);
  const dt = new Date(Date.UTC(y, m - 1 + deltaMonths, 1));
  return dt.toISOString().slice(0, 10);
}
