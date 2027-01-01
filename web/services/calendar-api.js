import { apiRequest } from "./api.js";

export function fetchWeekCalendar(date) {
  const query = date ? `?date=${encodeURIComponent(date)}` : "";
  return apiRequest(`/api/calendar/week${query}`);
}

export function fetchMonthCalendar(year, month) {
  const params = new URLSearchParams();
  if (year) params.set("year", String(year));
  if (month) params.set("month", String(month));
  return apiRequest(`/api/calendar/month?${params.toString()}`);
}
