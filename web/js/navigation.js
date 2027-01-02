import {
  apiRequest,
  clearSession,
  ensureAuthenticated,
  getCachedUser,
  registerServiceWorker,
  setSession
} from "../services/api.js";
import { listCategories } from "../services/activity-api.js";
import { fetchNotifications, markNotificationDelivered } from "../services/notifications-api.js";
import { localDb } from "../storage/local-db.js";
import { syncEngine } from "../storage/sync-queue.js";
import { initSeamlessRouter, navigateTo } from "./router.js";
import { escapeHtml } from "./validation.js";

const NAV_ICONS = {
  dashboard: '<path d="M3 13h8V3H3v10zm0 8h8v-6H3v6zm10 0h8V11h-8v10zm0-18v6h8V3h-8z"/>',
  "admin-dashboard": '<path d="M3 13h8V3H3v10zm0 8h8v-6H3v6zm10 0h8V11h-8v10zm0-18v6h8V3h-8z"/>',
  "principal-dashboard": '<path d="M3 13h8V3H3v10zm0 8h8v-6H3v6zm10 0h8V11h-8v10zm0-18v6h8V3h-8z"/>',
  "hod-dashboard": '<path d="M3 13h8V3H3v10zm0 8h8v-6H3v6zm10 0h8V11h-8v10zm0-18v6h8V3h-8z"/>',
  departments: '<path d="M12 3L2 9l10 6 10-6-10-6zm0 14.2L4 12.4v4.6l8 4.8 8-4.8v-4.6l-8 4.8z"/>',
  users: '<path d="M16 11c1.66 0 2.99-1.34 2.99-3S17.66 5 16 5s-3 1.34-3 3 1.34 3 3 3zm-8 0c1.66 0 2.99-1.34 2.99-3S9.66 5 8 5 5 6.34 5 8s1.34 3 3 3zm0 2c-2.33 0-7 1.17-7 3.5V19h14v-2.5c0-2.33-4.67-3.5-7-3.5zm8 0c-.29 0-.62.02-.97.05 1.16.84 1.97 1.97 1.97 3.45V19h6v-2.5c0-2.33-4.67-3.5-7-3.5z"/>',
  "erp-reports": '<path d="M3 17h3v-7H3v7zm5 0h3V7H8v10zm5 0h3v-4h-3v4zm5 0h3V4h-3v13z"/>',
  "daily-planner": '<path d="M19 4h-1V2h-2v2H8V2H6v2H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V6a2 2 0 0 0-2-2zm0 16H5V9h14v11z"/>',
  "add-activity": '<path d="M12 2a10 10 0 1 0 10 10A10 10 0 0 0 12 2zm5 11h-4v4h-2v-4H7v-2h4V7h2v4h4z"/>',
  activities: '<path d="M3 6h18v2H3V6zm0 5h18v2H3v-2zm0 5h12v2H3v-2z"/>',
  notes: '<path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8l-6-6zm1 7V3.5L18.5 9H15z"/>',
  calendar: '<path d="M7 11h2v2H7v-2zm4 0h2v2h-2v-2zm4 0h2v2h-2v-2zm4-7h-1V2h-2v2H8V2H6v2H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V6a2 2 0 0 0-2-2zm0 16H5V9h14v11z"/>',
  notifications: '<path d="M12 22a2 2 0 0 0 2-2h-4a2 2 0 0 0 2 2zm6-6v-5a6 6 0 0 0-5-5.91V4a1 1 0 0 0-2 0v1.09A6 6 0 0 0 6 11v5l-2 2v1h16v-1l-2-2z"/>',
  reports: '<path d="M5 9.2h3V19H5V9.2zM10.6 5h2.8v14h-2.8V5zm5.6 8H19v6h-2.8v-6z"/>',
  goals: '<path d="M12 2a10 10 0 1 0 10 10A10 10 0 0 0 12 2zm0 16a6 6 0 1 1 6-6 6 6 0 0 1-6 6zm0-9a3 3 0 1 0 3 3 3 3 0 0 0-3-3z"/>',
  profile: '<path d="M12 12a5 5 0 1 0-5-5 5 5 0 0 0 5 5zm0 2c-4.42 0-8 2.24-8 5v1h16v-1c0-2.76-3.58-5-8-5z"/>',
  settings: '<path d="M19.14 12.94a7.43 7.43 0 0 0 .05-.94 7.43 7.43 0 0 0-.05-.94l2.03-1.58a.5.5 0 0 0 .12-.64l-1.92-3.32a.5.5 0 0 0-.61-.22l-2.39.96a7.14 7.14 0 0 0-1.63-.94l-.36-2.54a.5.5 0 0 0-.49-.42h-3.84a.5.5 0 0 0-.49.42l-.36 2.54a7.14 7.14 0 0 0-1.63.94l-2.39-.96a.5.5 0 0 0-.61.22L2.71 8.84a.5.5 0 0 0 .12.64l2.03 1.58a7.43 7.43 0 0 0-.05.94 7.43 7.43 0 0 0 .05.94l-2.03 1.58a.5.5 0 0 0-.12.64l1.92 3.32a.5.5 0 0 0 .61.22l2.39-.96c.5.39 1.05.71 1.63.94l.36 2.54a.5.5 0 0 0 .49.42h3.84a.5.5 0 0 0 .49-.42l.36-2.54c.58-.23 1.13-.55 1.63-.94l2.39.96a.5.5 0 0 0 .61-.22l1.92-3.32a.5.5 0 0 0-.12-.64zM12 15.5A3.5 3.5 0 1 1 15.5 12 3.5 3.5 0 0 1 12 15.5z"/>',
  admin: '<path d="M12 1L3 5v6c0 5.55 3.84 10.74 9 12 5.16-1.26 9-6.45 9-12V5l-9-4z"/>'
};

