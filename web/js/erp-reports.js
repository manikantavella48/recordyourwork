import { listDepartments } from "../services/departments-api.js";
import {
  downloadScopedReportExport,
  fetchDepartmentReport,
  fetchFacultyReport,
  fetchInstitutionReport,
  fetchMyWorkHours
} from "../services/reports-api.js";
import { listManagedUsers } from "../services/users-api.js";
import { renderComparisonBars, renderWorkHourTrendSvg } from "./erp-charts.js";
import { initAppShell, normalizeRole } from "./navigation.js";
import { escapeHtml } from "./validation.js";

export async function initErpReportsPage() {
  const actor = await initAppShell("erp-reports");
  if (!actor) return;

  const actorRole = normalizeRole(actor.role);
  const params = new URLSearchParams(window.location.search);

  const scopeEl = document.getElementById("repScope");
  const deptEl = document.getElementById("repDepartment");
  const facEl = document.getElementById("repFaculty");
  const periodEl = document.getElementById("repPeriod");
  const startEl = document.getElementById("repStartDate");
  const endEl = document.getElementById("repEndDate");
  const alertEl = document.getElementById("erpReportAlert");

  let departments = [];
  let facultyList = [];

  // Configure allowed scopes for role
  const scopes = [];
  if (actorRole === "ADMIN" || actorRole === "PRINCIPAL") {
    scopes.push(["institution", "Institution-Wide"]);
    scopes.push(["department", "Department Report"]);
    scopes.push(["faculty", "Individual Faculty"]);
  } else if (actorRole === "HOD") {
    scopes.push(["department", "My Department Report"]);
    scopes.push(["faculty", "Department Faculty Member"]);
  }
  scopes.push(["my-work-hours", "My Personal Work Hours"]);

  scopeEl.innerHTML = scopes.map(([v, l]) => `<option value="${v}">${l}</option>`).join("");
  const reqScope = params.get("scope");
  if (reqScope && scopes.some(([v]) => v === reqScope)) {
    scopeEl.value = reqScope;
  }

  async function loadSelectors() {
    if (actorRole === "FACULTY") return;
    try {
      departments = await listDepartments();
      deptEl.innerHTML = departments
        .map((d) => `<option value="${d.departmentId}">${escapeHtml(d.departmentCode)} — ${escapeHtml(d.departmentName)}</option>`)
        .join("");
      if (params.get("departmentId")) {
        deptEl.value = params.get("departmentId");
      } else if (actor.departmentId) {
        deptEl.value = String(actor.departmentId);
      }

      const usersPage = await listManagedUsers({ size: 200 });
      facultyList = (usersPage.content || []).filter((u) => u.role === "FACULTY" || u.role === "HOD");
      facEl.innerHTML = facultyList
        .map((u) => `<option value="${u.userId}">${escapeHtml(u.fullName)}${u.departmentCode ? ` (${escapeHtml(u.departmentCode)})` : ""}</option>`)
        .join("");
      if (params.get("facultyId")) {
        facEl.value = params.get("facultyId");
      }
    } catch {
      // Ignore if offline
    }
  }

  function syncScopeControls() {
    const sc = scopeEl.value;
    deptEl.classList.toggle("hidden", sc !== "department");
    facEl.classList.toggle("hidden", sc !== "faculty");
  }

  async function generate() {
    alertEl.classList.add("hidden");
    const sc = scopeEl.value;
    const opts = {
      period: periodEl.value,
      startDate: startEl.value,
      endDate: endEl.value
    };

    try {
      if (sc === "institution") {
        const r = await fetchInstitutionReport(opts);
        paintReport({
          title: `Institution Work-Hour Report — ${r.periodLabel}`,
          range: `${r.startDate} to ${r.endDate} · ${r.totalDepartments} Departments · ${r.totalFaculty} Faculty`,
          planned: r.totalPlannedHours,
          actual: r.totalActualHours,
          completed: r.completedHours,
          partial: r.partiallyCompletedHours,
          pending: r.pendingHours,
          skippedCount: r.skippedCount,
          bars: (r.departmentBreakdown || []).map((d) => ({
            label: d.departmentCode,
            title: d.departmentName,
            actualHours: d.actualHours,
            plannedHours: d.plannedHours
          })),
          trends: r.trendPoints || [],
          tableHtml: renderDeptBreakdownTable(r.departmentBreakdown || [])
        });
      } else if (sc === "department") {
        const deptId = deptEl.value || actor.departmentId;
        if (!deptId) {
          throw new Error("Please select a department.");
        }
        const r = await fetchDepartmentReport(deptId, opts);
        paintReport({
          title: `${r.departmentCode} — ${r.departmentName}`,
          range: `${r.periodLabel} (${r.startDate} to ${r.endDate}) · HOD: ${r.hodName || "Unassigned"} · Today ${r.todayActualHours.toFixed(1)}h · Week ${r.weeklyActualHours.toFixed(1)}h · Month ${r.monthlyActualHours.toFixed(1)}h`,
          planned: r.totalPlannedHours,
          actual: r.totalActualHours,
          completed: r.completedHours,
          partial: r.partiallyCompletedHours,
          pending: r.pendingHours,
          skippedCount: r.skippedCount,
          bars: (r.facultyBreakdown || []).map((f) => ({
            label: f.fullName,
            title: f.fullName,
            actualHours: f.actualHours,
            plannedHours: f.plannedHours
          })),
          trends: r.trendPoints || [],
          tableHtml: renderFacultyBreakdownTable(r.facultyBreakdown || [])
        });
      } else {
        const facId = sc === "faculty" ? facEl.value : null;
        const r = facId ? await fetchFacultyReport(facId, opts) : await fetchMyWorkHours(opts);
        paintReport({
          title: `${r.fullName} ${r.departmentCode ? `(${r.departmentCode})` : ""} — Work-Hour Report`,
          range: `${r.periodLabel} (${r.startDate} to ${r.endDate}) · Today ${r.todayActualHours.toFixed(1)}h · Week ${r.weeklyActualHours.toFixed(1)}h · Month ${r.monthlyActualHours.toFixed(1)}h`,
          planned: r.totalPlannedHours,
          actual: r.totalActualHours,
          completed: r.completedHours,
          partial: r.partiallyCompletedHours,
          pending: r.pendingHours,
          skippedCount: r.skippedCount,
          bars: (r.categoryBreakdown || []).map((c) => ({
            label: c.categoryName,
            title: c.categoryName,
            actualHours: c.actualProductiveHours,
            plannedHours: c.plannedHours
          })),
          trends: r.trendPoints || [],
          tableHtml: renderActivityHistoryTable(r.activities || [])
        });
      }
    } catch (err) {
      alertEl.textContent = err.message;
      alertEl.className = "alert alert-error";
    }
  }

  function paintReport({ title, range, planned, actual, completed, partial, pending, skippedCount, bars, trends, tableHtml }) {
    document.getElementById("erpReportTitle").textContent = title;
    document.getElementById("erpReportRange").textContent = range;
    document.getElementById("erpRepPlanned").textContent = `${Number(planned || 0).toFixed(2)}h`;
    document.getElementById("erpRepActual").textContent = `${Number(actual || 0).toFixed(2)}h`;
    document.getElementById("erpRepCompleted").textContent = `${Number(completed || 0).toFixed(2)}h / ${Number(partial || 0).toFixed(2)}h`;
    document.getElementById("erpRepPending").textContent = `${Number(pending || 0).toFixed(2)}h (${skippedCount || 0} skipped)`;

    renderComparisonBars(document.getElementById("erpRepBreakdownBox"), bars);
    renderWorkHourTrendSvg(document.getElementById("erpRepTrendBox"), trends);
    document.getElementById("erpRepTableWrap").innerHTML = tableHtml;
  }

  scopeEl.addEventListener("change", () => {
    syncScopeControls();
    void generate();
  });
  deptEl.addEventListener("change", () => void generate());
  facEl.addEventListener("change", () => void generate());
  periodEl.addEventListener("change", () => void generate());
  document.getElementById("repGenerateBtn")?.addEventListener("click", () => void generate());

  document.querySelectorAll("[data-erp-export]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      const sc = scopeEl.value;
      const targetId = sc === "department" ? (deptEl.value || actor.departmentId) : sc === "faculty" ? facEl.value : null;
      try {
        await downloadScopedReportExport(sc, targetId, {
          period: periodEl.value,
          startDate: startEl.value,
          endDate: endEl.value,
          format: btn.getAttribute("data-erp-export")
        });
      } catch (err) {
        alertEl.textContent = err.message;
        alertEl.className = "alert alert-error";
      }
    });
  });

  await loadSelectors();
  syncScopeControls();
  await generate();
}

