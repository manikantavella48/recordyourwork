import { formatDateInZone, shiftIsoDate } from "./calendar.js";

export function mergeActivities(serverActivities = [], localActivities = []) {
  const byUuid = new Map();
  for (const act of serverActivities) {
    byUuid.set(act.activityUuid, act);
  }
  for (const localAct of localActivities) {
    if (localAct.deletedAt) {
      byUuid.delete(localAct.activityUuid);
    } else if (!byUuid.has(localAct.activityUuid) || localAct.syncState !== "SYNCED") {
      byUuid.set(localAct.activityUuid, localAct);
    }
  }
  return Array.from(byUuid.values()).sort((a, b) =>
    (a.startTime || "").localeCompare(b.startTime || "")
  );
}

function durationMinutes(act) {
  if (typeof act.plannedDurationMinutes === "number" && act.plannedDurationMinutes > 0) {
    return act.plannedDurationMinutes;
  }
  const s = (act.startTime || "00:00").slice(0, 5);
  const e = (act.endTime || "00:00").slice(0, 5);
  const [sh, sm] = s.split(":").map(Number);
  const [eh, em] = e.split(":").map(Number);
  return Math.max(0, eh * 60 + em - (sh * 60 + sm));
}

function round2(value) {
  return Math.round(value * 100) / 100;
}

function dayOfWeekShort(isoDate) {
  const [y, m, d] = isoDate.split("-").map(Number);
  return new Intl.DateTimeFormat("en-US", { weekday: "short", timeZone: "UTC" }).format(
    new Date(Date.UTC(y, m - 1, d))
  );
}

function monthDayCount(year, month) {
  return new Date(Date.UTC(year, month, 0)).getUTCDate();
}

function isoDatesBetween(startIso, endIso) {
  const out = [];
  let cur = startIso;
  while (cur <= endIso) {
    out.push(cur);
    cur = shiftIsoDate(cur, 1);
  }
  return out;
}

function mondayOfWeek(isoDate) {
  const [y, m, d] = isoDate.split("-").map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d));
  const day = dt.getUTCDay(); // 0=Sun..6=Sat
  const offset = day === 0 ? -6 : 1 - day;
  return shiftIsoDate(isoDate, offset);
}

export function buildLocalCalendarData(activities = [], viewType = "MONTH", anchorDate, timezone = "Asia/Kolkata") {
  const today = formatDateInZone(new Date(), timezone);
  let startDate;
  let endDate;
  let targetYear = null;
  let targetMonth = null;

  if (viewType === "WEEK") {
    startDate = mondayOfWeek(anchorDate);
    endDate = shiftIsoDate(startDate, 6);
  } else {
    const [y, m] = anchorDate.split("-").map(Number);
    targetYear = y;
    targetMonth = m;
    const firstOfMonth = `${y}-${String(m).padStart(2, "0")}-01`;
    const lastDay = monthDayCount(y, m);
    const lastOfMonth = `${y}-${String(m).padStart(2, "0")}-${String(lastDay).padStart(2, "0")}`;
    startDate = mondayOfWeek(firstOfMonth);
    const lastDow = new Date(Date.UTC(y, m - 1, lastDay)).getUTCDay();
    const endOffset = lastDow === 0 ? 0 : 7 - lastDow;
    endDate = shiftIsoDate(lastOfMonth, endOffset);
  }

  const byDate = new Map();
  for (const act of activities) {
    if (act.deletedAt || !act.activityDate) continue;
    if (act.activityDate < startDate || act.activityDate > endDate) continue;
    if (!byDate.has(act.activityDate)) byDate.set(act.activityDate, []);
    byDate.get(act.activityDate).push(act);
  }

  const days = isoDatesBetween(startDate, endDate).map((iso) => {
    const list = byDate.get(iso) || [];
    const total = list.length;
    let completedCount = 0;
    let inProgressCount = 0;
    let partiallyCompletedCount = 0;
    let notStartedCount = 0;
    let skippedCount = 0;
    let plannedMinutes = 0;
    let actualMinutes = 0;
    let sumPct = 0;

    for (const a of list) {
      const planned = durationMinutes(a);
      plannedMinutes += planned;
      actualMinutes += Number(a.actualDurationMinutes || 0);
      sumPct += Number(a.completionPercentage || 0);
      switch (a.status) {
        case "COMPLETED":
          completedCount++;
          break;
        case "IN_PROGRESS":
          inProgressCount++;
          break;
        case "PARTIALLY_COMPLETED":
          partiallyCompletedCount++;
          break;
        case "SKIPPED":
          skippedCount++;
          break;
        default:
          notStartedCount++;
          break;
      }
    }

    const [dy, dm] = iso.split("-").map(Number);
    return {
      date: iso,
      dayOfWeek: dayOfWeekShort(iso),
      totalActivities: total,
      completedCount,
      inProgressCount,
      partiallyCompletedCount,
      notStartedCount,
      skippedCount,
      plannedMinutes,
      actualMinutes,
      completionPercentage: total === 0 ? 0 : round2(sumPct / total),
      today: iso === today,
      inCurrentMonth: viewType === "WEEK" ? true : dy === targetYear && dm === targetMonth
    };
  });

  return {
    viewType,
    timezone,
    startDate,
    endDate,
    today,
    days
  };
}