export function normalizeRole(role) {
  const upper = String(role || "FACULTY").trim().toUpperCase();
  return upper === "USER" ? "FACULTY" : upper;
}

export function getHomeRouteForRole(role) {
  switch (normalizeRole(role)) {
    case "ADMIN":
      return "/pages/admin-dashboard.html";
    case "PRINCIPAL":
      return "/pages/principal-dashboard.html";
    case "HOD":
      return "/pages/hod-dashboard.html";
    case "FACULTY":
    default:
      return "/pages/dashboard.html";
  }
}

export function getNavItemsForRole(role) {
  const norm = normalizeRole(role);
  const items = [];

  if (norm === "ADMIN") {
    items.push({ href: "/pages/admin-dashboard.html", label: "Admin Dashboard", id: "admin-dashboard" });
    items.push({ href: "/pages/departments.html", label: "Departments", id: "departments" });
    items.push({ href: "/pages/users.html", label: "Users & Faculty", id: "users" });
    items.push({ href: "/pages/erp-reports.html", label: "Work-Hour Reports", id: "erp-reports" });
    items.push({ href: "/pages/admin.html", label: "System & Audit", id: "admin" });
  } else if (norm === "PRINCIPAL") {
    items.push({ href: "/pages/principal-dashboard.html", label: "Principal Dashboard", id: "principal-dashboard" });
    items.push({ href: "/pages/departments.html", label: "Departments", id: "departments" });
    items.push({ href: "/pages/users.html", label: "HOD & Faculty", id: "users" });
    items.push({ href: "/pages/erp-reports.html", label: "Work-Hour Reports", id: "erp-reports" });
  } else if (norm === "HOD") {
    items.push({ href: "/pages/hod-dashboard.html", label: "HOD Dashboard", id: "hod-dashboard" });
    items.push({ href: "/pages/users.html", label: "Department Faculty", id: "users" });
    items.push({ href: "/pages/erp-reports.html", label: "Department Reports", id: "erp-reports" });
  }

  items.push({ href: "/pages/dashboard.html", label: norm === "FACULTY" ? "Faculty Dashboard" : "My Dashboard", id: "dashboard" });
  items.push({ href: "/pages/daily-planner.html", label: "Daily Timetable", id: "daily-planner" });
  items.push({ href: "/pages/add-activity.html", label: "Add Activity", id: "add-activity" });
  items.push({ href: "/pages/daily-planner.html#search", label: "Hourly Activities", id: "activities" });
  items.push({ href: "/pages/notes.html", label: "My Notes", id: "notes" });
  items.push({ href: "/pages/calendar.html", label: "Calendar", id: "calendar" });
  items.push({ href: "/pages/notifications.html", label: "Notifications", id: "notifications" });
  items.push({ href: "/pages/reports.html", label: "Personal Reports", id: "reports" });
  items.push({ href: "/pages/goals.html", label: "Goals & Habits", id: "goals" });
  items.push({ href: "/pages/profile.html", label: "My Profile", id: "profile" });
  items.push({ href: "/pages/settings.html", label: "Settings", id: "settings" });
  return items;
}

let shellListenersBound = false;
let cloudSyncing = false;
let cloudReachable = true;
let retryTimerId = null;

