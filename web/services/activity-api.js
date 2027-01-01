import { apiRequest } from "./api.js";

export function listCategories() {
  return apiRequest("/api/categories");
}

export function createCategory(payload) {
  return apiRequest("/api/categories", { method: "POST", body: payload });
}

export function createActivity(payload, idempotencyKey) {
  const headers = idempotencyKey ? { "Idempotency-Key": idempotencyKey } : {};
  return apiRequest("/api/activities", { method: "POST", body: payload, headers });
}

export function listActivitiesByDate(isoDate) {
  return apiRequest(`/api/activities/date/${encodeURIComponent(isoDate)}`);
}

export function getActivity(activityId) {
  return apiRequest(`/api/activities/${encodeURIComponent(activityId)}`);
}

export function updateActivity(activityId, payload) {
  return apiRequest(`/api/activities/${encodeURIComponent(activityId)}`, {
    method: "PUT",
    body: payload
  });
}

export function updateActivityStatus(activityId, payload) {
  return apiRequest(`/api/activities/${encodeURIComponent(activityId)}/status`, {
    method: "PATCH",
    body: payload
  });
}

export function deleteActivity(activityId) {
  return apiRequest(`/api/activities/${encodeURIComponent(activityId)}`, {
    method: "DELETE"
  });
}

export function searchActivities({ q = "", from = "", to = "", status = "", page = 0, size = 20 } = {}) {
  const params = new URLSearchParams();
  if (q) params.set("q", q);
  if (from) params.set("from", from);
  if (to) params.set("to", to);
  if (status) params.set("status", status);
  params.set("page", String(page));
  params.set("size", String(size));
  return apiRequest(`/api/activities/search?${params.toString()}`);
}
