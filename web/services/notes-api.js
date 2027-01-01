import { apiRequest } from "./api.js";

export function searchAllNotes(q = "", page = 0, size = 25) {
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  if (q) params.set("q", q);
  return apiRequest(`/api/notes?${params.toString()}`);
}

export function listActivityNotes(activityId) {
  return apiRequest(`/api/activities/${encodeURIComponent(activityId)}/notes`);
}

export function addActivityNote(activityId, payload) {
  return apiRequest(`/api/activities/${encodeURIComponent(activityId)}/notes`, {
    method: "POST",
    body: payload
  });
}

export function updateNote(noteId, payload) {
  return apiRequest(`/api/notes/${encodeURIComponent(noteId)}`, {
    method: "PUT",
    body: payload
  });
}

export function deleteNote(noteId) {
  return apiRequest(`/api/notes/${encodeURIComponent(noteId)}`, {
    method: "DELETE"
  });
}
