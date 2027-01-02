import {
  downloadScopedReportExport,
  fetchDepartmentReport,
  fetchInstitutionReport
} from "../services/reports-api.js";
import { localDb } from "../storage/local-db.js";
import { formatDateInZone } from "./calendar.js";
import { startLiveClock } from "./clock.js";
import { renderComparisonBars, renderWorkHourTrendSvg } from "./erp-charts.js";
import { initAppShell } from "./navigation.js";
import { registerPageCleanup } from "./router.js";
import { escapeHtml } from "./validation.js";

const PAGE_SIZE = 10;

export async function initAdminDashboardPage() {
  const user = await initAppShell("admin-dashboard", { allowedRoles: ["ADMIN"] });
  if (!user) return;
  await initInstitutionDashboard("ADMIN", user);
}

export async function initPrincipalDashboardPage() {
  const user = await initAppShell("principal-dashboard", { allowedRoles: ["PRINCIPAL"] });
  if (!user) return;
  await initInstitutionDashboard("PRINCIPAL", user);
}

export async function initHodDashboardPage() {
  const user = await initAppShell("hod-dashboard", { allowedRoles: ["HOD"] });
  if (!user) return;

  const tz = user.timezone || "Asia/Kolkata";
  const periodEl = document.getElementById("dashPeriod");
  const dateEl = document.getElementById("dashAnchorDate");
  const alertEl = document.getElementById("erpDashAlert");
  const searchEl = document.getElementById("facultySearchInput");
  dateEl.value = formatDateInZone(new Date(), tz);

  const stopClock = startLiveClock("liveClockBadge", tz);
  registerPageCleanup(stopClock);

  let latestFaculty = [];
  let page = 0;

  async function loadHod() {
    alertEl.classList.add("hidden");
    if (!user.departmentId) {
      alertEl.textContent = "Your HOD account is not currently assigned to an active department. Contact Principal or Admin.";
      alertEl.className = "alert alert-warning";
      return;
    }
    const cacheKey = `hod-dash:${user.departmentId}:${periodEl.value}:${dateEl.value}`;
    const cached = await localDb.getCache(cacheKey);
    if (cached) paintHod(cached);

    if (!navigator.onLine) return;

    try {
      const data = await fetchDepartmentReport(user.departmentId, {
        period: periodEl.value,
        date: dateEl.value
      });
      await localDb.setCache(cacheKey, data);
      paintHod(data);
    } catch (err) {
      if (!cached) {
        alertEl.textContent = err.message;
        alertEl.className = "alert alert-error";
      }
    }
  }

  function paintHod(d) {
    setText("hodDeptHeading", `${d.departmentCode} — ${d.departmentName}`);
    setText("hodDeptSub", `HOD: ${d.hodName || user.fullName} · ${d.periodLabel} (${d.startDate} to ${d.endDate})`);
    setText("hodTotalFaculty", String(d.totalFaculty ?? 0));
    setText("hodTodayHours", `${Number(d.todayActualHours || 0).toFixed(1)}h`);
    setText("hodWeekHours", `${Number(d.weeklyActualHours || 0).toFixed(1)}h`);
    setText("hodMonthHours", `${Number(d.monthlyActualHours || 0).toFixed(1)}h`);

    latestFaculty = d.facultyBreakdown || [];
    renderComparisonBars(
      document.getElementById("deptComparisonChart"),
      latestFaculty.map((f) => ({
        label: f.fullName,
        title: `${f.fullName} (${f.completionPercentage.toFixed(0)}%)`,
        actualHours: f.actualHours,
        plannedHours: f.plannedHours
      })),
      "No faculty activity recorded for this period."
    );
    renderWorkHourTrendSvg(document.getElementById("erpTrendChart"), d.trendPoints || []);
    renderFacultyTable();
  }

  function renderFacultyTable() {
    renderPagedFacultyTable(
      document.getElementById("facultySummaryTable"),
      document.getElementById("facultyPagination"),
      latestFaculty,
      searchEl?.value || "",
      page,
      (nextPage) => {
        page = nextPage;
        renderFacultyTable();
      }
    );
  }

  document.getElementById("dashRefreshBtn")?.addEventListener("click", () => {
    page = 0;
    void loadHod();
  });
  periodEl?.addEventListener("change", () => {
    page = 0;
    void loadHod();
  });
  searchEl?.addEventListener("input", () => {
    page = 0;
    renderFacultyTable();
  });

  document.querySelectorAll("[data-dash-export]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      if (!user.departmentId) return;
      try {
        await downloadScopedReportExport("department", user.departmentId, {
          period: periodEl.value,
          date: dateEl.value,
          format: btn.getAttribute("data-dash-export")
        });
      } catch (err) {
        alertEl.textContent = err.message;
        alertEl.className = "alert alert-error";
      }
    });
  });

  await loadHod();
}