function resolveReportRange(period, anchor) {
  const [y, m] = anchor.split("-").map(Number);
  switch (period) {
    case "DAILY":
      return { start: anchor, end: anchor, label: anchor };
    case "WEEKLY": {
      const start = mondayOfWeek(anchor);
      return { start, end: shiftIsoDate(start, 6), label: `Week of ${start}` };
    }
    case "MONTHLY": {
      const start = `${y}-${String(m).padStart(2, "0")}-01`;
      const end = `${y}-${String(m).padStart(2, "0")}-${String(monthDayCount(y, m)).padStart(2, "0")}`;
      const label = new Intl.DateTimeFormat("en-US", { month: "long", year: "numeric", timeZone: "UTC" })
        .format(new Date(Date.UTC(y, m - 1, 1)));
      return { start, end, label };
    }
    case "QUARTERLY": {
      const q = Math.floor((m - 1) / 3) + 1;
      const startM = (q - 1) * 3 + 1;
      const endM = startM + 2;
      const start = `${y}-${String(startM).padStart(2, "0")}-01`;
      const end = `${y}-${String(endM).padStart(2, "0")}-${String(monthDayCount(y, endM)).padStart(2, "0")}`;
      return { start, end, label: `Q${q} ${y}` };
    }
    case "HALF_YEARLY": {
      const h = m <= 6 ? 1 : 2;
      const startM = h === 1 ? 1 : 7;
      const endM = h === 1 ? 6 : 12;
      const start = `${y}-${String(startM).padStart(2, "0")}-01`;
      const end = `${y}-${String(endM).padStart(2, "0")}-${String(monthDayCount(y, endM)).padStart(2, "0")}`;
      return { start, end, label: `H${h} ${y}` };
    }
    case "YEARLY":
    default:
      return { start: `${y}-01-01`, end: `${y}-12-31`, label: String(y) };
  }
}

function shiftMonthsIso(isoDate, deltaMonths) {
  const [y, m] = isoDate.split("-").map(Number);
  return new Date(Date.UTC(y, m - 1 + deltaMonths, 1)).toISOString().slice(0, 10);
}

function resolvePrevReportRange(period, currentStart) {
  switch (period) {
    case "DAILY":
      return resolveReportRange("DAILY", shiftIsoDate(currentStart, -1));
    case "WEEKLY":
      return resolveReportRange("WEEKLY", shiftIsoDate(currentStart, -7));
    case "MONTHLY":
      return resolveReportRange("MONTHLY", shiftMonthsIso(currentStart, -1));
    case "QUARTERLY":
      return resolveReportRange("QUARTERLY", shiftMonthsIso(currentStart, -3));
    case "HALF_YEARLY":
      return resolveReportRange("HALF_YEARLY", shiftMonthsIso(currentStart, -6));
    case "YEARLY":
    default:
      return resolveReportRange("YEARLY", shiftMonthsIso(currentStart, -12));
  }
}

function resolveValidSpanMs(act) {
  if (act.status === "SKIPPED" || act.status === "NOT_STARTED") {
    if (!(Number(act.actualDurationMinutes || 0) > 0) && (!act.actualStart || !act.actualEnd)) {
      return null;
    }
  }
  if (act.actualStart && act.actualEnd) {
    const s = Date.parse(act.actualStart);
    const e = Date.parse(act.actualEnd);
    if (!Number.isNaN(s) && !Number.isNaN(e) && e > s) {
      return [s, e];
    }
  }
  const datePart = act.activityDate || "1970-01-01";
  const st = (act.startTime || "00:00").slice(0, 5);
  const [sh, sm] = st.split(":").map(Number);
  const planned = durationMinutes(act);
  const pct = Number(act.completionPercentage || 0);
  let validMins = 0;
  if (Number(act.actualDurationMinutes || 0) > 0) {
    validMins = Number(act.actualDurationMinutes);
  } else if (act.status === "COMPLETED") {
    validMins = planned;
  } else if (act.status === "PARTIALLY_COMPLETED" || act.status === "IN_PROGRESS") {
    validMins = Math.round(planned * (pct / 100));
  }
  if (validMins <= 0) return null;
  const baseMs = Date.parse(`${datePart}T${String(sh).padStart(2, "0")}:${String(sm).padStart(2, "0")}:00Z`);
  if (Number.isNaN(baseMs)) return null;
  return [baseMs, baseMs + validMins * 60000];
}

