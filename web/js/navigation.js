import { apiRequest, clearSession, ensureAuthenticated, getCachedUser, setSession } from "../services/api.js";
import { fetchNotifications, markNotificationDelivered } from "../services/notifications-api.js";
import { localDb } from "../storage/local-db.js";
import { syncEngine } from "../storage/sync-queue.js";
import { initSeamlessRouter } from "./router.js";
import { escapeHtml } from "./validation.js";

const NAV_ICONS = {
  dashboard: '<path d="M3 13h8V3H3v10zm0 8h8v-6H3v6zm10 0h8V11h-8v10zm0-18v6h8V3h-8z"/>',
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

const NAV_ITEMS = [
  { href: "/pages/dashboard.html", label: "Dashboard", id: "dashboard" },
  { href: "/pages/daily-planner.html", label: "Daily Planner", id: "daily-planner" },
  { href: "/pages/add-activity.html", label: "Add Activity", id: "add-activity" },
  { href: "/pages/daily-planner.html#search", label: "Hourly Activities", id: "activities" },
  { href: "/pages/notes.html", label: "My Notes", id: "notes" },
  { href: "/pages/calendar.html", label: "Calendar", id: "calendar" },
  { href: "/pages/notifications.html", label: "Notifications", id: "notifications" },
  { href: "/pages/reports.html", label: "Productivity Reports", id: "reports" },
  { href: "/pages/goals.html", label: "Goals & Habits", id: "goals" },
  { href: "/pages/profile.html", label: "My Profile", id: "profile" },
  { href: "/pages/settings.html", label: "Settings", id: "settings" }
];

let shellListenersBound = false;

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
    <span><strong>RecordYourWork</strong> · Smart Daily Planner &amp; Hourly Productivity Tracker</span>
    <span>Offline-First IndexedDB &amp; Cloud Sync</span>
  `;
  mainArea.appendChild(footer);
}

export async function initAppShell(activeNavId) {
  registerServiceWorker();
  const user = await ensureAuthenticated();
  if (!user) return null;

  applyTheme(user.theme || "LIGHT");
  await localDb.setMeta("currentUser", user);

  const sidebar = document.getElementById("appSidebar");
  const alreadyMounted = sidebar && sidebar.dataset.mounted === "true";

  if (sidebar && !alreadyMounted) {
    const navItems = [...NAV_ITEMS];
    if (user.role === "ADMIN") {
      navItems.push({ href: "/pages/admin.html", label: "Administration", id: "admin" });
    }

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
        <div style="font-size:0.85rem;font-weight:600;">${escapeHtml(user.fullName)}</div>
        <div style="font-size:0.75rem;color:var(--color-muted);">${escapeHtml(user.timezone || "Asia/Kolkata")}</div>
        <div style="display:flex;gap:6px;">
          <button id="quickThemeBtn" type="button" class="btn btn-ghost btn-sm" style="flex:1;">
            ${(user.theme || "LIGHT") === "DARK" ? "Light Mode" : "Dark Mode"}
          </button>
          <button id="logoutBtn" type="button" class="btn btn-ghost btn-sm" style="flex:1;">Sign Out</button>
        </div>
      </div>
    `;
    sidebar.dataset.mounted = "true";
    ensureSidebarBackdrop();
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

    const quickThemeBtn = document.getElementById("quickThemeBtn");
    if (quickThemeBtn) {
      quickThemeBtn.addEventListener("click", async () => {
        const currentDark = document.documentElement.getAttribute("data-theme") === "DARK";
        const nextTheme = currentDark ? "LIGHT" : "DARK";
        applyTheme(nextTheme);
        quickThemeBtn.textContent = nextTheme === "DARK" ? "Light Mode" : "Dark Mode";
        try {
          const updated = await apiRequest("/api/users/me", { method: "PUT", body: { theme: nextTheme } });
          setSession({ user: updated });
        } catch {
          // Offline theme switch still applies locally
        }
      });
    }

    const logoutBtn = document.getElementById("logoutBtn");
    if (logoutBtn) {
      logoutBtn.addEventListener("click", async () => {
        try {
          await apiRequest("/api/auth/logout", { method: "POST", body: {} });
        } catch {
          // Clear local session regardless of connectivity
        }
        clearSession();
        window.location.href = "/pages/login.html";
      });
    }

    setupSyncBadge();
    checkHourlyNotifications(user);
    initSeamlessRouter();
  }

  return getCachedUser() || user;
}

async function checkHourlyNotifications(user) {
  if (user.notificationEnabled === false || !navigator.onLine) return;
  try {
    const summary = await fetchNotifications(0, 5);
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
    // Ignore when offline
  }
}

async function setupSyncBadge() {
  const pill = document.getElementById("syncStatusPill");
  const updatePill = async () => {
    if (!pill) return;
    const online = navigator.onLine;
    const summary = await syncEngine.getSyncSummary();
    if (!online) {
      pill.textContent = `Offline (${summary.totalQueued} queued)`;
      pill.className = "badge badge-warning";
    } else if (summary.conflictCount > 0) {
      pill.textContent = `${summary.conflictCount} Sync Conflict(s)`;
      pill.className = "badge badge-danger";
    } else if (summary.pendingCount + summary.failedCount > 0) {
      pill.textContent = `Syncing ${summary.pendingCount + summary.failedCount} item(s)...`;
      pill.className = "badge badge-info";
    } else {
      pill.textContent = "Online · Synced";
      pill.className = "badge badge-success";
    }
  };

  await updatePill();
  window.addEventListener("online", async () => {
    await syncEngine.flushSyncQueue({ forceRetry: true });
    await syncEngine.pullServerChanges().catch(() => null);
    await updatePill();
  });
  window.addEventListener("offline", updatePill);
  setInterval(updatePill, 15000);
}

function registerServiceWorker() {
  if (
    "serviceWorker" in navigator &&
    (location.protocol === "https:" || location.hostname === "localhost" || location.hostname === "127.0.0.1")
  ) {
    navigator.serviceWorker.register("/service-worker.js").catch(() => undefined);
  }
}
