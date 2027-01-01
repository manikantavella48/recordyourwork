import { downloadReportExport, fetchReport } from "../services/reports-api.js";
import { formatDateInZone } from "./calendar.js";
import { initAppShell } from "./navigation.js";
import { getSkeletonHtml } from "./router.js";
import { escapeHtml } from "./validation.js";

export async function initReportsPage() {
  const user = await initAppShell("reports");
  if (!user) return;

  const tz = user.timezone || "Asia/Kolkata";
  const periodEl = document.getElementById("reportPeriod");
  const dateEl = document.getElementById("reportAnchorDate");
  const alertEl = document.getElementById("reportAlert");
  dateEl.value = formatDateInZone(new Date(), tz);

  async function loadReport() {
    alertEl.classList.add("hidden");
    const catBox = document.getElementById("categoryChartBox");
    if (catBox && catBox.children.length === 0) {
      catBox.innerHTML = getSkeletonHtml("list");
    }
    try {
      const report = await fetchReport(periodEl.value, dateEl.value);
      renderReport(report);
    } catch (err) {
      alertEl.textContent = err.message;
      alertEl.className = "alert alert-error";
    }
  }

  document.getElementById("loadReportBtn").addEventListener("click", loadReport);
  periodEl.addEventListener("change", loadReport);

  document.querySelectorAll("[data-export-format]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      const fmt = btn.getAttribute("data-export-format");
      try {
        await downloadReportExport(periodEl.value, dateEl.value, fmt);
      } catch (err) {
        alertEl.textContent = err.message;
        alertEl.className = "alert alert-error";
      }
    });
  });

  await loadReport();
}

function renderReport(r) {
  document.getElementById("reportHeading").textContent = `${r.periodLabel} (${r.startDate} to ${r.endDate})`;
  document.getElementById("repPlannedHours").textContent = `${r.plannedHours.toFixed(2)}h`;
  document.getElementById("repCompletedHours").textContent = `${r.completedHours.toFixed(2)}h`;
  document.getElementById("repProductiveHours").textContent = `${r.actualProductiveHours.toFixed(2)}h`;
  document.getElementById("repCompletionPct").textContent = `${r.overallCompletionPercentage.toFixed(1)}%`;

  document.getElementById("repStatusBreakdown").innerHTML = `
    <span class="badge badge-success">Completed: ${r.completedCount} (${r.completedHours.toFixed(2)}h)</span>
    <span class="badge badge-warning">Partial: ${r.partiallyCompletedCount} (${r.partiallyCompletedHours.toFixed(2)}h)</span>
    <span class="badge badge-info">Pending: ${r.pendingCount} (${r.pendingHours.toFixed(2)}h)</span>
    <span class="badge badge-danger">Skipped: ${r.skippedCount} (${r.skippedHours.toFixed(2)}h)</span>
  `;

  const cmp = r.previousPeriodComparison;
  document.getElementById("repComparisonBox").innerHTML = cmp
    ? `Compared to <strong>${escapeHtml(cmp.previousLabel)}</strong> (${cmp.previousStartDate} to ${cmp.previousEndDate}):
       Completion <strong>${cmp.completionDeltaPercentage >= 0 ? "+" : ""}${cmp.completionDeltaPercentage.toFixed(1)}%</strong>
       · Completed hours <strong>${cmp.completedHoursDelta >= 0 ? "+" : ""}${cmp.completedHoursDelta.toFixed(2)}h</strong>`
    : "";

  const catEl = document.getElementById("categoryChartBox");
  const maxCatHours = Math.max(1, ...(r.categoryBreakdown || []).map((c) => c.plannedHours));
  catEl.innerHTML =
    r.categoryBreakdown && r.categoryBreakdown.length > 0
      ? r.categoryBreakdown
          .map(
            (c) => `
        <div style="margin-bottom:10px;">
          <div style="display:flex;justify-content:space-between;font-size:0.85rem;margin-bottom:4px;">
            <strong>${escapeHtml(c.categoryName)} (${c.activityCount})</strong>
            <span>Planned ${c.plannedHours.toFixed(2)}h · Productive ${c.actualProductiveHours.toFixed(2)}h (${c.completionPercentage.toFixed(0)}%)</span>
          </div>
          <div style="height:12px;background:var(--color-secondary);border-radius:6px;overflow:hidden;">
            <div style="height:100%;width:${Math.min(100, (c.plannedHours / maxCatHours) * 100)}%;background:${escapeHtml(c.colorCode || "#2459A6")};"></div>
          </div>
        </div>`
          )
          .join("")
      : `<p style="color:var(--color-muted);margin:0;">No category data in this period.</p>`;

  const trendEl = document.getElementById("trendChartBox");
  const maxTrend = Math.max(1, ...(r.trendPoints || []).map((p) => p.plannedHours));
  trendEl.innerHTML = (r.trendPoints || [])
    .map(
      (p) => `
      <div style="display:grid;grid-template-columns:110px 1fr 110px;align-items:center;gap:10px;margin-bottom:8px;font-size:0.82rem;">
        <span>${escapeHtml(p.label)}</span>
        <div style="height:10px;background:var(--color-secondary);border-radius:5px;overflow:hidden;">
          <div style="height:100%;width:${Math.min(100, (p.actualProductiveHours / maxTrend) * 100)}%;background:var(--color-success);"></div>
        </div>
        <span style="text-align:right;">${p.actualProductiveHours.toFixed(1)}h / ${p.plannedHours.toFixed(1)}h</span>
      </div>`
    )
    .join("");
}