export function applyTheme(theme) {
  const root = document.documentElement;
  if (theme === "DARK") {
    root.setAttribute("data-theme", "DARK");
  } else if (theme === "SYSTEM" && window.matchMedia?.("(prefers-color-scheme: dark)").matches) {
    root.setAttribute("data-theme", "DARK");
  } else {
    root.removeAttribute("data-theme");
  }
  try {
    if (theme) {
      window.localStorage?.setItem("ryw_theme_cache", theme);
    }
  } catch {
    // Ignore storage errors
  }
}

function ensureSidebarBackdrop() {
  const shell = document.querySelector(".app-shell");
  if (!shell) return null;
  let backdrop = document.getElementById("sidebarBackdrop");
  if (!backdrop) {
    backdrop = document.createElement("div");
    backdrop.id = "sidebarBackdrop";
    backdrop.className = "sidebar-backdrop";
    backdrop.setAttribute("aria-hidden", "true");
    shell.appendChild(backdrop);
  }
  return backdrop;
}

function setMobileDrawerOpen(isOpen) {
  const sidebar = document.getElementById("appSidebar");
  const backdrop = ensureSidebarBackdrop();
  const menuBtn = document.getElementById("mobileMenuBtn");
  if (sidebar) {
    sidebar.classList.toggle("open", Boolean(isOpen));
  }
  if (backdrop) {
    backdrop.classList.toggle("open", Boolean(isOpen));
  }
  if (menuBtn) {
    menuBtn.setAttribute("aria-expanded", String(Boolean(isOpen)));
  }
}

function ensureFooterMounted() {
  const mainArea = document.querySelector(".main-area");
  if (!mainArea || document.getElementById("appFooter")) return;
  const footer = document.createElement("footer");
  footer.id = "appFooter";
  footer.className = "app-footer";
  footer.innerHTML = `
    <span><strong>RecordYourWork</strong> · Role-Based Faculty Work Hour Management System</span>
    <span>Local-First Instant App &amp; Background Cloud Sync</span>
  `;
  mainArea.appendChild(footer);
}

function formatDepartmentLabel(user) {
  if (user.departmentCode && user.departmentName) {
    return `${user.departmentCode} · ${user.departmentName}`;
  }
  if (user.departmentName || user.departmentCode) {
    return user.departmentCode || user.departmentName;
  }
  const role = normalizeRole(user.role);
  if (role === "ADMIN") return "System-Wide Administration";
  if (role === "PRINCIPAL") return "Institution-Wide";
  return "Unassigned Department";
}

function renderSidebarContent(sidebar, user, activeNavId) {
  const role = normalizeRole(user.role);
  const navItems = getNavItemsForRole(role);
  const deptLabel = formatDepartmentLabel(user);

  sidebar.innerHTML = `
    <div class="brand">
      <img src="/assets/icons/brand-photo.jpg" alt="RecordYourWork logo" decoding="async" />
      <span>RecordYourWork</span>
    </div>
    <ul class="nav-list" role="navigation" aria-label="Main Navigation">
      ${navItems
        .map(
          (item) => `
        <li>
          <a class="nav-link ${item.id === activeNavId ? "active" : ""}" data-nav-id="${item.id}" href="${item.href}">
            <span class="nav-link-inner">
              <svg class="nav-icon" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">${NAV_ICONS[item.id] || ""}</svg>
              <span>${escapeHtml(item.label)}</span>
            </span>
            ${item.id === "notifications" ? `<span id="notifNavBadge" class="nav-tag hidden">0</span>` : ""}
          </a>
        </li>`
        )
        .join("")}
    </ul>
    <div class="sidebar-footer">
      <div class="sidebar-role-card">
        <div style="display:flex;justify-content:space-between;align-items:center;gap:6px;margin-bottom:4px;">
          <span style="font-size:0.84rem;font-weight:700;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${escapeHtml(user.fullName)}</span>
          <span class="role-pill ${escapeHtml(role)}">${escapeHtml(role)}</span>
        </div>
        <div style="font-size:0.74rem;color:var(--color-muted);">${escapeHtml(deptLabel)}</div>
        ${user.employeeId ? `<div style="font-size:0.7rem;color:var(--color-muted);">ID: ${escapeHtml(user.employeeId)}</div>` : ""}
      </div>
      <div style="display:flex;gap:6px;">
        <button id="quickThemeBtn" type="button" class="btn btn-ghost btn-sm" style="flex:1;">
          ${(user.theme || "LIGHT") === "DARK" ? "Light Mode" : "Dark Mode"}
        </button>
        <button id="logoutBtn" type="button" class="btn btn-ghost btn-sm" style="flex:1;">Sign Out</button>
      </div>
    </div>
  `;
  sidebar.dataset.mounted = "true";
  sidebar.dataset.mountedRole = role;
  sidebar.dataset.mountedUserId = String(user.userId || "");
  ensureSidebarBackdrop();
}

