import { listDepartments } from "../services/departments-api.js";
import {
  createManagedUser,
  deleteManagedUser,
  getUserDepartmentHistory,
  listManagedUsers,
  resetManagedUserPassword,
  transferUserDepartment,
  updateManagedUser,
  updateManagedUserStatus
} from "../services/users-api.js";
import { initAppShell, normalizeRole } from "./navigation.js";
import { escapeHtml } from "./validation.js";

export async function initUsersManagementPage() {
  const actor = await initAppShell("users", { allowedRoles: ["ADMIN", "PRINCIPAL", "HOD"] });
  if (!actor) return;

  const actorRole = normalizeRole(actor.role);
  const alertEl = document.getElementById("usersAlert");
  const tableWrap = document.getElementById("usersTableWrap");
  const paginationEl = document.getElementById("usersPagination");

  const searchInput = document.getElementById("userSearchInput");
  const roleFilter = document.getElementById("userRoleFilter");
  const deptFilter = document.getElementById("userDeptFilter");
  const statusFilter = document.getElementById("userStatusFilter");

  const userModal = document.getElementById("userModalBackdrop");
  const userForm = document.getElementById("userForm");
  const transferModal = document.getElementById("transferModalBackdrop");
  const transferForm = document.getElementById("transferForm");

  let departments = [];
  let usersPage = { content: [], page: 0, totalPages: 1, totalElements: 0 };
  let currentPage = 0;

  if (actorRole === "PRINCIPAL") {
    roleFilter.querySelector('option[value="ADMIN"]')?.remove();
  } else if (actorRole === "HOD") {
    roleFilter.innerHTML = `<option value="FACULTY">Faculty</option>`;
    deptFilter.classList.add("hidden");
  }

  function showAlert(msg, kind = "success") {
    alertEl.textContent = msg;
    alertEl.className = `alert alert-${kind}`;
  }

  async function loadDepartments() {
    try {
      departments = await listDepartments();
      if (actorRole !== "HOD") {
        deptFilter.innerHTML =
          `<option value="">All Departments</option>` +
          departments.map((d) => `<option value="${d.departmentId}">${escapeHtml(d.departmentCode)} — ${escapeHtml(d.departmentName)}</option>`).join("");
      }
    } catch {
      departments = [];
    }
  }

  async function loadUsers() {
    try {
      usersPage = await listManagedUsers({
        role: roleFilter.value,
        departmentId: actorRole === "HOD" ? actor.departmentId : deptFilter.value,
        status: statusFilter.value,
        q: searchInput.value.trim(),
        page: currentPage,
        size: 15
      });
      renderUsersTable();
    } catch (err) {
      showAlert(err.message, "error");
    }
  }

  function renderUsersTable() {
    const rows = usersPage.content || [];
    if (rows.length === 0) {
      tableWrap.innerHTML = `<p style="padding:14px;margin:0;color:var(--color-muted);">No matching accounts found.</p>`;
      paginationEl.innerHTML = "";
      return;
    }

    const canTransfer = actorRole === "ADMIN" || actorRole === "PRINCIPAL";
    tableWrap.innerHTML = `
      <table class="erp-table">
        <thead>
          <tr>
            <th>Emp ID</th>
            <th>Name &amp; Designation</th>
            <th>Email &amp; Mobile</th>
            <th>Role</th>
            <th>Department</th>
            <th>Status</th>
            <th>Actions</th>
          </tr>
        </thead>
        <tbody>
          ${rows.map((u) => `
            <tr>
              <td>${escapeHtml(u.employeeId || "-")}</td>
              <td>
                <strong>${escapeHtml(u.fullName)}</strong>
                <div style="font-size:0.75rem;color:var(--color-muted);">${escapeHtml(u.designation || "-")}</div>
              </td>
              <td>
                <div>${escapeHtml(u.email)}</div>
                <div style="font-size:0.75rem;color:var(--color-muted);">${escapeHtml(u.mobileNumber || "-")}</div>
              </td>
              <td><span class="role-pill ${escapeHtml(u.role)}">${escapeHtml(u.role)}</span></td>
              <td>${u.departmentCode ? `<strong>${escapeHtml(u.departmentCode)}</strong>` : "-"}</td>
              <td><span class="badge ${u.status === "ACTIVE" ? "badge-success" : "badge-warning"}">${escapeHtml(u.status)}</span></td>
              <td>
                <div class="quick-actions">
                  <button type="button" class="btn btn-secondary btn-sm" data-edit-user="${u.userId}">Edit</button>
                  ${canTransfer && u.role === "FACULTY" ? `<button type="button" class="btn btn-primary btn-sm" data-transfer-user="${u.userId}">Transfer</button>` : ""}
                  ${u.userId !== actor.userId ? `<button type="button" class="btn btn-ghost btn-sm" data-toggle-status="${u.userId}" data-next-status="${u.status === "ACTIVE" ? "DEACTIVATED" : "ACTIVE"}">${u.status === "ACTIVE" ? "Deactivate" : "Activate"}</button>` : ""}
                  <button type="button" class="btn btn-ghost btn-sm" data-reset-pwd="${u.userId}">Reset Pwd</button>
                  ${u.userId !== actor.userId ? `<button type="button" class="btn btn-danger btn-sm" data-del-user="${u.userId}">Delete</button>` : ""}
                </div>
              </td>
            </tr>
          `).join("")}
        </tbody>
      </table>
    `;

    paginationEl.innerHTML = `
      <span>Total: ${usersPage.totalElements || rows.length} account(s)</span>
      <div class="quick-actions">
        <button type="button" class="btn btn-ghost btn-sm" id="uPrevPage" ${usersPage.page <= 0 ? "disabled" : ""}>Previous</button>
        <span>Page ${(usersPage.page || 0) + 1} / ${Math.max(1, usersPage.totalPages || 1)}</span>
        <button type="button" class="btn btn-ghost btn-sm" id="uNextPage" ${usersPage.page >= (usersPage.totalPages || 1) - 1 ? "disabled" : ""}>Next</button>
      </div>
    `;

    document.getElementById("uPrevPage")?.addEventListener("click", () => {
      currentPage = Math.max(0, currentPage - 1);
      void loadUsers();
    });
    document.getElementById("uNextPage")?.addEventListener("click", () => {
      currentPage += 1;
      void loadUsers();
    });

    tableWrap.querySelectorAll("[data-edit-user]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const target = rows.find((r) => String(r.userId) === btn.getAttribute("data-edit-user"));
        if (target) openUserModal(target);
      });
    });

    tableWrap.querySelectorAll("[data-transfer-user]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const target = rows.find((r) => String(r.userId) === btn.getAttribute("data-transfer-user"));
        if (target) void openTransferModal(target);
      });
    });

    tableWrap.querySelectorAll("[data-toggle-status]").forEach((btn) => {
      btn.addEventListener("click", async () => {
        const id = btn.getAttribute("data-toggle-status");
        const nextStatus = btn.getAttribute("data-next-status");
        try {
          await updateManagedUserStatus(id, nextStatus);
          showAlert(`Account status updated to ${nextStatus}.`);
          await loadUsers();
        } catch (err) {
          showAlert(err.message, "error");
        }
      });
    });

    tableWrap.querySelectorAll("[data-reset-pwd]").forEach((btn) => {
      btn.addEventListener("click", async () => {
        const id = btn.getAttribute("data-reset-pwd");
        const nextPwd = prompt("Enter new password (8+ chars, uppercase, lowercase, digit):");
        if (!nextPwd) return;
        try {
          await resetManagedUserPassword(id, nextPwd);
          showAlert("Password reset successfully.");
        } catch (err) {
          showAlert(err.message, "error");
        }
      });
    });

    tableWrap.querySelectorAll("[data-del-user]").forEach((btn) => {
      btn.addEventListener("click", async () => {
        const id = btn.getAttribute("data-del-user");
        if (!confirm("Deactivate & remove this user account? Historical work hours will be preserved for reports.")) return;
        try {
          await deleteManagedUser(id);
          showAlert("Account deactivated and removed.");
          await loadUsers();
        } catch (err) {
          showAlert(err.message, "error");
        }
      });
    });
  }

  function populateRoleAndDeptSelects(editingUser = null) {
    const uRole = document.getElementById("uRole");
    const uDept = document.getElementById("uDept");

    let allowedRoles;
    if (actorRole === "ADMIN") {
      allowedRoles = ["FACULTY", "HOD", "PRINCIPAL", "ADMIN"];
    } else if (actorRole === "PRINCIPAL") {
      allowedRoles = ["FACULTY", "HOD", "PRINCIPAL"];
    } else {
      allowedRoles = ["FACULTY"];
    }

    uRole.innerHTML = allowedRoles.map((r) => `<option value="${r}">${r}</option>`).join("");
    if (editingUser) {
      uRole.value = editingUser.role;
    }

    const activeDepts = departments.filter((d) => d.status === "ACTIVE");
    uDept.innerHTML =
      (actorRole === "HOD" ? "" : `<option value="">-- No Department --</option>`) +
      activeDepts.map((d) => `<option value="${d.departmentId}">${escapeHtml(d.departmentCode)} — ${escapeHtml(d.departmentName)}</option>`).join("");

    if (actorRole === "HOD") {
      uDept.value = String(actor.departmentId || "");
      uDept.disabled = true;
    } else {
      uDept.disabled = Boolean(editingUser && editingUser.role === "FACULTY");
      if (editingUser?.departmentId) {
        uDept.value = String(editingUser.departmentId);
      }
    }
  }

  function openUserModal(editingUser = null) {
    document.getElementById("userModalTitle").textContent = editingUser ? `Edit ${editingUser.fullName}` : "Create Account";
    document.getElementById("editUserIdInput").value = editingUser ? editingUser.userId : "";
    userForm.reset();
    populateRoleAndDeptSelects(editingUser);

    const pwdGroup = document.getElementById("uPasswordGroup");
    const pwdInput = document.getElementById("uPassword");

    if (editingUser) {
      document.getElementById("uEmpId").value = editingUser.employeeId || "";
      document.getElementById("uFullName").value = editingUser.fullName || "";
      document.getElementById("uEmail").value = editingUser.email || "";
      document.getElementById("uMobile").value = editingUser.mobileNumber || "";
      document.getElementById("uDesignation").value = editingUser.designation || "";
      document.getElementById("uDoj").value = editingUser.dateOfJoining || "";
      pwdGroup.classList.add("hidden");
      pwdInput.required = false;
    } else {
      pwdGroup.classList.remove("hidden");
      pwdInput.required = true;
    }
    userModal.classList.remove("hidden");
  }

  async function openTransferModal(targetUser) {
    document.getElementById("transferUserIdInput").value = targetUser.userId;
    document.getElementById("transferUserLabel").textContent =
      `${targetUser.fullName} (${targetUser.email}) — Current Dept: ${targetUser.departmentCode || "Unassigned"}`;
    document.getElementById("transferReasonInput").value = "";

    const select = document.getElementById("transferDeptSelect");
    const activeOthers = departments.filter((d) => d.status === "ACTIVE" && d.departmentId !== targetUser.departmentId);
    select.innerHTML =
      `<option value="">-- Select New Department --</option>` +
      activeOthers.map((d) => `<option value="${d.departmentId}">${escapeHtml(d.departmentCode)} — ${escapeHtml(d.departmentName)}</option>`).join("");

    const histBox = document.getElementById("facultyHistoryBox");
    histBox.textContent = "Loading history...";
    transferModal.classList.remove("hidden");

    try {
      const history = await getUserDepartmentHistory(targetUser.userId);
      histBox.innerHTML = history.length === 0
        ? `<p style="color:var(--color-muted);margin:0;">No department history recorded yet.</p>`
        : history.map((h) => `
          <div style="padding:6px 0;border-bottom:1px solid var(--color-border);">
            <strong>${escapeHtml(h.departmentCode || "")}</strong> — ${escapeHtml(h.departmentName || "")}<br/>
            <span style="color:var(--color-muted);">
              ${escapeHtml(new Date(h.assignedFrom).toLocaleString())} → ${h.assignedTo ? escapeHtml(new Date(h.assignedTo).toLocaleString()) : "Active"}
              ${h.transferReason ? ` · ${escapeHtml(h.transferReason)}` : ""}
            </span>
          </div>
        `).join("");
    } catch {
      histBox.textContent = "Unable to load history.";
    }
  }

  document.getElementById("openAddUserBtn")?.addEventListener("click", () => openUserModal(null));
  document.getElementById("closeUserModalBtn")?.addEventListener("click", () => userModal.classList.add("hidden"));
  document.getElementById("cancelUserModalBtn")?.addEventListener("click", () => userModal.classList.add("hidden"));
  document.getElementById("closeTransferModalBtn")?.addEventListener("click", () => transferModal.classList.add("hidden"));

  userForm?.addEventListener("submit", async (e) => {
    e.preventDefault();
    const editId = document.getElementById("editUserIdInput").value;
    const deptVal = document.getElementById("uDept").value;
    const payload = {
      employeeId: document.getElementById("uEmpId").value.trim() || null,
      fullName: document.getElementById("uFullName").value.trim(),
      email: document.getElementById("uEmail").value.trim(),
      mobileNumber: document.getElementById("uMobile").value.trim() || null,
      role: document.getElementById("uRole").value,
      departmentId: deptVal ? Number(deptVal) : null,
      designation: document.getElementById("uDesignation").value.trim() || null,
      dateOfJoining: document.getElementById("uDoj").value || null
    };
    if (!editId) {
      payload.password = document.getElementById("uPassword").value;
    }

    try {
      if (editId) {
        await updateManagedUser(editId, payload);
        showAlert(`Updated ${payload.fullName}.`);
      } else {
        await createManagedUser(payload);
        showAlert(`Created ${payload.role} account for ${payload.fullName}.`);
      }
      userModal.classList.add("hidden");
      await loadUsers();
    } catch (err) {
      showAlert(err.message, "error");
    }
  });

  transferForm?.addEventListener("submit", async (e) => {
    e.preventDefault();
    const userId = document.getElementById("transferUserIdInput").value;
    const deptId = Number(document.getElementById("transferDeptSelect").value);
    const reason = document.getElementById("transferReasonInput").value.trim();
    try {
      await transferUserDepartment(userId, { departmentId: deptId, transferReason: reason });
      transferModal.classList.add("hidden");
      showAlert("Faculty transferred successfully; historical department records preserved.");
      await loadUsers();
    } catch (err) {
      showAlert(err.message, "error");
    }
  });

  [searchInput, roleFilter, deptFilter, statusFilter].forEach((el) => {
    el?.addEventListener(el.tagName === "INPUT" ? "input" : "change", () => {
      currentPage = 0;
      void loadUsers();
    });
  });

  await loadDepartments();
  await loadUsers();
}
