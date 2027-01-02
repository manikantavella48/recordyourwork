import { escapeHtml } from "./validation.js";

export function renderComparisonBars(container, rows, emptyText = "No comparison data available.") {
  if (!container) return;
  if (!rows || rows.length === 0) {
    container.innerHTML = `<p style="color:var(--color-muted);margin:0;">${escapeHtml(emptyText)}</p>`;
    return;
  }
  const maxHours = Math.max(0.5, ...rows.map((r) => Math.max(r.plannedHours || 0, r.actualHours || 0)));
  container.innerHTML = rows
    .slice(0, 12)
    .map((r) => {
      const actualPct = Math.min(100, ((r.actualHours || 0) / maxHours) * 100);
      return `
      <div class="erp-bar-row">
        <strong title="${escapeHtml(r.title || r.label)}" style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${escapeHtml(r.label)}</strong>
        <div class="erp-bar-track" title="Actual ${Number(r.actualHours || 0).toFixed(2)}h / Planned ${Number(r.plannedHours || 0).toFixed(2)}h">
          <div class="erp-bar-fill" style="width:${actualPct.toFixed(1)}%;"></div>
        </div>
        <span style="text-align:right;font-size:0.78rem;color:var(--color-muted);">
          <strong>${Number(r.actualHours || 0).toFixed(1)}h</strong> / ${Number(r.plannedHours || 0).toFixed(1)}h
        </span>
      </div>`;
    })
    .join("");
}

export function renderWorkHourTrendSvg(container, allPoints, emptyText = "No work-hour trend data.") {
  if (!container) return;
  if (!allPoints || allPoints.length === 0) {
    container.innerHTML = `<p style="color:var(--color-muted);margin:0;">${escapeHtml(emptyText)}</p>`;
    return;
  }

  const points = allPoints.length > 16 ? samplePoints(allPoints, 16) : allPoints;
  const maxVal = Math.max(1, ...points.flatMap((p) => [p.plannedHours || 0, p.actualProductiveHours || 0]));
  const width = 600;
  const height = 220;
  const padLeft = 42;
  const padRight = 16;
  const padTop = 16;
  const padBottom = 38;
  const plotW = width - padLeft - padRight;
  const plotH = height - padTop - padBottom;

  const gridLines = [0, 0.25, 0.5, 0.75, 1]
    .map((ratio) => {
      const y = padTop + plotH * (1 - ratio);
      return `
        <line x1="${padLeft}" y1="${y.toFixed(1)}" x2="${width - padRight}" y2="${y.toFixed(1)}" stroke="var(--color-border)" stroke-dasharray="4 4" stroke-width="1" />
        <text x="${padLeft - 6}" y="${(y + 4).toFixed(1)}" text-anchor="end" fill="var(--color-muted)" font-size="10">${(maxVal * ratio).toFixed(1)}h</text>
      `;
    })
    .join("");

  const groupW = plotW / points.length;
  const barW = Math.max(6, Math.min(18, groupW * 0.34));
  const bars = points
    .map((p, idx) => {
      const cx = padLeft + groupW * (idx + 0.5);
      const hPlan = ((p.plannedHours || 0) / maxVal) * plotH;
      const hAct = ((p.actualProductiveHours || 0) / maxVal) * plotH;
      const shortLabel = p.label.length > 7 ? p.label.slice(-5) : p.label;
      return `
        <g>
          <rect x="${(cx - barW - 1.5).toFixed(1)}" y="${(padTop + plotH - hPlan).toFixed(1)}" width="${barW.toFixed(1)}" height="${Math.max(0, hPlan).toFixed(1)}" rx="3" fill="#60A5FA">
            <title>${escapeHtml(p.label)} Planned: ${Number(p.plannedHours || 0).toFixed(2)}h</title>
          </rect>
          <rect x="${(cx + 1.5).toFixed(1)}" y="${(padTop + plotH - hAct).toFixed(1)}" width="${barW.toFixed(1)}" height="${Math.max(0, hAct).toFixed(1)}" rx="3" fill="#10B981">
            <title>${escapeHtml(p.label)} Actual: ${Number(p.actualProductiveHours || 0).toFixed(2)}h</title>
          </rect>
          <text x="${cx.toFixed(1)}" y="${height - 14}" text-anchor="middle" fill="var(--color-muted)" font-size="10">${escapeHtml(shortLabel)}</text>
        </g>
      `;
    })
    .join("");

  container.innerHTML = `
    <svg viewBox="0 0 ${width} ${height}" class="report-trend-svg" role="img" aria-label="Planned vs actual work-hour trend">
      ${gridLines}
      ${bars}
    </svg>
  `;
}

function samplePoints(points, maxBuckets) {
  const step = Math.ceil(points.length / maxBuckets);
  const out = [];
  for (let i = 0; i < points.length; i += step) {
    const chunk = points.slice(i, i + step);
    out.push({
      label: chunk.length === 1 ? chunk[0].label : `${chunk[0].label.slice(-2)}-${chunk[chunk.length - 1].label.slice(-2)}`,
      plannedHours: chunk.reduce((s, x) => s + (x.plannedHours || 0), 0),
      actualProductiveHours: chunk.reduce((s, x) => s + (x.actualProductiveHours || 0), 0)
    });
  }
  return out;
}
