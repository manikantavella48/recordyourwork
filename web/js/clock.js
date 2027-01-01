import { formatDateInZone, getCurrentHourInZone } from "./calendar.js";

export function startLiveClock(elementId, timezone = "Asia/Kolkata", onBoundaryChange = null) {
  const el = document.getElementById(elementId);
  let lastHourKey = null;

  function tick() {
    const now = new Date();
    const tz = timezone || "Asia/Kolkata";
    if (el) {
      const formatted = new Intl.DateTimeFormat("en-IN", {
        timeZone: tz,
        weekday: "short",
        day: "2-digit",
        month: "short",
        year: "numeric",
        hour: "2-digit",
        minute: "2-digit",
        second: "2-digit",
        hour12: false
      }).format(now);
      el.textContent = `${formatted} (${tz})`;
    }

    const currentDate = formatDateInZone(now, tz);
    const currentHour = getCurrentHourInZone(now, tz);
    const hourKey = `${currentDate}T${currentHour}`;
    if (lastHourKey !== null && lastHourKey !== hourKey && typeof onBoundaryChange === "function") {
      onBoundaryChange({ currentDate, currentHour });
    }
    lastHourKey = hourKey;
  }

  tick();
  const intervalId = setInterval(tick, 1000);

  // Also refresh on visibility/focus return in case OS sleep skipped intervals across midnight/DST
  const handleResume = () => tick();
  document.addEventListener("visibilitychange", handleResume);
  window.addEventListener("focus", handleResume);

  return () => {
    clearInterval(intervalId);
    document.removeEventListener("visibilitychange", handleResume);
    window.removeEventListener("focus", handleResume);
  };
}