function renderDeptBreakdownTable(depts) {
  if (!depts.length) return `<p style="padding:14px;margin:0;color:var(--color-muted);">No department data.</p>`;
  return `
    <table class="erp-table">
      <thead><tr><th>Code</th><th>Department</th><th>HOD</th><th>Faculty</th><th>Activities</th><th>Planned</th><th>Actual</th><th>Completion</th></tr></thead>
      <tbody>
        ${depts.map((d) => `
          <tr>
            <td><strong>${escapeHtml(d.departmentCode)}</strong></td>
            <td>${escapeHtml(d.departmentName)}</td>
            <td>${escapeHtml(d.hodName || "Unassigned")}</td>
            <td>${d.facultyCount}</td>
            <td>${d.activityCount}</td>
            <td>${Number(d.plannedHours || 0).toFixed(2)}h</td>
            <td><strong>${Number(d.actualHours || 0).toFixed(2)}h</strong></td>
            <td>${Number(d.completionPercentage || 0).toFixed(0)}%</td>
          </tr>
        `).join("")}
      </tbody>
    </table>
  `;
}

function renderFacultyBreakdownTable(rows) {
  if (!rows.length) return `<p style="padding:14px;margin:0;color:var(--color-muted);">No faculty records in this range.</p>`;
  return `
    <table class="erp-table">
      <thead><tr><th>Emp ID</th><th>Faculty</th><th>Designation</th><th>Activities</th><th>Done / Pending</th><th>Planned</th><th>Actual</th><th>Completion</th></tr></thead>
      <tbody>
        ${rows.map((f) => `
          <tr>
            <td>${escapeHtml(f.employeeId || "-")}</td>
            <td><strong>${escapeHtml(f.fullName)}</strong></td>
            <td>${escapeHtml(f.designation || "-")}</td>
            <td>${f.activityCount}</td>
            <td>${f.completedCount} / ${f.pendingCount}</td>
            <td>${Number(f.plannedHours || 0).toFixed(2)}h</td>
            <td><strong>${Number(f.actualHours || 0).toFixed(2)}h</strong></td>
            <td>${Number(f.completionPercentage || 0).toFixed(0)}%</td>
          </tr>
        `).join("")}
      </tbody>
    </table>
  `;
}

function renderActivityHistoryTable(acts) {
  if (!acts.length) return `<p style="padding:14px;margin:0;color:var(--color-muted);">No activities recorded in this period.</p>`;
  return `
    <table class="erp-table">
      <thead><tr><th>Date</th><th>Time</th><th>Activity</th><th>Status</th><th>Planned</th><th>Actual</th><th>Progress</th></tr></thead>
      <tbody>
        ${acts.map((a) => `
          <tr>
            <td>${escapeHtml(a.activityDate)}</td>
            <td>${escapeHtml((a.startTime || "").slice(0, 5))}–${escapeHtml((a.endTime || "").slice(0, 5))}</td>
            <td><strong>${escapeHtml(a.title)}</strong></td>
            <td>${escapeHtml(a.status)}</td>
            <td>${((a.plannedDurationMinutes || 0) / 60).toFixed(2)}h</td>
            <td><strong>${((a.actualDurationMinutes || 0) / 60).toFixed(2)}h</strong></td>
            <td>${Number(a.completionPercentage || 0).toFixed(0)}%</td>
          </tr>
        `).join("")}
      </tbody>
    </table>
  `;
}
