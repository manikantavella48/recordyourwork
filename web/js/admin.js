import {
  fetchAdminOverview,
  fetchAdminUsers,
  fetchAuditLogs,
  updateAdminUserStatus
} from "../services/admin-api.js";
import { initAppShell, normalizeRole } from "./navigation.js";
import { getSkeletonHtml } from "./router.js";
import { escapeHtml } from "./validation.js";

export async function initAdminPage() {
  const user = await initAppShell("admin", { allowedRoles: ["ADMIN"] });
  if (!user) return;

  const alertEl = document.getElementById("adminAlert");
  if (normalizeRole(user.role) !== "ADMIN") {
    alertEl.textContent = "Administrator role required.";
    alertEl.className = "alert alert-error";
    return;
  }

  async function load() {
    const uTable = document.getElementById("adminUsersTable");
    if (uTable && uTable.children.length === 0) {
      uTable.innerHTML = getSkeletonHtml("cards");
    }
    try {
      const [overview, users, logs] = await Promise.all([
        fetchAdminOverview(),
        fetchAdminUsers(),
        fetchAuditLogs(0, 20)
      ]);
      document.getElementById("admUsers").textContent = String(overview.totalUsers);
      document.getElementById("admActive").textContent = String(overview.activeUsers);
      const deptHodEl = document.getElementById("admDeptsHods");
      if (deptHodEl) {
        deptHodEl.textContent = `${overview.activeDepartments ?? overview.totalDepartments ?? 0} / ${overview.totalHods ?? 0}`;
      }
      const hoursEl = document.getElementById("admWorkHours");
      if (hoursEl) {
        hoursEl.textContent = `${Number(overview.totalActualHours || 0).toFixed(1)}h / ${Number(overview.totalPlannedHours || 0).toFixed(1)}h`;
      }
      document.getElementById("admActivities").textContent = String(overview.totalActivities);
      document.getElementById("admNotifications").textContent = String(overview.totalNotifications);

      document.getElementById("adminUsersTable").innerHTML = users
        .map(
          (u) => `
        <div class="note-card">
          <div class="note-card-header">
            <div>
              <strong>${escapeHtml(u.fullName)}</strong> (${escapeHtml(u.email)})
              <span class="badge badge-info" style="margin-left:6px;">${escapeHtml(u.role)}</span>
              <span class="badge ${u.status === "ACTIVE" ? "badge-success" : "badge-danger"}" style="margin-left:6px;">${escapeHtml(u.status)}</span>
            </div>
            ${
              u.userId !== user.userId
                ? `<div class="quick-actions">
                    <button class="btn btn-secondary btn-sm" data-set-status="${u.userId}:ACTIVE">Activate</button>
                    <button class="btn btn-danger btn-sm" data-set-status="${u.userId}:SUSPENDED">Suspend</button>
                  </div>`
                : `<span style="font-size:0.8rem;color:var(--color-muted);">Current Admin</span>`
            }
          </div>
        </div>`
        )
        .join("");

      document.querySelectorAll("[data-set-status]").forEach((btn) => {
        btn.addEventListener("click", async () => {
          const [id, nextStatus] = btn.getAttribute("data-set-status").split(":");
          await updateAdminUserStatus(id, nextStatus);
          await load();
        });
      });

      document.getElementById("auditLogsList").innerHTML = (logs.content || [])
        .map(
          (l) => `
        <div style="font-size:0.82rem;padding:6px 0;border-bottom:1px solid var(--color-border);">
          <strong>${escapeHtml(l.eventType)}</strong> · Actor: ${l.actorUserId ?? "-"} · ${escapeHtml(l.details || "")}
          <span style="color:var(--color-muted);">(${escapeHtml(new Date(l.createdAt).toLocaleString())})</span>
        </div>`
        )
        .join("");
    } catch (err) {
      alertEl.textContent = err.message;
      alertEl.className = "alert alert-error";
    }
  }

  await load();
}
