const CACHE_NAME = "ryw-static-v13";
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
  "/css/style.css",
  "/css/auth.css",
  "/css/dashboard.css",
  "/css/planner.css",
  "/css/activity.css",
  "/css/calendar.css",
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
  "/storage/local-db.js",
  "/storage/sync-queue.js",
  "/js/validation.js",
  "/js/theme-boot.js",
  "/js/router.js",
  "/js/navigation.js",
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
  "/js/goals-habits.js",
  "/js/admin.js"
];

self.addEventListener("install", (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME).then((cache) => cache.addAll(STATIC_ASSETS)).catch(() => undefined)
  );
  self.skipWaiting();
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k)))
    )
  );
  self.clients.claim();
});

self.addEventListener("fetch", (event) => {
  const url = new URL(event.request.url);
  if (event.request.method !== "GET" || url.pathname.startsWith("/api/")) {
    return;
  }
  event.respondWith(
    fetch(event.request)
      .then((response) => {
        if (response && response.status === 200 && url.origin === self.location.origin) {
          const copy = response.clone();
          caches.open(CACHE_NAME).then((cache) => cache.put(event.request, copy));
        }
        return response;
      })
      .catch(() => caches.match(event.request))
  );
});