export async function initAppShell(activeNavId, { allowedRoles = null } = {}) {
  registerServiceWorker();
  const user = await ensureAuthenticated();
  if (!user) return null;

  const normRole = normalizeRole(user.role);
  if (Array.isArray(allowedRoles) && allowedRoles.length > 0 && !allowedRoles.includes(normRole)) {
    const homeRoute = getHomeRouteForRole(normRole);
    await navigateTo(homeRoute, { replace: true });
    return null;
  }

  applyTheme(user.theme || "LIGHT");
  void localDb.setMeta("currentUser", user).catch(() => null);
  if (user.userId != null) {
    void localDb.setMeta("lastUserId", user.userId).catch(() => null);
  }

  const sidebar = document.getElementById("appSidebar");
  const alreadyMounted =
    sidebar &&
    sidebar.dataset.mounted === "true" &&
    sidebar.dataset.mountedRole === normRole &&
    sidebar.dataset.mountedUserId === String(user.userId || "");

  if (sidebar && !alreadyMounted) {
    renderSidebarContent(sidebar, user, activeNavId);
  } else if (sidebar) {
    sidebar.querySelectorAll(".nav-link[data-nav-id]").forEach((link) => {
      link.classList.toggle("active", link.getAttribute("data-nav-id") === activeNavId);
    });
    setMobileDrawerOpen(false);
  }

  ensureFooterMounted();

  if (!shellListenersBound) {
    shellListenersBound = true;
    const backdrop = ensureSidebarBackdrop();
    if (backdrop) {
      backdrop.addEventListener("click", () => setMobileDrawerOpen(false));
    }

    document.addEventListener("click", (event) => {
      const btn = event.target?.closest?.("#mobileMenuBtn");
      if (btn) {
        event.stopPropagation();
        const currentSidebar = document.getElementById("appSidebar");
        const isOpen = currentSidebar?.classList.contains("open");
        setMobileDrawerOpen(!isOpen);
        return;
      }
      const themeBtn = event.target?.closest?.("#quickThemeBtn");
      if (themeBtn) {
        void handleQuickThemeToggle(themeBtn, user);
        return;
      }
      const logoutTarget = event.target?.closest?.("#logoutBtn");
      if (logoutTarget) {
        void handleLogout();
        return;
      }
      const currentSidebar = document.getElementById("appSidebar");
      if (currentSidebar?.classList.contains("open") && !currentSidebar.contains(event.target)) {
        setMobileDrawerOpen(false);
      }
    });

    document.addEventListener("keydown", (event) => {
      if (event.key === "Escape") {
        setMobileDrawerOpen(false);
      }
    });

    window.addEventListener("ryw:auth-expired", () => {
      window.location.href = "/pages/login.html";
    });

    setupSyncBadge(user);
    void checkHourlyNotifications(user);
    initSeamlessRouter();
  }

  return getCachedUser() || user;
}

async function handleQuickThemeToggle(quickThemeBtn, fallbackUser) {
  const currentDark = document.documentElement.getAttribute("data-theme") === "DARK";
  const nextTheme = currentDark ? "LIGHT" : "DARK";
  applyTheme(nextTheme);
  quickThemeBtn.textContent = nextTheme === "DARK" ? "Light Mode" : "Dark Mode";
  const current = getCachedUser() || fallbackUser;
  const optimisticUser = { ...current, theme: nextTheme };
  setSession({ user: optimisticUser });
  await syncEngine.enqueueAction({
    actionType: "USER_PROFILE_UPDATE",
    dedupeKey: "user-profile-theme",
    payload: { theme: nextTheme }
  });
}

async function handleLogout() {
  try {
    await apiRequest("/api/auth/logout", { method: "POST", body: {}, timeoutMs: 4000 });
  } catch {
    // Clear local session regardless of connectivity
  }
  clearSession({ clearPersistent: true });
  window.location.href = "/pages/login.html";
}

