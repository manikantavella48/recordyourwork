const ROUTE_LOADERS = {
  "/pages/admin-dashboard.html": async () => (await import("./erp-dashboard.js")).initAdminDashboardPage(),
  "/pages/principal-dashboard.html": async () => (await import("./erp-dashboard.js")).initPrincipalDashboardPage(),
  "/pages/hod-dashboard.html": async () => (await import("./erp-dashboard.js")).initHodDashboardPage(),
  "/pages/departments.html": async () => (await import("./departments.js")).initDepartmentsPage(),
  "/pages/users.html": async () => (await import("./users-management.js")).initUsersManagementPage(),
  "/pages/erp-reports.html": async () => (await import("./erp-reports.js")).initErpReportsPage(),
  "/pages/dashboard.html": async () => (await import("./dashboard.js")).initDashboardPage(),
  "/pages/daily-planner.html": async () => (await import("./timetable.js")).initDailyPlannerPage(),
  "/pages/add-activity.html": async () => (await import("./activity.js")).initAddActivityPage(),
  "/pages/edit-activity.html": async () => (await import("./activity.js")).initEditActivityPage(),
  "/pages/activity-details.html": async () => (await import("./activity.js")).initActivityDetailsPage(),
  "/pages/notes.html": async () => (await import("./notes-overview.js")).initNotesOverviewPage(),
  "/pages/calendar.html": async () => (await import("./calendar-view.js")).initCalendarPage(),
  "/pages/notifications.html": async () => (await import("./notifications.js")).initNotificationsPage(),
  "/pages/reports.html": async () => (await import("./reports.js")).initReportsPage(),
  "/pages/goals.html": async () => (await import("./goals-habits.js")).initGoalsHabitsPage(),
  "/pages/profile.html": async () => (await import("./auth.js")).initProfilePage(),
  "/pages/settings.html": async () => (await import("./auth.js")).initSettingsPage(),
  "/pages/admin.html": async () => (await import("./admin.js")).initAdminPage()
};

const SCROLL_MAP_KEY = "ryw_scroll_positions_v1";
const PREFETCH_TTL_MS = 30000;
const MAX_PREFETCH_ENTRIES = 15;

const prefetchCache = new Map();
const prefetchInFlight = new Map();
let cleanups = [];
let routerMounted = false;
let isNavigating = false;
let progressTimer = null;

