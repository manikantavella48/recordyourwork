import { downloadReportExport, fetchReport } from "../services/reports-api.js";
import { localDb } from "../storage/local-db.js";
import { formatDateInZone } from "./calendar.js";
import { initAppShell } from "./navigation.js";
import { buildLocalReport } from "./offline-analytics.js";
import { registerPageCleanup } from "./router.js";
import { escapeHtml } from "./validation.js";

const PALETTE = ["#2563EB", "#10B981", "#8B5CF6", "#F59E0B", "#0EA5E9", "#EC4899", "#14B8A6", "#6366F1"];

export async function initReportsPage() {
  const user = await initAppShell("reports");
  if (!user) return;

  const tz = user.timezone || "Asia/Kolkata";
  const periodEl = document.getElementById("reportPeriod");
  const dateEl = document.getElementById("reportAnchorDate");
  const alertEl = document.getElementById("reportAlert");
  dateEl.value = formatDateInZone(new Date(), tz);
  let reportSeq = 0;

  async function renderLocalReport() {
    const period = periodEl.value;
    const anchor = dateEl.value;
    const cacheKey = `report:${user.userId}:${period}:${anchor}`;
    const [allActivities, categories, cached] = await Promise.all([
      localDb.getAllActivities(user.userId),
      localDb.getCategories(),
      localDb.getCache(cacheKey)
    ]);
    const hasDirty = allActivities.some((a) => a.syncState && a.syncState !== "SYNCED");
    if (cached && !hasDirty && allActivities.length === 0) {
      renderReport(cached);
    } else if (allActivities.length > 0 || !cached) {
      renderReport(buildLocalReport(allActivities, categories, period, anchor, tz));
    } else {
      renderReport(cached);
    }
  }

  async function loadReport() {
    const seq = ++reportSeq;
    const period = periodEl.value;
    const anchor = dateEl.value;
    alertEl.classList.add("hidden");

    // 1. Instant local-first render
    await renderLocalReport();

    if (!navigator.onLine) {
      return;
    }

    // 2. Background refresh from server
    void (async () => {
      try {
        const report = await fetchReport(period, anchor);
        await localDb.setCache(`report:${user.userId}:${period}:${anchor}`, report);
        if (seq !== reportSeq || period !== periodEl.value || anchor !== dateEl.value) return;
        renderReport(report);
      } catch {
        // Keep local report rendered silently
      }
    })();
  }

  const onSyncUpdated = () => {
    void renderLocalReport();
  };
  window.addEventListener("ryw:data-synced", onSyncUpdated);
  registerPageCleanup(() => window.removeEventListener("ryw:data-synced", onSyncUpdated));

  document.getElementById("loadReportBtn").addEventListener("click", () => void loadReport());
  periodEl.addEventListener("change", () => void loadReport());

  document.querySelectorAll("[data-export-format]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      if (!navigator.onLine) {
        alertEl.textContent = "PDF, Excel, and CSV exports require an internet connection.";
        alertEl.className = "alert alert-warning";
        return;
      }
      const fmt = btn.getAttribute("data-export-format");
      const original = btn.textContent;
      btn.disabled = true;
      btn.textContent = "Exporting...";
      try {
        await downloadReportExport(periodEl.value, dateEl.value, fmt);
      } catch (err) {
        alertEl.textContent = err.message;
        alertEl.className = "alert alert-error";
      } finally {
        btn.disabled = false;
        btn.textContent = original;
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

  renderStatusBar(r);

  const cmp = r.previousPeriodComparison;
  document.getElementById("repComparisonBox").innerHTML = cmp
    ? `Compared to <strong>${escapeHtml(cmp.previousLabel)}</strong> (${cmp.previousStartDate} to ${cmp.previousEndDate}):
       Completion <strong>${cmp.completionDeltaPercentage >= 0 ? "+" : ""}${cmp.completionDeltaPercentage.toFixed(1)}%</strong>
       · Completed hours <strong>${cmp.completedHoursDelta >= 0 ? "+" : ""}${cmp.completedHoursDelta.toFixed(2)}h</strong>`
    : "";

  renderCategoryPieAndBreakdown(r);
  renderTrendGraph(r);
}

function renderStatusBar(r) {
  const bar = document.getElementById("repStatusBar");
  if (!bar) return;
  const total = r.completedCount + r.partiallyCompletedCount + r.pendingCount + r.skippedCount;
  if (total <= 0) {
    bar.innerHTML = `<div class="status-bar-empty">No activities recorded for this period yet.</div>`;
    return;
  }
  const segs = [
    { label: "Completed", count: r.completedCount, color: "#10B981" },
    { label: "Partial", count: r.partiallyCompletedCount, color: "#F59E0B" },
    { label: "Pending", count: r.pendingCount, color: "#3B82F6" },
    { label: "Skipped", count: r.skippedCount, color: "#EF4444" }
  ].filter((s) => s.count > 0);

  bar.innerHTML = segs
    .map((s) => {
      const pct = (s.count / total) * 100;
      return `<div class="status-bar-seg" style="width:${pct.toFixed(2)}%;background:${s.color};" title="${s.label}: ${s.count} (${pct.toFixed(0)}%)"></div>`;
    })
    .join("");
}

function renderCategoryPieAndBreakdown(r) {
  const catEl = document.getElementById("categoryChartBox");
  const categories = (r.categoryBreakdown || []).filter((c) => c.plannedHours > 0 || c.activityCount > 0);
  if (categories.length === 0) {
    catEl.innerHTML = `<p style="color:var(--color-muted);margin:0;">No category data in this period.</p>`;
    return;
  }

  const totalHours = Math.max(0.01, categories.reduce((acc, c) => acc + c.plannedHours, 0));
  const maxCatHours = Math.max(0.01, ...categories.map((c) => c.plannedHours));
  const cx = 110;
  const cy = 110;
  const radius = 84;
  const circumference = 2 * Math.PI * radius;

  let offset = 0;
  const slices = categories
    .map((c, idx) => {
      const share = c.plannedHours / totalHours;
      const segLen = Math.max(2, share * circumference);
      const color = c.colorCode || PALETTE[idx % PALETTE.length];
      const circle = `<circle cx="${cx}" cy="${cy}" r="${radius}" fill="none" stroke="${escapeHtml(color)}" stroke-width="28" stroke-dasharray="${segLen.toFixed(2)} ${(circumference - segLen).toFixed(2)}" stroke-dashoffset="${(-offset).toFixed(2)}"><title>${escapeHtml(c.categoryName)}: ${c.plannedHours.toFixed(2)}h (${(share * 100).toFixed(1)}%)</title></circle>`;
      offset += segLen;
      return circle;
    })
    .join("");

  const svgPie = `
    <div class="report-pie-wrap">
      <div class="report-pie-svg-box">
        <svg viewBox="0 0 220 220" class="report-pie-svg" role="img" aria-label="Category time allocation pie chart">
          <circle cx="${cx}" cy="${cy}" r="${radius}" fill="none" stroke="var(--color-border)" stroke-width="28" opacity="0.35" />
          <g transform="rotate(-90 ${cx} ${cy})">${slices}</g>
        </svg>
        <div class="report-pie-center">
          <strong>${r.plannedHours.toFixed(1)}h</strong>
          <span>${r.overallCompletionPercentage.toFixed(0)}% Done</span>
        </div>
      </div>
      <div class="report-cat-list">
        ${categories
          .map((c, idx) => {
            const color = c.colorCode || PALETTE[idx % PALETTE.length];
            const sharePct = (c.plannedHours / totalHours) * 100;
            return `
              <div class="report-cat-row">
                <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;font-size:0.84rem;margin-bottom:4px;">
                  <span style="display:inline-flex;align-items:center;gap:7px;">
                    <i style="width:10px;height:10px;border-radius:3px;background:${escapeHtml(color)};display:inline-block;"></i>
                    <strong>${escapeHtml(c.categoryName)}</strong>
                    <span style="color:var(--color-muted);">(${c.activityCount})</span>
                  </span>
                  <span><strong>${sharePct.toFixed(0)}%</strong> · ${c.actualProductiveHours.toFixed(1)}h/${c.plannedHours.toFixed(1)}h</span>
                </div>
                <div style="height:8px;background:var(--color-secondary);border-radius:999px;overflow:hidden;">
                  <div style="height:100%;width:${Math.min(100, (c.plannedHours / maxCatHours) * 100).toFixed(1)}%;background:${escapeHtml(color)};border-radius:999px;"></div>
                </div>
              </div>`;
          })
          .join("")}
      </div>
    </div>
  `;
  catEl.innerHTML = svgPie;
}

function renderTrendGraph(r) {
  const trendEl = document.getElementById("trendChartBox");
  const allPoints = r.trendPoints || [];
  if (allPoints.length === 0) {
    trendEl.innerHTML = `<p style="color:var(--color-muted);margin:0;">No trend points available in this period.</p>`;
    return;
  }

  const points = allPoints.length > 16 ? sampleTrendPoints(allPoints, 16) : allPoints;
  const maxVal = Math.max(1, ...points.flatMap((p) => [p.plannedHours, p.actualProductiveHours]));
  const width = 620;
  const height = 240;
  const padLeft = 44;
  const padRight = 18;
  const padTop = 18;
  const padBottom = 42;
  const plotW = width - padLeft - padRight;
  const plotH = height - padTop - padBottom;

  const gridLines = [0, 0.25, 0.5, 0.75, 1]
    .map((ratio) => {
      const y = padTop + plotH * (1 - ratio);
      const val = (maxVal * ratio).toFixed(1);
      return `
        <line x1="${padLeft}" y1="${y.toFixed(1)}" x2="${width - padRight}" y2="${y.toFixed(1)}" stroke="var(--color-border)" stroke-dasharray="4 4" stroke-width="1" />
        <text x="${padLeft - 6}" y="${(y + 4).toFixed(1)}" text-anchor="end" fill="var(--color-muted)" font-size="10">${val}h</text>
      `;
    })
    .join("");

  const groupW = plotW / points.length;
  const barW = Math.max(6, Math.min(20, groupW * 0.34));
  const lineCoords = [];

  const bars = points
    .map((p, idx) => {
      const cx = padLeft + groupW * (idx + 0.5);
      const hPlan = (p.plannedHours / maxVal) * plotH;
      const hProd = (p.actualProductiveHours / maxVal) * plotH;
      const yPlan = padTop + plotH - hPlan;
      const yProd = padTop + plotH - hProd;
      lineCoords.push(`${cx.toFixed(1)},${yProd.toFixed(1)}`);

      const shortLabel = p.label.length > 7 ? p.label.slice(-5) : p.label;
      return `
        <g>
          <rect x="${(cx - barW - 1.5).toFixed(1)}" y="${yPlan.toFixed(1)}" width="${barW.toFixed(1)}" height="${Math.max(0, hPlan).toFixed(1)}" rx="4" fill="url(#rywTrendPlanned)">
            <title>${escapeHtml(p.label)} Planned: ${p.plannedHours.toFixed(2)}h</title>
          </rect>
          <rect x="${(cx + 1.5).toFixed(1)}" y="${yProd.toFixed(1)}" width="${barW.toFixed(1)}" height="${Math.max(0, hProd).toFixed(1)}" rx="4" fill="url(#rywTrendProd)">
            <title>${escapeHtml(p.label)} Productive: ${p.actualProductiveHours.toFixed(2)}h (${p.completionPercentage.toFixed(0)}%)</title>
          </rect>
          <text x="${cx.toFixed(1)}" y="${height - 18}" text-anchor="middle" fill="var(--color-muted)" font-size="10">${escapeHtml(shortLabel)}</text>
        </g>
      `;
    })
    .join("");

  const dots = lineCoords
    .map((pt) => {
      const [x, y] = pt.split(",");
      return `<circle cx="${x}" cy="${y}" r="3.5" fill="#10B981" stroke="#FFFFFF" stroke-width="1.5" />`;
    })
    .join("");

  trendEl.innerHTML = `
    <svg viewBox="0 0 ${width} ${height}" class="report-trend-svg" role="img" aria-label="Planned vs productive hours trend graph">
      <defs>
        <linearGradient id="rywTrendPlanned" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stop-color="#60A5FA" />
          <stop offset="100%" stop-color="#4F46E5" />
        </linearGradient>
        <linearGradient id="rywTrendProd" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stop-color="#34D399" />
          <stop offset="100%" stop-color="#059669" />
        </linearGradient>
      </defs>
      ${gridLines}
      ${bars}
      ${lineCoords.length > 1 ? `<polyline fill="none" stroke="#10B981" stroke-width="2" stroke-opacity="0.7" points="${lineCoords.join(" ")}" />` : ""}
      ${dots}
    </svg>
  `;
}

function sampleTrendPoints(points, maxBuckets) {
  const step = Math.ceil(points.length / maxBuckets);
  const out = [];
  for (let i = 0; i < points.length; i += step) {
    const chunk = points.slice(i, i + step);
    const plannedHours = chunk.reduce((s, x) => s + x.plannedHours, 0);
    const completedHours = chunk.reduce((s, x) => s + x.completedHours, 0);
    const actualProductiveHours = chunk.reduce((s, x) => s + x.actualProductiveHours, 0);
    const pct = plannedHours > 0 ? Math.min(100, (actualProductiveHours / plannedHours) * 100) : 0;
    out.push({
      label: chunk.length === 1 ? chunk[0].label : `${chunk[0].label.slice(-2)}-${chunk[chunk.length - 1].label.slice(-2)}`,
      plannedHours,
      completedHours,
      actualProductiveHours,
      completionPercentage: pct
    });
  }
  return out;
}