function sumNonOverlappingActualMinutes(list) {
  const byUser = new Map();
  for (const act of list) {
    const span = resolveValidSpanMs(act);
    if (!span) continue;
    const key = act.userId ?? "local";
    if (!byUser.has(key)) byUser.set(key, []);
    byUser.get(key).push(span);
  }
  let totalMinutes = 0;
  for (const spans of byUser.values()) {
    spans.sort((a, b) => a[0] - b[0] || a[1] - b[1]);
    let [curS, curE] = spans[0];
    for (let i = 1; i < spans.length; i++) {
      const [ns, ne] = spans[i];
      if (ns <= curE) {
        curE = Math.max(curE, ne);
      } else {
        totalMinutes += (curE - curS) / 60000;
        curS = ns;
        curE = ne;
      }
    }
    totalMinutes += (curE - curS) / 60000;
  }
  return totalMinutes;
}

function aggregateReportActivities(list) {
  const totalCount = list.length;
  let completedCount = 0;
  let partialCount = 0;
  let pendingCount = 0;
  let skippedCount = 0;
  let plannedMinutes = 0;
  let completedMinutes = 0;
  let partialMinutes = 0;
  let pendingMinutes = 0;
  let skippedMinutes = 0;
  let sumPct = 0;

  for (const a of list) {
    const planned = durationMinutes(a);
    const pct = Number(a.completionPercentage || 0);
    sumPct += pct;
    plannedMinutes += planned;

    if (a.status === "COMPLETED") {
      completedCount++;
      completedMinutes += planned;
    } else if (a.status === "PARTIALLY_COMPLETED") {
      partialCount++;
      partialMinutes += planned * (pct / 100);
    } else if (a.status === "SKIPPED") {
      skippedCount++;
      skippedMinutes += planned;
    } else {
      pendingCount++;
      pendingMinutes += planned;
    }
  }

  const productiveMinutes = sumNonOverlappingActualMinutes(list);

  return {
    totalCount,
    completedCount,
    partialCount,
    pendingCount,
    skippedCount,
    plannedHours: round2(plannedMinutes / 60),
    completedHours: round2(completedMinutes / 60),
    partialHours: round2(partialMinutes / 60),
    pendingHours: round2(pendingMinutes / 60),
    skippedHours: round2(skippedMinutes / 60),
    actualProductiveHours: round2(productiveMinutes / 60),
    completionPercentage: totalCount === 0 ? 0 : round2(sumPct / totalCount)
  };
}