async function initInstitutionDashboard(role, user) {
  const tz = user.timezone || "Asia/Kolkata";
  const periodEl = document.getElementById("dashPeriod");
  const dateEl = document.getElementById("dashAnchorDate");
  const alertEl = document.getElementById("erpDashAlert");
  const searchEl = document.getElementById("facultySearchInput");
  dateEl.value = formatDateInZone(new Date(), tz);

  const stopClock = startLiveClock("liveClockBadge", tz);
  registerPageCleanup(stopClock);

  let latestFaculty = [];
  let page = 0;

  async function loadInst() {
    alertEl.classList.add("hidden");
    const cacheKey = `inst-dash:${role}:${periodEl.value}:${dateEl.value}`;
    const cached = await localDb.getCache(cacheKey);
    if (cached) paintInst(cached);

    if (!navigator.onLine) return;

    try {
      const data = await fetchInstitutionReport({
        period: periodEl.value,
        date: dateEl.value
      });
      await localDb.setCache(cacheKey, data);
      paintInst(data);
    } catch (err) {
      if (!cached) {
        alertEl.textContent = err.message;
        alertEl.className = "alert alert-error";
      }
    }
  }

  function paintInst(r) {
    setText("statTotalDepts", String(r.totalDepartments ?? 0));
    setText("statTotalHods", String(r.totalHods ?? 0));
    setText("statTotalFaculty", String(r.totalFaculty ?? 0));
    setText("statTotalActs", String(r.totalActivities ?? 0));
    setText(
      "statTotalWorkHours",
      `${Number(r.totalActualHours || 0).toFixed(1)}h / ${Number(r.totalPlannedHours || 0).toFixed(1)}h`
    );

    const depts = r.departmentBreakdown || [];
    renderComparisonBars(
      document.getElementById("deptComparisonChart"),
      depts.map((d) => ({
        label: d.departmentCode,
        title: d.departmentName,
        actualHours: d.actualHours,
        plannedHours: d.plannedHours
      })),
      "No departments configured."
    );
    renderWorkHourTrendSvg(document.getElementById("erpTrendChart"), r.trendPoints || []);

    const deptWrap = document.getElementById("deptSummaryTable");
    if (deptWrap) {
      deptWrap.innerHTML = depts.length === 0
        ? `<p style="padding:14px;margin:0;color:var(--color-muted);">No departments found.</p>`
        : `
        <table class="erp-table">
          <thead>
            <tr>
              <th>Code</th>
              <th>Department</th>
              <th>HOD</th>
              <th>Faculty</th>
              <th>Activities</th>
              <th>Planned (h)</th>
              <th>Actual (h)</th>
              <th>Completion</th>
              <th>Report</th>
            </tr>
          </thead>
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
                <td><a class="btn btn-secondary btn-sm" href="/pages/erp-reports.html?scope=department&departmentId=${d.departmentId}">View</a></td>
              </tr>
            `).join("")}
          </tbody>
        </table>`;
    }

    latestFaculty = r.facultySummaries || [];
    renderFacultyTable();
  }

  function renderFacultyTable() {
    renderPagedFacultyTable(
      document.getElementById("facultySummaryTable"),
      document.getElementById("facultyPagination"),
      latestFaculty,
      searchEl?.value || "",
      page,
      (nextPage) => {
        page = nextPage;
        renderFacultyTable();
      }
    );
  }

  document.getElementById("dashRefreshBtn")?.addEventListener("click", () => {
    page = 0;
    void loadInst();
  });
  periodEl?.addEventListener("change", () => {
    page = 0;
    void loadInst();
  });
  searchEl?.addEventListener("input", () => {
    page = 0;
    renderFacultyTable();
  });

  document.querySelectorAll("[data-dash-export]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      try {
        await downloadScopedReportExport("institution", null, {
          period: periodEl.value,
          date: dateEl.value,
          format: btn.getAttribute("data-dash-export")
        });
      } catch (err) {
        alertEl.textContent = err.message;
        alertEl.className = "alert alert-error";
      }
    });
  });

  await loadInst();
}

function renderPagedFacultyTable(wrapEl, pagEl, allRows, query, page, onPageChange) {
  if (!wrapEl) return;
  const q = query.trim().toLowerCase();
  const filtered = allRows.filter((f) => {
    if (!q) return true;
    return (
      (f.fullName || "").toLowerCase().includes(q) ||
      (f.employeeId || "").toLowerCase().includes(q) ||
      (f.departmentCode || "").toLowerCase().includes(q) ||
      (f.email || "").toLowerCase().includes(q)
    );
  });

  if (filtered.length === 0) {
    wrapEl.innerHTML = `<p style="padding:14px;margin:0;color:var(--color-muted);">No faculty records match this filter.</p>`;
    if (pagEl) pagEl.innerHTML = "";
    return;
  }

  const totalPages = Math.max(1, Math.ceil(filtered.length / PAGE_SIZE));
  const safePage = Math.min(Math.max(0, page), totalPages - 1);
  const slice = filtered.slice(safePage * PAGE_SIZE, safePage * PAGE_SIZE + PAGE_SIZE);

  wrapEl.innerHTML = `
    <table class="erp-table">
      <thead>
        <tr>
          <th>Employee ID</th>
          <th>Name</th>
          <th>Role</th>
          <th>Department</th>
          <th>Activities</th>
          <th>Done / Pending</th>
          <th>Planned</th>
          <th>Actual</th>
          <th>Completion</th>
          <th>Details</th>
        </tr>
      </thead>
      <tbody>
        ${slice.map((f) => `
          <tr>
            <td>${escapeHtml(f.employeeId || "-")}</td>
            <td><strong>${escapeHtml(f.fullName)}</strong><div style="font-size:0.74rem;color:var(--color-muted);">${escapeHtml(f.designation || f.email)}</div></td>
            <td><span class="role-pill ${escapeHtml(f.role)}">${escapeHtml(f.role)}</span></td>
            <td>${escapeHtml(f.departmentCode || "-")}</td>
            <td>${f.activityCount}</td>
            <td>${f.completedCount} done / ${f.pendingCount} pending</td>
            <td>${Number(f.plannedHours || 0).toFixed(2)}h</td>
            <td><strong>${Number(f.actualHours || 0).toFixed(2)}h</strong></td>
            <td>${Number(f.completionPercentage || 0).toFixed(0)}%</td>
            <td><a class="btn btn-secondary btn-sm" href="/pages/erp-reports.html?scope=faculty&facultyId=${f.userId}">Report</a></td>
          </tr>
        `).join("")}
      </tbody>
    </table>
  `;

  if (pagEl) {
    pagEl.innerHTML = `
      <span>Showing ${safePage * PAGE_SIZE + 1}–${Math.min(filtered.length, (safePage + 1) * PAGE_SIZE)} of ${filtered.length}</span>
      <div class="quick-actions">
        <button type="button" class="btn btn-ghost btn-sm" data-pg="prev" ${safePage === 0 ? "disabled" : ""}>Previous</button>
        <span>Page ${safePage + 1} / ${totalPages}</span>
        <button type="button" class="btn btn-ghost btn-sm" data-pg="next" ${safePage >= totalPages - 1 ? "disabled" : ""}>Next</button>
      </div>
    `;
    pagEl.querySelector('[data-pg="prev"]')?.addEventListener("click", () => onPageChange(safePage - 1));
    pagEl.querySelector('[data-pg="next"]')?.addEventListener("click", () => onPageChange(safePage + 1));
  }
}

function setText(id, val) {
  const el = document.getElementById(id);
  if (el) el.textContent = val;
}
