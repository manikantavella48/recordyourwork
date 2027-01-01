import { apiRequest } from "./api.js";

export function fetchNotifications(page = 0, size = 20) {
  return apiRequest(`/api/notifications?page=${page}&size=${size}`);
}

export function evaluateHourlyNotifications() {
  return apiRequest("/api/notifications/evaluate", { method: "POST" });
}

export function sendTestNotification() {
  return apiRequest("/api/notifications/test", { method: "POST" });
}

export function markNotificationDelivered(id) {
  return apiRequest(`/api/notifications/${encodeURIComponent(id)}/delivered`, { method: "PATCH" });
}

export function markNotificationOpened(id, actionTaken = "OPENED") {
  return apiRequest(`/api/notifications/${encodeURIComponent(id)}/open`, {
    method: "PATCH",
    body: { actionTaken }
  });
}

export function dismissNotification(id) {
  return apiRequest(`/api/notifications/${encodeURIComponent(id)}/dismiss`, { method: "PATCH" });
}

export function registerDevice(payload) {
  return apiRequest("/api/devices", { method: "POST", body: payload });
}

export function listDevices() {
  return apiRequest("/api/devices");
}