export function buildLocalReport(activities = [], categories = [], period = "MONTHLY", anchorDate, timezone = "Asia/Kolkata") {
  const effectiveAnchor = anchorDate || formatDateInZone(new Date(), timezone);
  const current = resolveReportRange(period, effectiveAnchor);
  const previous = resolvePrevReportRange(period, current.start);

  const active = activities.filter((a) => !a.deletedAt);
  const currList = active.filter((a) => a.activityDate >= current.start && a.activityDate <= current.end);
  const prevList = active.filter((a) => a.activityDate >= previous.start && a.activityDate <= previous.end);

  const catMap = new Map((categories || []).map((c) => [String(c.categoryId), c]));
  const grouped = new Map();

  for (const a of currList) {
    const cat = a.categoryId != null ? catMap.get(String(a.categoryId)) : null;
    const name = a.categoryName || cat?.categoryName || "Uncategorized";
    const colorCode = a.categoryColor || cat?.colorCode || "#64748B";
    if (!grouped.has(name)) grouped.set(name, { colorCode, list: [] });
    grouped.get(name).list.push(a);
  }

  const categoryBreakdown = Array.from(grouped.entries())
    .map(([categoryName, entry]) => {
      const m = aggregateReportActivities(entry.list);
      return {
        categoryName,
        colorCode: entry.colorCode,
        activityCount: m.totalCount,
        plannedHours: m.plannedHours,
        completedHours: m.completedHours,
        actualProductiveHours: m.actualProductiveHours,
        completionPercentage: m.completionPercentage
      };
    })
    .sort((a, b) => b.plannedHours - a.plannedHours);

  const trendPoints = [];
  if (period === "DAILY" || period === "WEEKLY" || period === "MONTHLY") {
    for (const d of isoDatesBetween(current.start, current.end)) {
      const m = aggregateReportActivities(currList.filter((a) => a.activityDate === d));
      const label = period === "WEEKLY" ? `${dayOfWeekShort(d)} ${Number(d.slice(8))}` : d;
      trendPoints.push({
        label,
        startDate: d,
        endDate: d,
        plannedHours: m.plannedHours,
        completedHours: m.completedHours,
        actualProductiveHours: m.actualProductiveHours,
        completionPercentage: m.completionPercentage
      });
    }
  } else {
    let curYm = current.start.slice(0, 7);
    const endYm = current.end.slice(0, 7);
    while (curYm <= endYm) {
      const [y, m] = curYm.split("-").map(Number);
      const mStart = `${curYm}-01`;
      const mEnd = `${curYm}-${String(monthDayCount(y, m)).padStart(2, "0")}`;
      const monthName = new Intl.DateTimeFormat("en-US", { month: "short", timeZone: "UTC" })
        .format(new Date(Date.UTC(y, m - 1, 1)));
      const agg = aggregateReportActivities(currList.filter((a) => a.activityDate.startsWith(curYm)));
      trendPoints.push({
        label: `${monthName} ${y}`,
        startDate: mStart,
        endDate: mEnd,
        plannedHours: agg.plannedHours,
        completedHours: agg.completedHours,
        actualProductiveHours: agg.actualProductiveHours,
        completionPercentage: agg.completionPercentage
      });
      curYm = shiftMonthsIso(mStart, 1).slice(0, 7);
    }
  }

  const currMetrics = aggregateReportActivities(currList);
  const prevMetrics = aggregateReportActivities(prevList);

  return {
    period,
    periodLabel: current.label,
    timezone,
    startDate: current.start,
    endDate: current.end,
    totalActivities: currMetrics.totalCount,
    completedCount: currMetrics.completedCount,
    partiallyCompletedCount: currMetrics.partialCount,
    pendingCount: currMetrics.pendingCount,
    skippedCount: currMetrics.skippedCount,
    plannedHours: currMetrics.plannedHours,
    completedHours: currMetrics.completedHours,
    partiallyCompletedHours: currMetrics.partialHours,
    pendingHours: currMetrics.pendingHours,
    skippedHours: currMetrics.skippedHours,
    actualProductiveHours: currMetrics.actualProductiveHours,
    overallCompletionPercentage: currMetrics.completionPercentage,
    categoryBreakdown,
    trendPoints,
    previousPeriodComparison: {
      previousLabel: previous.label,
      previousStartDate: previous.start,
      previousEndDate: previous.end,
      previousCompletionPercentage: prevMetrics.completionPercentage,
      completionDeltaPercentage: round2(currMetrics.completionPercentage - prevMetrics.completionPercentage),
      previousPlannedHours: prevMetrics.plannedHours,
      previousCompletedHours: prevMetrics.completedHours,
      completedHoursDelta: round2(currMetrics.completedHours - prevMetrics.completedHours)
    }
  };
}

export function searchLocalNotesJoined(notes = [], activities = [], query = "") {
  const q = (query || "").trim().toLowerCase();
  const byId = new Map();
  const byUuid = new Map();
  for (const a of activities) {
    if (a.deletedAt) continue;
    if (a.activityId != null) byId.set(String(a.activityId), a);
    if (a.activityUuid) byUuid.set(a.activityUuid, a);
  }

  return notes
    .filter((n) => !n.deletedAt)
    .map((n) => {
      const act =
        (n.activityUuid ? byUuid.get(n.activityUuid) : null) ||
        (n.activityId != null ? byId.get(String(n.activityId)) : null) ||
        null;
      return {
        ...n,
        activityTitle: n.activityTitle || act?.title || (n.activityId != null ? `Activity #${n.activityId}` : "Local Activity"),
        activityDate: n.activityDate || act?.activityDate || "",
        activityUuid: n.activityUuid || act?.activityUuid || null
      };
    })
    .filter((n) => {
      if (!q) return true;
      return (
        (n.noteTitle || "").toLowerCase().includes(q) ||
        (n.noteContent || "").toLowerCase().includes(q) ||
        (n.activityTitle || "").toLowerCase().includes(q)
      );
    })
    .sort((a, b) => (b.updatedAt || b.createdAt || "").localeCompare(a.updatedAt || a.createdAt || ""));
}
