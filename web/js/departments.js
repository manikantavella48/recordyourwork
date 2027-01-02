import {
  assignDepartmentHod,
  createDepartment,
  deleteDepartment,
  getDepartmentHodHistory,
  listDepartments,
  updateDepartment
} from "../services/departments-api.js";
import { listManagedUsers } from "../services/users-api.js";
import { localDb } from "../storage/local-db.js";
import { initAppShell } from "./navigation.js";
import { escapeHtml } from "./validation.js";

export async function initDepartmentsPage() {
  const user = await initAppShell("departments", { allowedRoles: ["ADMIN", "PRINCIPAL"] });
  if (!user) return;

  const alertEl = document.getElementById("deptAlert");
  const tableWrap = document.getElementById("departmentsTableWrap");
  const searchInput = document.getElementById("deptSearchInput");

  const deptModal = document.getElementById("deptModalBackdrop");
  const deptForm = document.getElementById("deptForm");
  const hodModal = document.getElementById("hodModalBackdrop");
  const hodForm = document.getElementById("assignHodForm");
  const deleteModal = document.getElementById("deleteDeptModalBackdrop");
  const deleteForm = document.getElementById("deleteDeptForm");

  let departments = [];
  let hodUsers = [];

  function showAlert(msg, kind = "success") {
    alertEl.textContent = msg;
    alertEl.className = `alert alert-${kind}`;
  }

  async function loadAll() {
    const cached = await localDb.getCache("departments:list");
    if (cached) {
      departments = cached;
      renderTable();
    }
    if (!navigator.onLine) return;

    try {
      const [deptList, hodPage] = await Promise.all([
        listDepartments(),
        listManagedUsers({ role: "HOD", status: "ACTIVE", size: 200 }).catch(() => ({ content: [] }))
      ]);
      departments = deptList || [];
      hodUsers = hodPage.content || [];
      await localDb.setCache("departments:list", departments);
      renderTable();
    } catch (err) {
      showAlert(err.message, "error");
    }
  }

  function renderTable() {
    const q = (searchInput?.value || "").trim().toLowerCase();
    const filtered = departments.filter(
      (d) =>
        !q ||
        (d.departmentCode || "").toLowerCase().includes(q) ||
        (d.departmentName || "").toLowerCase().includes(q) ||
        (d.hodName || "").toLowerCase().includes(q)
    );

    if (filtered.length === 0) {
      tableWrap.innerHTML = `<p style="padding:14px;margin:0;color:var(--color-muted);">No departments found.</p>`;
      return;
    }

    tableWrap.innerHTML = `
      <table class="erp-table">
        <thead>
          <tr>
            <th>Code</th>
            <th>Department Name</th>
            <th>Assigned HOD</th>
            <th>Faculty</th>
            <th>Activities</th>
            <th>Planned / Actual</th>
            <th>Status</th>
            <th>Actions</th>
          </tr>
        </thead>
        <tbody>
          ${filtered.map((d) => `
            <tr>
              <td><strong>${escapeHtml(d.departmentCode)}</strong></td>
              <td>
                <div><strong>${escapeHtml(d.departmentName)}</strong></div>
                ${d.description ? `<div style="font-size:0.75rem;color:var(--color-muted);">${escapeHtml(d.description)}</div>` : ""}
              </td>
              <td>${d.hodName ? `<strong>${escapeHtml(d.hodName)}</strong><div style="font-size:0.74rem;color:var(--color-muted);">${escapeHtml(d.hodEmail || "")}</div>` : `<span class="badge badge-warning">Unassigned</span>`}</td>
              <td>${d.facultyCount}</td>
              <td>${d.activityCount}</td>
              <td>${Number(d.totalPlannedHours || 0).toFixed(1)}h / <strong>${Number(d.totalActualHours || 0).toFixed(1)}h</strong></td>
              <td><span class="badge ${d.status === "ACTIVE" ? "badge-success" : "badge-warning"}">${escapeHtml(d.status)}</span></td>
              <td>
                <div class="quick-actions">
                  <button type="button" class="btn btn-secondary btn-sm" data-edit-dept="${d.departmentId}">Edit</button>
                  <button type="button" class="btn btn-primary btn-sm" data-assign-hod="${d.departmentId}">Assign HOD</button>
                  <a class="btn btn-ghost btn-sm" href="/pages/erp-reports.html?scope=department&departmentId=${d.departmentId}">Report</a>
                  <button type="button" class="btn btn-danger btn-sm" data-del-dept="${d.departmentId}">Delete</button>
                </div>
              </td>
            </tr>
          `).join("")}
        </tbody>
      </table>
    `;

    tableWrap.querySelectorAll("[data-edit-dept]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const dept = departments.find((x) => String(x.departmentId) === btn.getAttribute("data-edit-dept"));
        if (!dept) return;
        document.getElementById("deptModalTitle").textContent = `Edit Department (${dept.departmentCode})`;
        document.getElementById("deptIdInput").value = dept.departmentId;
        document.getElementById("deptCodeInput").value = dept.departmentCode;
        document.getElementById("deptNameInput").value = dept.departmentName;
        document.getElementById("deptDescInput").value = dept.description || "";
        document.getElementById("deptStatusInput").value = dept.status || "ACTIVE";
        deptModal.classList.remove("hidden");
      });
    });

    tableWrap.querySelectorAll("[data-assign-hod]").forEach((btn) => {
      btn.addEventListener("click", () => void openHodModal(Number(btn.getAttribute("data-assign-hod"))));
    });

    tableWrap.querySelectorAll("[data-del-dept]").forEach((btn) => {
      btn.addEventListener("click", () => openDeleteModal(Number(btn.getAttribute("data-del-dept"))));
    });
  }

  async function openHodModal(deptId) {
    const dept = departments.find((d) => d.departmentId === deptId);
    if (!dept) return;
    document.getElementById("hodTargetDeptId").value = deptId;
    document.getElementById("hodModalDeptLabel").textContent = `${dept.departmentCode} — ${dept.departmentName} (Current HOD: ${dept.hodName || "None"})`;
    document.getElementById("hodRemarksInput").value = "";
    document.getElementById("hodReassignCheck").checked = false;

    const select = document.getElementById("hodUserSelect");
    select.innerHTML =
      `<option value="">-- Unassign HOD --</option>` +
      hodUsers
        .map(
          (u) =>
            `<option value="${u.userId}" ${dept.hodUserId === u.userId ? "selected" : ""}>${escapeHtml(u.fullName)} (${escapeHtml(u.email)})${u.departmentCode ? ` · Currently ${escapeHtml(u.departmentCode)}` : ""}</option>`
        )
        .join("");

    const histBox = document.getElementById("hodHistoryBox");
    histBox.textContent = "Loading history...";
    hodModal.classList.remove("hidden");

    try {
      const history = await getDepartmentHodHistory(deptId);
      histBox.innerHTML = history.length === 0
        ? `<p style="color:var(--color-muted);margin:0;">No HOD assignments recorded yet.</p>`
        : history.map((h) => `
          <div style="padding:6px 0;border-bottom:1px solid var(--color-border);">
            <strong>${escapeHtml(h.hodName)}</strong> (${escapeHtml(h.hodEmail || "")})<br/>
            <span style="color:var(--color-muted);">
              ${escapeHtml(new Date(h.assignedFrom).toLocaleString())} → ${h.assignedTo ? escapeHtml(new Date(h.assignedTo).toLocaleString()) : "Active"}
              ${h.remarks ? ` · ${escapeHtml(h.remarks)}` : ""}
            </span>
          </div>
        `).join("");
    } catch {
      histBox.textContent = "Unable to load HOD history.";
    }
  }

  function openDeleteModal(deptId) {
    const dept = departments.find((d) => d.departmentId === deptId);
    if (!dept) return;
    document.getElementById("deleteDeptIdInput").value = deptId;

    const warnBox = document.getElementById("deleteDeptWarningBox");
    const reassignGroup = document.getElementById("reassignDeptGroup");
    const reassignSelect = document.getElementById("reassignTargetDeptSelect");

    const others = departments.filter((d) => d.departmentId !== deptId && d.status === "ACTIVE");
    reassignSelect.innerHTML =
      `<option value="">-- Select Target Department --</option>` +
      others.map((d) => `<option value="${d.departmentId}">${escapeHtml(d.departmentCode)} — ${escapeHtml(d.departmentName)}</option>`).join("");

    if (dept.facultyCount > 0 || dept.activityCount > 0) {
      warnBox.innerHTML = `
        <strong>Caution — Consequences of Removing ${escapeHtml(dept.departmentCode)}:</strong>
        <ul style="margin:6px 0 0 18px;padding:0;">
          <li><strong>${dept.facultyCount}</strong> active faculty member(s) are currently linked to this department.</li>
          <li><strong>${dept.activityCount}</strong> historical work-hour activity record(s) belong to this department.</li>
          <li>This department will be <strong>safely archived</strong> (never permanently purged with history) so historical reports remain intact. Active faculty must be reassigned to another active department.</li>
        </ul>
      `;
      reassignGroup.classList.toggle("hidden", dept.facultyCount === 0);
      reassignSelect.required = dept.facultyCount > 0;
    } else {
      warnBox.textContent = `No active faculty or historical activity records exist for ${dept.departmentCode}. Confirming will permanently delete this empty department.`;
      reassignGroup.classList.add("hidden");
      reassignSelect.required = false;
    }
    deleteModal.classList.remove("hidden");
  }

  document.getElementById("openAddDeptBtn")?.addEventListener("click", () => {
    document.getElementById("deptModalTitle").textContent = "Add Department";
    document.getElementById("deptIdInput").value = "";
    deptForm.reset();
    document.getElementById("deptStatusInput").value = "ACTIVE";
    deptModal.classList.remove("hidden");
  });

  document.getElementById("closeDeptModalBtn")?.addEventListener("click", () => deptModal.classList.add("hidden"));
  document.getElementById("cancelDeptModalBtn")?.addEventListener("click", () => deptModal.classList.add("hidden"));
  document.getElementById("closeHodModalBtn")?.addEventListener("click", () => hodModal.classList.add("hidden"));
  document.getElementById("closeDeleteDeptBtn")?.addEventListener("click", () => deleteModal.classList.add("hidden"));
  document.getElementById("cancelDeleteDeptBtn")?.addEventListener("click", () => deleteModal.classList.add("hidden"));

  deptForm?.addEventListener("submit", async (e) => {
    e.preventDefault();
    const id = document.getElementById("deptIdInput").value;
    const payload = {
      departmentCode: document.getElementById("deptCodeInput").value.trim(),
      departmentName: document.getElementById("deptNameInput").value.trim(),
      description: document.getElementById("deptDescInput").value.trim(),
      status: document.getElementById("deptStatusInput").value
    };
    try {
      if (id) {
        await updateDepartment(id, payload);
        showAlert(`Updated department ${payload.departmentCode}.`);
      } else {
        await createDepartment(payload);
        showAlert(`Created department ${payload.departmentCode}.`);
      }
      deptModal.classList.add("hidden");
      await loadAll();
    } catch (err) {
      showAlert(err.message, "error");
    }
  });

  hodForm?.addEventListener("submit", async (e) => {
    e.preventDefault();
    const deptId = document.getElementById("hodTargetDeptId").value;
    const rawHod = document.getElementById("hodUserSelect").value;
    try {
      await assignDepartmentHod(deptId, {
        hodUserId: rawHod ? Number(rawHod) : null,
        remarks: document.getElementById("hodRemarksInput").value.trim(),
        reassignFromPreviousDepartment: document.getElementById("hodReassignCheck").checked
      });
      hodModal.classList.add("hidden");
      showAlert("Department HOD assignment updated.");
      await loadAll();
    } catch (err) {
      showAlert(err.message, "error");
    }
  });

  deleteForm?.addEventListener("submit", async (e) => {
    e.preventDefault();
    const deptId = document.getElementById("deleteDeptIdInput").value;
    const reassignVal = document.getElementById("reassignTargetDeptSelect").value;
    try {
      const res = await deleteDepartment(deptId, {
        reassignToDepartmentId: reassignVal ? Number(reassignVal) : null,
        mode: "ARCHIVE"
      });
      deleteModal.classList.add("hidden");
      showAlert(res.action === "DELETED" ? "Department deleted." : "Department archived safely with historical work hours preserved.");
      await loadAll();
    } catch (err) {
      showAlert(err.message, "error");
    }
  });

  searchInput?.addEventListener("input", renderTable);
  await loadAll();
}
