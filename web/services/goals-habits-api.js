import { apiRequest } from "./api.js";

export function listGoals() {
  return apiRequest("/api/goals");
}

export function createGoal(payload) {
  return apiRequest("/api/goals", { method: "POST", body: payload });
}

export function updateGoalProgress(goalId, currentValue) {
  return apiRequest(`/api/goals/${encodeURIComponent(goalId)}/progress`, {
    method: "PATCH",
    body: { currentValue }
  });
}

export function deleteGoal(goalId) {
  return apiRequest(`/api/goals/${encodeURIComponent(goalId)}`, { method: "DELETE" });
}

export function listHabits() {
  return apiRequest("/api/habits");
}

export function createHabit(payload) {
  return apiRequest("/api/habits", { method: "POST", body: payload });
}

export function logHabit(habitId, payload = { status: "DONE" }) {
  return apiRequest(`/api/habits/${encodeURIComponent(habitId)}/logs`, {
    method: "POST",
    body: payload
  });
}

export function deleteHabit(habitId) {
  return apiRequest(`/api/habits/${encodeURIComponent(habitId)}`, { method: "DELETE" });
}
