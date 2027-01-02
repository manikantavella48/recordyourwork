import {
  dismissNotification,
  evaluateHourlyNotifications,
  fetchNotifications,
  listDevices,
  markNotificationOpened,
  registerDevice,
  sendTestNotification
} from "../services/notifications-api.js";
import { localDb } from "../storage/local-db.js";
import { initAppShell } from "./navigation.js";
import { escapeHtml } from "./validation.js";

export async function initNotificationsPage() {
  const user = await initAppShell("notifications");
  if (!user) return;

  const permBtn = document.getElementById("enableBrowserNotifBtn");
  const testBtn = document.getElementById("sendTestNotifBtn");
  const evalBtn = document.getElementById("evaluateHourlyBtn");
  const listEl = document.getElementById("notificationsList");
  const devicesEl = document.getElementById("devicesList");
  const alertEl = document.getElementById("notifAlert");
  const notifCacheKey = `notifications:${user.userId}`;
  const devicesCacheKey = `devices:${user.userId}`;

  async function registerCurrentBrowserDevice() {
    if (!navigator.onLine) return;
    let deviceId = window.localStorage?.getItem("ryw_device_id");
    if (!deviceId) {
      deviceId = crypto?.randomUUID ? crypto.randomUUID() : `web-${Date.now()}`;
      window.localStorage?.setItem("ryw_device_id", deviceId);
    }
    const platform = window.__TAURI__ ? "WINDOWS" : "WEB";
    await registerDevice({ platform, deviceIdentifier: deviceId }).catch(() => null);
  }

  function paintSummary(summary, devices) {
    if (summary) {
      const items = summary.history?.content || [];
      document.getElementById("notifConfigInfo").textContent =
        `Hourly reminders: ${summary.notificationEnabled ? "Enabled" : "Disabled"} · Timezone: ${summary.timezone} · Unread: ${summary.unreadCount}`;

      if (items.length === 0) {
        listEl.innerHTML = `<p style="color:var(--color-muted);margin:0;">No notification history yet. Click "Check Current Hour" or "Send Test Reminder".</p>`;
      } else {
        listEl.innerHTML = items
          .map(
            (n) => `
          <div class="note-card">
            <div class="note-card-header">
              <div>
                <strong>${escapeHtml(n.title || n.notificationType)}</strong>
                <span class="badge ${badgeFor(n.deliveryStatus)}" style="margin-left:8px;">${escapeHtml(n.deliveryStatus)}</span>
              </div>
              <div class="quick-actions">
                ${
                  n.deliveryStatus !== "OPENED"
                    ? `<button type="button" class="btn btn-secondary btn-sm" data-open-notif="${n.notificationId}">Mark Reviewed</button>`
                    : ""
                }
                ${
                  n.deliveryStatus !== "DISMISSED"
                    ? `<button type="button" class="btn btn-ghost btn-sm" data-dismiss-notif="${n.notificationId}">Dismiss</button>`
                    : ""
                }
              </div>
            </div>
            <p style="margin:6px 0;">${escapeHtml(n.message || "")}</p>
            <div style="font-size:0.75rem;color:var(--color-muted);">
              Type: ${escapeHtml(n.notificationType)} · Scheduled: ${escapeHtml(new Date(n.scheduledAt).toLocaleString())}
            </div>
          </div>`
          )
          .join("");

        listEl.querySelectorAll("[data-open-notif]").forEach((btn) => {
          btn.addEventListener("click", async () => {
            await markNotificationOpened(btn.getAttribute("data-open-notif"), "REVIEWED");
            await load();
          });
        });
        listEl.querySelectorAll("[data-dismiss-notif]").forEach((btn) => {
          btn.addEventListener("click", async () => {
            await dismissNotification(btn.getAttribute("data-dismiss-notif"));
            await load();
          });
        });
      }
    } else {
      document.getElementById("notifConfigInfo").textContent =
        `Hourly reminders: ${user.notificationEnabled !== false ? "Enabled" : "Disabled"} · Timezone: ${user.timezone || "Asia/Kolkata"}`;
      listEl.innerHTML = `<p style="color:var(--color-muted);margin:0;">Waiting for cloud connection to load reminder history.</p>`;
    }

    if (devices && devices.length > 0) {
      devicesEl.innerHTML = devices
        .map(
          (d) =>
            `<div style="font-size:0.85rem;padding:6px 0;border-bottom:1px solid var(--color-border);">
              <strong>${escapeHtml(d.platform)}</strong> · ${escapeHtml(d.deviceIdentifier)} · Last seen: ${escapeHtml(new Date(d.lastSeenAt).toLocaleString())}
            </div>`
        )
        .join("");
    } else {
      devicesEl.innerHTML = `<p style="color:var(--color-muted);margin:0;">No registered devices cached yet.</p>`;
    }
  }

  async function load() {
    alertEl.classList.add("hidden");
    const [cachedSummary, cachedDevices] = await Promise.all([
      localDb.getCache(notifCacheKey),
      localDb.getCache(devicesCacheKey)
    ]);
    paintSummary(cachedSummary, cachedDevices);

    if (!navigator.onLine) {
      return;
    }

    void (async () => {
      try {
        const [summary, devices] = await Promise.all([fetchNotifications(0, 30), listDevices()]);
        await Promise.all([
          localDb.setCache(notifCacheKey, summary),
          localDb.setCache(devicesCacheKey, devices)
        ]);
        paintSummary(summary, devices);
      } catch {
        // Keep cached view silently
      }
    })();
  }

  if (permBtn) {
    permBtn.addEventListener("click", async () => {
      if (typeof Notification === "undefined") {
        alertEl.textContent = "Browser Notification API is not supported in this context.";
        alertEl.className = "alert alert-warning";
        return;
      }
      const permission = await Notification.requestPermission();
      alertEl.textContent = `Browser notification permission: ${permission}`;
      alertEl.className = permission === "granted" ? "alert alert-success" : "alert alert-warning";
    });
  }

  if (testBtn) {
    testBtn.addEventListener("click", async () => {
      if (!navigator.onLine) {
        alertEl.textContent = "Test reminders require an active cloud connection.";
        alertEl.className = "alert alert-warning";
        return;
      }
      try {
        const created = await sendTestNotification();
        if (typeof Notification !== "undefined" && Notification.permission === "granted") {
          new Notification(created.title, { body: created.message });
        }
        await load();
      } catch (err) {
        alertEl.textContent = err.message;
        alertEl.className = "alert alert-error";
      }
    });
  }

  if (evalBtn) {
    evalBtn.addEventListener("click", async () => {
      if (!navigator.onLine) {
        alertEl.textContent = "Hourly evaluation requires an active cloud connection.";
        alertEl.className = "alert alert-warning";
        return;
      }
      try {
        await evaluateHourlyNotifications();
        await load();
      } catch (err) {
        alertEl.textContent = err.message;
        alertEl.className = "alert alert-error";
      }
    });
  }

  void registerCurrentBrowserDevice();
  await load();
}

function badgeFor(status) {
  if (status === "OPENED") return "badge-success";
  if (status === "DISMISSED") return "badge-info";
  if (status === "FAILED") return "badge-danger";
  return "badge-warning";
}
