const CACHE_NAME = "ryw-static-v15";
const STATIC_ASSETS = [
  "/",
  "/index.html",
  "/manifest.json",
  "/assets/icons/logo.svg",
  "/assets/icons/brand-photo.jpg",
  "/pages/login.html",
  "/pages/register.html",
  "/pages/dashboard.html",
  "/pages/daily-planner.html",
  "/pages/add-activity.html",
  "/pages/edit-activity.html",
  "/pages/activity-details.html",
  "/pages/notes.html",
  "/pages/calendar.html",
  "/pages/notifications.html",
  "/pages/reports.html",
  "/pages/goals.html",
  "/pages/profile.html",
  "/pages/settings.html",
  "/pages/admin.html",
  "/pages/admin-dashboard.html",
  "/pages/principal-dashboard.html",
  "/pages/hod-dashboard.html",
  "/pages/departments.html",
  "/pages/users.html",
  "/pages/erp-reports.html",
  "/css/style.css",
  "/css/auth.css",
  "/css/dashboard.css",
  "/css/planner.css",
  "/css/activity.css",
  "/css/calendar.css",
  "/css/erp.css",
  "/css/responsive.css",
  "/services/api.js",
  "/services/planner-api.js",
  "/services/activity-api.js",
  "/services/notes-api.js",
  "/services/sync-api.js",
  "/services/notifications-api.js",
  "/services/reports-api.js",
  "/services/calendar-api.js",
  "/services/goals-habits-api.js",
  "/services/admin-api.js",
  "/services/departments-api.js",
  "/services/users-api.js",
  "/storage/local-db.js",
  "/storage/sync-queue.js",
  "/js/validation.js",
  "/js/theme-boot.js",
  "/js/router.js",
  "/js/navigation.js",
  "/js/offline-analytics.js",
  "/js/clock.js",
  "/js/date-navigation.js",
  "/js/calendar.js",
  "/js/auth.js",
  "/js/dashboard.js",
  "/js/timetable.js",
  "/js/activity.js",
  "/js/activity-status.js",
  "/js/notes.js",
  "/js/notes-overview.js",
  "/js/calendar-view.js",
  "/js/notifications.js",
  "/js/reports.js",
  "/js/erp-charts.js",
  "/js/erp-dashboard.js",
  "/js/departments.js",
  "/js/users-management.js",
  "/js/erp-reports.js",
  "/js/goals-habits.js",
  "/js/admin.js"
];

function isBypassPath(pathname) {
  return (
    pathname.startsWith("/api/") ||
    pathname.startsWith("/actuator/") ||
    pathname.startsWith("/swagger-ui") ||
    pathname.startsWith("/v3/api-docs") ||
    pathname.startsWith("/h2-console")
  );
}

function isValidCacheCandidate(request, url, response) {
  if (!response || !response.ok || url.origin !== self.location.origin) {
    return false;
  }
  const contentType = (response.headers.get("content-type") || "").toLowerCase();
  if (request.mode === "navigate" || url.pathname === "/" || url.pathname.endsWith(".html")) {
    return contentType.includes("text/html");
  }
  return true;
}

function getCanonicalCacheUrl(url) {
  // Store HTML routes without query params so ?date=... or ?id=... always hits the cached page shell
  if (url.pathname === "/" || url.pathname.endsWith(".html")) {
    return `${url.origin}${url.pathname}`;
  }
  return url.href;
}

async function fetchAndCache(request, url) {
  try {
    const controller = typeof AbortController !== "undefined" ? new AbortController() : null;
    const timer = controller ? setTimeout(() => controller.abort(), 12000) : null;
    const response = await fetch(request, controller ? { signal: controller.signal } : undefined);
    if (timer) clearTimeout(timer);
    if (isValidCacheCandidate(request, url, response)) {
      const cache = await caches.open(CACHE_NAME);
      await cache.put(getCanonicalCacheUrl(url), response.clone());
    }
    return response;
  } catch {
    return null;
  }
}

self.addEventListener("install", (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME).then((cache) =>
      Promise.allSettled(STATIC_ASSETS.map((asset) => cache.add(asset)))
    )
  );
  self.skipWaiting();
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) => Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k))))
      .then(() => self.clients.claim())
  );
});

self.addEventListener("fetch", (event) => {
  const url = new URL(event.request.url);
  if (event.request.method !== "GET" || url.origin !== self.location.origin || isBypassPath(url.pathname)) {
    return;
  }

  if (url.pathname === "/favicon.ico") {
    event.respondWith(
      caches.match("/assets/icons/logo.svg").then((cached) => cached || fetch(event.request).catch(() => new Response("", { status: 204 })))
    );
    return;
  }

  // Cache-first / Stale-While-Revalidate for instant opens offline & while cloud server wakes up
  event.respondWith(
    (async () => {
      const cache = await caches.open(CACHE_NAME);
      const cached =
        (await cache.match(getCanonicalCacheUrl(url))) ||
        (await cache.match(event.request, { ignoreSearch: true }));

      const revalidatePromise =
        self.navigator?.onLine !== false ? fetchAndCache(event.request, url) : Promise.resolve(null);

      if (cached) {
        event.waitUntil(revalidatePromise);
        return cached;
      }

      const networkResponse = await revalidatePromise;
      if (networkResponse) {
        return networkResponse;
      }

      if (event.request.mode === "navigate") {
        const fallback =
          (await cache.match("/pages/dashboard.html")) ||
          (await cache.match("/index.html"));
        if (fallback) {
          return fallback;
        }
      }

      return new Response("Offline", { status: 503, statusText: "Service Unavailable" });
    })()
  );
});
