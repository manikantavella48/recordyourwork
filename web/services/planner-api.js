import { apiRequest } from "./api.js";

export function fetchTodayPlan() {
  return apiRequest("/api/plans/today");
}

export function fetchPlanForDate(isoDate) {
  return apiRequest(`/api/plans/${encodeURIComponent(isoDate)}`);
}

export function updatePlanNotes(isoDate, payload) {
  return apiRequest(`/api/plans/${encodeURIComponent(isoDate)}`, {
    method: "PUT",
    body: payload
  });
}

export function copyPlanToDate(sourceDate, targetDate) {
  return apiRequest(`/api/plans/${encodeURIComponent(sourceDate)}/copy`, {
    method: "POST",
    body: { targetDate }
  });
}