async function checkHourlyNotifications(user) {
  if (user.notificationEnabled === false || !navigator.onLine) return;
  try {
    const summary = await fetchNotifications(0, 5);
    await localDb.setCache(`notifications:${user.userId}`, summary);
    const badge = document.getElementById("notifNavBadge");
    if (badge) {
      if (summary.unreadCount > 0) {
        badge.textContent = String(summary.unreadCount);
        badge.classList.remove("hidden");
      } else {
        badge.classList.add("hidden");
      }
    }
    const newlyScheduled = (summary.pendingDelivery || []).filter((n) => n.deliveryStatus === "SCHEDULED");
    for (const n of newlyScheduled) {
      if (typeof Notification !== "undefined" && Notification.permission === "granted") {
        new Notification(n.title || "RecordYourWork Hourly Reminder", { body: n.message || "" });
      }
      await markNotificationDelivered(n.notificationId).catch(() => null);
    }
  } catch {
    // Ignore when offline or server waking
  }
}

async function warmCategoriesInBackground() {
  try {
    const cats = await listCategories();
    if (Array.isArray(cats) && cats.length > 0) {
      await localDb.saveCategories(cats);
    }
  } catch {
    // Keep cached categories
  }
}

async function setupSyncBadge(user) {
  const updatePill = async () => {
    const pill = document.getElementById("syncStatusPill");
    if (!pill) return;
    const online = navigator.onLine;
    const summary = await syncEngine.getSyncSummary();
    if (!online) {
      pill.textContent = summary.totalQueued > 0
        ? `Offline · ${summary.totalQueued} queued`
        : "Offline · Local Ready";
      pill.className = "badge badge-warning";
    } else if (summary.conflictCount > 0) {
      pill.textContent = `${summary.conflictCount} Sync Conflict(s)`;
      pill.className = "badge badge-danger";
    } else if (cloudSyncing) {
      pill.textContent = summary.totalQueued > 0
        ? `Syncing ${summary.totalQueued} item(s)...`
        : "Syncing cloud...";
      pill.className = "badge badge-info";
    } else if (!cloudReachable) {
      pill.textContent = summary.totalQueued > 0
        ? `Cloud waking · ${summary.totalQueued} queued`
        : "Cloud waking · Local Ready";
      pill.className = "badge badge-warning";
    } else if (summary.pendingCount + summary.failedCount > 0) {
      pill.textContent = `Queued (${summary.pendingCount + summary.failedCount})`;
      pill.className = "badge badge-info";
    } else {
      pill.textContent = "Online · Synced";
      pill.className = "badge badge-success";
    }
  };

  async function runBackgroundSync({ forceRetry = true } = {}) {
    if (!navigator.onLine) {
      cloudSyncing = false;
      await updatePill();
      return;
    }
    cloudSyncing = true;
    await updatePill();
    try {
      const res = await syncEngine.triggerBackgroundSync({ forceRetry });
      const summary = await syncEngine.getSyncSummary();
      const hadPull = Boolean(res && res.pulled);
      cloudReachable = hadPull || summary.failedCount === 0;
      if (hadPull) {
        void warmCategoriesInBackground();
      }
      if (!cloudReachable) {
        scheduleRetry();
      }
    } catch {
      cloudReachable = false;
      scheduleRetry();
    } finally {
      cloudSyncing = false;
      await updatePill();
    }
  }

  function scheduleRetry() {
    clearTimeout(retryTimerId);
    if (!navigator.onLine) return;
    retryTimerId = setTimeout(() => {
      if (navigator.onLine && document.visibilityState === "visible") {
        void runBackgroundSync({ forceRetry: true });
      }
    }, 12000);
  }

  await updatePill();
  void runBackgroundSync({ forceRetry: true });

  window.addEventListener("ryw:sync-status", (e) => {
    if (e.detail?.state === "syncing") {
      cloudSyncing = true;
    } else if (e.detail?.state === "idle") {
      cloudSyncing = false;
      cloudReachable = Boolean(e.detail?.pulled) || e.detail?.failed === 0;
    }
    void updatePill();
  });

  window.addEventListener("online", () => {
    cloudReachable = true;
    void runBackgroundSync({ forceRetry: true });
    void checkHourlyNotifications(getCachedUser() || user);
  });

  window.addEventListener("offline", () => {
    clearTimeout(retryTimerId);
    cloudSyncing = false;
    void updatePill();
  });

  document.addEventListener("visibilitychange", () => {
    if (document.visibilityState === "visible" && navigator.onLine) {
      void runBackgroundSync({ forceRetry: true });
    }
  });

  setInterval(() => {
    if (document.visibilityState === "visible" && navigator.onLine) {
      void runBackgroundSync({ forceRetry: false });
    }
  }, 45000);
}
