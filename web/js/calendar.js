export function formatDateInZone(date = new Date(), timezone = "Asia/Kolkata") {
  const parts = new Intl.DateTimeFormat("en-CA", {
    timeZone: timezone,
    year: "numeric",
    month: "2-digit",
    day: "2-digit"
  }).formatToParts(date);

  const map = Object.fromEntries(parts.map((p) => [p.type, p.value]));
  return `${map.year}-${map.month}-${map.day}`;
}

export function getCurrentHourInZone(date = new Date(), timezone = "Asia/Kolkata") {
  const parts = new Intl.DateTimeFormat("en-GB", {
    timeZone: timezone,
    hour: "2-digit",
    hour12: false
  }).formatToParts(date);
  const hourPart = parts.find((p) => p.type === "hour")?.value || "00";
  return Number(hourPart) % 24;
}

export function shiftIsoDate(isoDate, deltaDays) {
  const [y, m, d] = isoDate.split("-").map(Number);
  const utc = new Date(Date.UTC(y, m - 1, d + deltaDays));
  return utc.toISOString().slice(0, 10);
}

export function formatReadableDate(isoDate) {
  const [y, m, d] = isoDate.split("-").map(Number);
  const utc = new Date(Date.UTC(y, m - 1, d));
  return new Intl.DateTimeFormat("en-US", {
    weekday: "long",
    year: "numeric",
    month: "long",
    day: "numeric",
    timeZone: "UTC"
  }).format(utc);
}

/**
 * Generates local hourly slots in JavaScript fallback mode (when offline),
 * marking currentHour only if isoDate === today in timezone.
 */
export function buildFallbackHourlySlots(isoDate, timezone = "Asia/Kolkata") {
  const now = new Date();
  const todayIso = formatDateInZone(now, timezone);
  const isToday = isoDate === todayIso;
  const activeHour = isToday ? getCurrentHourInZone(now, timezone) : -1;

  const slots = [];
  for (let h = 0; h < 24; h++) {
    const startLabel = `${String(h).padStart(2, "0")}:00`;
    const endLabel = h === 23 ? "24:00" : `${String(h + 1).padStart(2, "0")}:00`;
    slots.push({
      slotIndex: h,
      hourOfDay: h,
      label: `${startLabel} - ${endLabel}`,
      startTime: `${startLabel}:00`,
      endTime: h === 23 ? "23:59:59" : `${endLabel}:00`,
      durationMinutes: 60,
      currentHour: isToday && h === activeHour
    });
  }
  return slots;
}