function createNavId() {
  return `nav-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;
}

export function registerPageCleanup(fn) {
  if (typeof fn === "function") {
    cleanups.push(fn);
  }
}

export function runPageCleanups() {
  const list = cleanups;
  cleanups = [];
  for (const fn of list) {
    try {
      fn();
    } catch {
      // Ignore cleanup errors
    }
  }
}

export function getSkeletonHtml(kind = "list") {
  if (kind === "cards") {
    return `
      <div class="skeleton skeleton-card"></div>
      <div class="skeleton skeleton-card"></div>
      <div class="skeleton skeleton-card"></div>
    `;
  }
  return `
    <div class="skeleton skeleton-line medium"></div>
    <div class="skeleton skeleton-line"></div>
    <div class="skeleton skeleton-line short"></div>
  `;
}

function getProgressBar() {
  let bar = document.getElementById("ryw-nav-progress");
  if (!bar) {
    bar = document.createElement("div");
    bar.id = "ryw-nav-progress";
    bar.setAttribute("aria-hidden", "true");
    document.body.appendChild(bar);
  }
  return bar;
}

function startProgressBar() {
  const bar = getProgressBar();
  clearTimeout(progressTimer);
  bar.classList.add("active");
  bar.style.transform = "scaleX(0.22)";
  progressTimer = setTimeout(() => {
    if (bar.classList.contains("active")) {
      bar.style.transform = "scaleX(0.76)";
    }
  }, 80);
}

function finishProgressBar() {
  const bar = getProgressBar();
  clearTimeout(progressTimer);
  bar.style.transform = "scaleX(1)";
  progressTimer = setTimeout(() => {
    bar.classList.remove("active");
    bar.style.transform = "scaleX(0)";
  }, 220);
}

function loadScrollMap() {
  try {
    return JSON.parse(window.sessionStorage?.getItem(SCROLL_MAP_KEY) || "{}");
  } catch {
    return {};
  }
}

function saveScrollPosition(navId, y) {
  if (!navId || !window.sessionStorage) return;
  try {
    const map = loadScrollMap();
    map[navId] = y;
    const keys = Object.keys(map);
    if (keys.length > 40) {
      delete map[keys[0]];
    }
    window.sessionStorage.setItem(SCROLL_MAP_KEY, JSON.stringify(map));
  } catch {
    // Ignore storage quota errors
  }
}

function getSavedScrollPosition(navId) {
  if (!navId) return 0;
  const map = loadScrollMap();
  return typeof map[navId] === "number" ? map[navId] : 0;
}

function isRouteSupported(pathname) {
  return Object.prototype.hasOwnProperty.call(ROUTE_LOADERS, pathname);
}

function shouldInterceptAnchor(anchor, event) {
  if (!anchor || event.defaultPrevented) return false;
  if (event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return false;
  if (anchor.hasAttribute("download") || (anchor.target && anchor.target !== "_self")) return false;

  const rawHref = anchor.getAttribute("href");
  if (!rawHref || rawHref.startsWith("#") || rawHref.startsWith("mailto:") || rawHref.startsWith("tel:")) {
    return false;
  }

  let parsed;
  try {
    parsed = new URL(anchor.href, window.location.href);
  } catch {
    return false;
  }
  if (parsed.origin !== window.location.origin) return false;
  return isRouteSupported(parsed.pathname);
}

export async function prefetchUrl(rawUrl) {
  if (typeof navigator !== "undefined" && navigator.connection?.saveData) {
    return null;
  }
  let parsed;
  try {
    parsed = new URL(rawUrl, window.location.href);
  } catch {
    return null;
  }
  if (parsed.origin !== window.location.origin || !isRouteSupported(parsed.pathname)) {
    return null;
  }
  const cacheKey = `${parsed.pathname}${parsed.search}`;
  const cached = prefetchCache.get(cacheKey);
  if (cached && Date.now() - cached.ts < PREFETCH_TTL_MS) {
    return cached.html;
  }
  if (prefetchInFlight.has(cacheKey)) {
    return prefetchInFlight.get(cacheKey);
  }

  const promise = fetch(cacheKey, { credentials: "same-origin", priority: "low" })
    .then((res) => (res.ok && (res.headers.get("content-type") || "").includes("text/html") ? res.text() : null))
    .then((html) => {
      if (html) {
        if (prefetchCache.size >= MAX_PREFETCH_ENTRIES) {
          const oldestKey = prefetchCache.keys().next().value;
          prefetchCache.delete(oldestKey);
        }
        prefetchCache.set(cacheKey, { html, ts: Date.now() });
      }
      return html;
    })
    .catch(() => null)
    .finally(() => prefetchInFlight.delete(cacheKey));

  prefetchInFlight.set(cacheKey, promise);
  return promise;
}

async function fetchPageHtml(urlObj) {
  const cacheKey = `${urlObj.pathname}${urlObj.search}`;
  const cached = prefetchCache.get(cacheKey);
  if (cached && Date.now() - cached.ts < PREFETCH_TTL_MS) {
    return cached.html;
  }
  const response = await fetch(cacheKey, { credentials: "same-origin" });
  if (!response.ok) {
    throw new Error(`HTTP ${response.status}`);
  }
  const html = await response.text();
  prefetchCache.set(cacheKey, { html, ts: Date.now() });
  return html;
}

async function ensureTargetStylesLoaded(targetDoc) {
  const existingHrefs = new Set(
    Array.from(document.head.querySelectorAll('link[rel="stylesheet"]')).map((l) =>
      new URL(l.href, window.location.href).pathname
    )
  );

  const pendingLoads = [];
  for (const link of targetDoc.head.querySelectorAll('link[rel="stylesheet"]')) {
    const pathname = new URL(link.getAttribute("href"), window.location.href).pathname;
    if (!existingHrefs.has(pathname)) {
      const clone = document.createElement("link");
      clone.rel = "stylesheet";
      clone.href = pathname;
      pendingLoads.push(
        new Promise((resolve) => {
          const timer = setTimeout(resolve, 1500);
          clone.addEventListener("load", () => {
            clearTimeout(timer);
            resolve();
          });
          clone.addEventListener("error", () => {
            clearTimeout(timer);
            resolve();
          });
        })
      );
      const responsiveLink = Array.from(document.head.querySelectorAll('link[rel="stylesheet"]')).find(
        (l) => new URL(l.href, window.location.href).pathname === "/css/responsive.css"
      );
      if (responsiveLink && responsiveLink.parentNode === document.head) {
        document.head.insertBefore(clone, responsiveLink);
      } else {
        document.head.appendChild(clone);
      }
      existingHrefs.add(pathname);
    }
  }
  if (pendingLoads.length > 0) {
    await Promise.all(pendingLoads);
  }
}

function updateSidebarActiveState(urlObj) {
  const sidebar = document.getElementById("appSidebar");
  if (!sidebar) return;

  sidebar.querySelectorAll(".nav-link.is-loading").forEach((el) => el.classList.remove("is-loading"));
  sidebar.classList.remove("open");
  document.getElementById("sidebarBackdrop")?.classList.remove("open");
  document.getElementById("mobileMenuBtn")?.setAttribute("aria-expanded", "false");

  let activeId = null;
  if (urlObj.pathname === "/pages/daily-planner.html" && urlObj.hash === "#search") {
    activeId = "activities";
  } else {
    const byPath = {
      "/pages/admin-dashboard.html": "admin-dashboard",
      "/pages/principal-dashboard.html": "principal-dashboard",
      "/pages/hod-dashboard.html": "hod-dashboard",
      "/pages/departments.html": "departments",
      "/pages/users.html": "users",
      "/pages/erp-reports.html": "erp-reports",
      "/pages/dashboard.html": "dashboard",
      "/pages/daily-planner.html": "daily-planner",
      "/pages/add-activity.html": "add-activity",
      "/pages/edit-activity.html": "daily-planner",
      "/pages/activity-details.html": "daily-planner",
      "/pages/notes.html": "notes",
      "/pages/calendar.html": "calendar",
      "/pages/notifications.html": "notifications",
      "/pages/reports.html": "reports",
      "/pages/goals.html": "goals",
      "/pages/profile.html": "profile",
      "/pages/settings.html": "settings",
      "/pages/admin.html": "admin"
    };
    activeId = byPath[urlObj.pathname] || null;
  }

  sidebar.querySelectorAll(".nav-link[data-nav-id]").forEach((link) => {
    link.classList.toggle("active", link.getAttribute("data-nav-id") === activeId);
  });
}

function applyPostNavScroll(urlObj, restoreScrollY) {
  if (typeof restoreScrollY === "number") {
    window.scrollTo(0, restoreScrollY);
    requestAnimationFrame(() => window.scrollTo(0, restoreScrollY));
    return;
  }
  if (urlObj.hash) {
    if (urlObj.hash === "#search") {
      const searchEl = document.getElementById("searchQuery");
      if (searchEl) {
        searchEl.focus({ preventScroll: false });
        return;
      }
    }
    const target = document.getElementById(urlObj.hash.slice(1));
    if (target) {
      target.scrollIntoView({ behavior: "smooth", block: "start" });
      return;
    }
  }
  window.scrollTo(0, 0);
}

async function performNavigation(rawUrl, { replace = false, isPopState = false, clickedEl = null, restoreScrollY = null } = {}) {
  const targetUrl = new URL(rawUrl, window.location.href);
  const currentUrl = new URL(window.location.href);

  // Same document + search query, just hash jump
  if (!isPopState && targetUrl.pathname === currentUrl.pathname && targetUrl.search === currentUrl.search && targetUrl.hash) {
    if (targetUrl.hash !== currentUrl.hash) {
      history.pushState({ rywNav: true, navId: createNavId(), url: targetUrl.href }, "", targetUrl.href);
    }
    updateSidebarActiveState(targetUrl);
    applyPostNavScroll(targetUrl, null);
    return;
  }

  if (!isRouteSupported(targetUrl.pathname)) {
    window.location.assign(targetUrl.href);
    return;
  }

  if (isNavigating) {
    return;
  }

  isNavigating = true;
  const shell = document.querySelector(".app-shell");
  if (shell) shell.setAttribute("aria-busy", "true");
  if (clickedEl && clickedEl.classList.contains("nav-link")) {
    clickedEl.classList.add("is-loading");
  }

  if (!isPopState && history.state?.navId) {
    saveScrollPosition(history.state.navId, window.scrollY);
  }

  const currentMain = document.querySelector("main.content-container");
  if (currentMain) {
    currentMain.classList.add("is-leaving");
  }
  startProgressBar();

  try {
    const html = await fetchPageHtml(targetUrl);
    const parser = new DOMParser();
    const targetDoc = parser.parseFromString(html, "text/html");
    const nextMain = targetDoc.querySelector("main.content-container");
    if (!nextMain) {
      window.location.assign(targetUrl.href);
      return;
    }

    await ensureTargetStylesLoaded(targetDoc);

    runPageCleanups();

    const swapContent = () => {
      document.title = targetDoc.title || document.title;
      const nextTopbarLabel = targetDoc.querySelector(".topbar-left strong")?.textContent;
      const currentTopbarLabel = document.querySelector(".topbar-left strong");
      if (nextTopbarLabel && currentTopbarLabel) {
        currentTopbarLabel.textContent = nextTopbarLabel;
      }

      const mainTarget = document.querySelector("main.content-container");
      if (mainTarget) {
        const imported = document.importNode(nextMain, true);
        imported.classList.add("is-entering");
        mainTarget.replaceWith(imported);
      }

      if (!isPopState) {
        const nextState = { rywNav: true, navId: createNavId(), url: targetUrl.href };
        if (replace) {
          history.replaceState(nextState, "", targetUrl.href);
        } else {
          history.pushState(nextState, "", targetUrl.href);
        }
      }
      updateSidebarActiveState(targetUrl);
    };

    if (typeof document.startViewTransition === "function" && !window.matchMedia?.("(prefers-reduced-motion: reduce)").matches) {
      const vt = document.startViewTransition(swapContent);
      vt.updateCallbackDone?.catch(() => undefined);
      vt.ready?.catch(() => undefined);
      await vt.finished.catch(() => undefined);
    } else {
      swapContent();
    }

    const initFn = ROUTE_LOADERS[targetUrl.pathname];
    if (initFn) {
      await initFn();
    }
    applyPostNavScroll(targetUrl, restoreScrollY);
  } catch {
    window.location.assign(targetUrl.href);
  } finally {
    isNavigating = false;
    if (shell) shell.removeAttribute("aria-busy");
    if (clickedEl) clickedEl.classList.remove("is-loading");
    finishProgressBar();
  }
}

export async function navigateTo(rawUrl, options = {}) {
  if (!routerMounted) {
    window.location.assign(rawUrl);
    return;
  }
  await performNavigation(rawUrl, options);
}

export function initSeamlessRouter() {
  if (routerMounted) return;
  routerMounted = true;

  if ("scrollRestoration" in history) {
    history.scrollRestoration = "manual";
  }

  if (!history.state || !history.state.rywNav) {
    history.replaceState(
      { rywNav: true, navId: createNavId(), url: window.location.href },
      "",
      window.location.href
    );
  }

  document.addEventListener("click", (event) => {
    const anchor = event.target.closest?.("a[href]");
    if (!shouldInterceptAnchor(anchor, event)) return;
    event.preventDefault();
    performNavigation(anchor.href, { clickedEl: anchor });
  });

  const prefetchHandler = (event) => {
    const anchor = event.target.closest?.("a[href]");
    if (!anchor) return;
    const rawHref = anchor.getAttribute("href");
    if (!rawHref || rawHref.startsWith("#")) return;
    prefetchUrl(anchor.href);
  };
  document.addEventListener("pointerenter", prefetchHandler, true);
  document.addEventListener("focusin", prefetchHandler, true);

  let activeNavId = history.state?.navId;
  window.addEventListener("popstate", (event) => {
    if (activeNavId) {
      saveScrollPosition(activeNavId, window.scrollY);
    }
    const targetNavId = event.state?.navId;
    activeNavId = targetNavId;
    const restoreY = getSavedScrollPosition(targetNavId);
    performNavigation(window.location.href, { isPopState: true, restoreScrollY: restoreY });
  });

  window.addEventListener("beforeunload", () => {
    if (history.state?.navId) {
      saveScrollPosition(history.state.navId, window.scrollY);
    }
  });

  // Idle-prefetch primary modules for instant switching
  const scheduleIdle = window.requestIdleCallback || ((cb) => setTimeout(cb, 900));
  scheduleIdle(() => {
    for (const path of [
      "/pages/dashboard.html",
      "/pages/daily-planner.html",
      "/pages/calendar.html",
      "/pages/reports.html",
      "/pages/notes.html"
    ]) {
      if (path !== window.location.pathname) {
        prefetchUrl(path);
      }
    }
  });
}
