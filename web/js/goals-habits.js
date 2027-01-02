import { listGoals, listHabits } from "../services/goals-habits-api.js";
import { localDb } from "../storage/local-db.js";
import { generateUuid, syncEngine } from "../storage/sync-queue.js";
import { formatDateInZone, shiftIsoDate } from "./calendar.js";
import { initAppShell } from "./navigation.js";
import { registerPageCleanup } from "./router.js";
import { escapeHtml } from "./validation.js";

export async function initGoalsHabitsPage() {
  const user = await initAppShell("goals");
  if (!user) return;

  const tz = user.timezone || "Asia/Kolkata";
  const today = formatDateInZone(new Date(), tz);
  document.getElementById("goalStart").value = today;
  document.getElementById("goalEnd").value = shiftIsoDate(today, 30);

  const alertEl = document.getElementById("goalsAlert");
  const goalsListEl = document.getElementById("goalsList");
  const habitsListEl = document.getElementById("habitsList");
  const goalsCacheKey = `goals:${user.userId}`;
  const habitsCacheKey = `habits:${user.userId}`;

  async function renderCached() {
    const [goals, habits] = await Promise.all([
      localDb.getCache(goalsCacheKey),
      localDb.getCache(habitsCacheKey)
    ]);
    renderGoals(goals || []);
    renderHabits(habits || []);
  }

  async function refreshAll() {
    alertEl.classList.add("hidden");

    // 1. Instant local-first render
    await renderCached();

    if (!navigator.onLine) {
      return;
    }

    // 2. Smooth background refresh
    void (async () => {
      try {
        await syncEngine.flushPendingActions().catch(() => null);
        const pending = await localDb.getPendingActions();
        const hasPendingGoalHabit = pending.some((a) =>
          a.actionType?.startsWith("GOAL_") || a.actionType?.startsWith("HABIT_")
        );
        if (hasPendingGoalHabit) {
          return;
        }
        const [goals, habits] = await Promise.all([listGoals(), listHabits()]);
        await Promise.all([
          localDb.setCache(goalsCacheKey, goals),
          localDb.setCache(habitsCacheKey, habits)
        ]);
        renderGoals(goals);
        renderHabits(habits);
      } catch {
        // Keep cached goals & habits visible silently
      }
    })();
  }

  const onSyncUpdated = () => {
    void refreshAll();
  };
  window.addEventListener("ryw:data-synced", onSyncUpdated);
  registerPageCleanup(() => window.removeEventListener("ryw:data-synced", onSyncUpdated));

  function renderGoals(goals) {
    if (goals.length === 0) {
      goalsListEl.innerHTML = `<p style="color:var(--color-muted);margin:0;">No goals added yet.</p>`;
      return;
    }
    goalsListEl.innerHTML = goals
      .map(
        (g) => `
      <div class="note-card">
        <div class="note-card-header">
          <div>
            <strong>${escapeHtml(g.title)}</strong>
            <span class="badge ${g.status === "COMPLETED" ? "badge-success" : "badge-info"}" style="margin-left:8px;">${escapeHtml(g.status)}</span>
            ${g._pendingSync ? `<span class="badge badge-warning" style="margin-left:6px;">PENDING_SYNC</span>` : ""}
          </div>
          <div class="quick-actions">
            <button type="button" class="btn btn-secondary btn-sm" data-goal-progress="${escapeHtml(String(g.goalId))}" data-current="${g.currentValue}">Update Progress</button>
            <button type="button" class="btn btn-danger btn-sm" data-delete-goal="${escapeHtml(String(g.goalId))}">Delete</button>
          </div>
        </div>
        <div style="font-size:0.85rem;margin:6px 0;">
          ${g.currentValue} / ${g.targetValue} ${escapeHtml(g.unit)} (${Number(g.progressPercentage || 0).toFixed(0)}%) · ${g.startDate} to ${g.endDate}
        </div>
        <div style="height:10px;background:var(--color-secondary);border-radius:5px;overflow:hidden;">
          <div style="height:100%;width:${Math.min(100, Number(g.progressPercentage || 0))}%;background:${g.status === "COMPLETED" ? "var(--color-success)" : "var(--color-primary)"};"></div>
        </div>
      </div>`
      )
      .join("");

    goalsListEl.querySelectorAll("[data-goal-progress]").forEach((btn) => {
      btn.addEventListener("click", async () => {
        const goalId = btn.getAttribute("data-goal-progress");
        const val = prompt("Enter updated progress value:", btn.getAttribute("data-current"));
        if (val === null) return;
        const numVal = Number(val);
        if (Number.isNaN(numVal) || numVal < 0) return;

        const currentGoals = (await localDb.getCache(goalsCacheKey)) || [];
        const updatedGoals = currentGoals.map((g) => {
          if (String(g.goalId) !== String(goalId)) return g;
          const pct = g.targetValue > 0 ? Math.min(100, (numVal / g.targetValue) * 100) : 0;
          return {
            ...g,
            currentValue: numVal,
            progressPercentage: pct,
            status: pct >= 100 ? "COMPLETED" : "ACTIVE",
            _pendingSync: true
          };
        });
        await localDb.setCache(goalsCacheKey, updatedGoals);
        renderGoals(updatedGoals);

        if (!String(goalId).startsWith("local-")) {
          await syncEngine.enqueueAction({
            actionType: "GOAL_PROGRESS",
            dedupeKey: `goal-progress-${goalId}`,
            goalId,
            currentValue: numVal
          });
        } else {
          // Update queued GOAL_CREATE payload directly
          const actions = await localDb.getPendingActions();
          const createAction = actions.find((a) => a.actionType === "GOAL_CREATE" && a.localId === goalId);
          if (createAction) {
            await localDb.enqueuePendingAction({
              ...createAction,
              payload: { ...createAction.payload, currentValue: numVal }
            });
          }
        }
      });
    });

    goalsListEl.querySelectorAll("[data-delete-goal]").forEach((btn) => {
      btn.addEventListener("click", async () => {
        if (!confirm("Delete this goal?")) return;
        const goalId = btn.getAttribute("data-delete-goal");
        const currentGoals = (await localDb.getCache(goalsCacheKey)) || [];
        const filtered = currentGoals.filter((g) => String(g.goalId) !== String(goalId));
        await localDb.setCache(goalsCacheKey, filtered);
        renderGoals(filtered);

        if (String(goalId).startsWith("local-")) {
          const actions = await localDb.getPendingActions();
          for (const a of actions) {
            if (a.localId === goalId) {
              await localDb.removePendingAction(a.actionId);
            }
          }
        } else {
          await syncEngine.enqueueAction({
            actionType: "GOAL_DELETE",
            dedupeKey: `goal-delete-${goalId}`,
            goalId
          });
        }
      });
    });
  }

  function renderHabits(habits) {
    if (habits.length === 0) {
      habitsListEl.innerHTML = `<p style="color:var(--color-muted);margin:0;">No habits configured yet.</p>`;
      return;
    }
    habitsListEl.innerHTML = habits
      .map(
        (h) => `
      <div class="note-card">
        <div class="note-card-header">
          <div>
            <strong>${escapeHtml(h.title)}</strong>
            <span class="badge badge-info" style="margin-left:8px;">${escapeHtml(h.recurrenceRule)}</span>
            <span class="badge ${h.doneToday ? "badge-success" : "badge-warning"}" style="margin-left:6px;">
              Streak: ${h.currentStreakDays}d · Total: ${h.totalDoneCount}
            </span>
            ${h._pendingSync ? `<span class="badge badge-warning" style="margin-left:6px;">PENDING_SYNC</span>` : ""}
          </div>
          <div class="quick-actions">
            <button type="button" class="btn btn-primary btn-sm" data-log-habit="${escapeHtml(String(h.habitId))}">
              ${h.doneToday ? "Logged Today" : "Mark Done Today"}
            </button>
            <button type="button" class="btn btn-danger btn-sm" data-delete-habit="${escapeHtml(String(h.habitId))}">Delete</button>
          </div>
        </div>
        ${h.description ? `<p style="margin:6px 0 0;color:var(--color-muted);font-size:0.85rem;">${escapeHtml(h.description)}</p>` : ""}
      </div>`
      )
      .join("");

    habitsListEl.querySelectorAll("[data-log-habit]").forEach((btn) => {
      btn.addEventListener("click", async () => {
        const habitId = btn.getAttribute("data-log-habit");
        const currentHabits = (await localDb.getCache(habitsCacheKey)) || [];
        const updatedHabits = currentHabits.map((h) => {
          if (String(h.habitId) !== String(habitId) || h.doneToday) return h;
          return {
            ...h,
            doneToday: true,
            currentStreakDays: (h.currentStreakDays || 0) + 1,
            totalDoneCount: (h.totalDoneCount || 0) + 1,
            _pendingSync: true
          };
        });
        await localDb.setCache(habitsCacheKey, updatedHabits);
        renderHabits(updatedHabits);

        const targetHabit = currentHabits.find((h) => String(h.habitId) === String(habitId));
        await syncEngine.enqueueAction({
          actionType: "HABIT_LOG",
          dedupeKey: `habit-log-${habitId}-${today}`,
          habitId,
          habitTitle: targetHabit?.title || null,
          payload: { status: "DONE" }
        });
      });
    });

    habitsListEl.querySelectorAll("[data-delete-habit]").forEach((btn) => {
      btn.addEventListener("click", async () => {
        if (!confirm("Delete this habit?")) return;
        const habitId = btn.getAttribute("data-delete-habit");
        const currentHabits = (await localDb.getCache(habitsCacheKey)) || [];
        const filtered = currentHabits.filter((h) => String(h.habitId) !== String(habitId));
        await localDb.setCache(habitsCacheKey, filtered);
        renderHabits(filtered);

        if (String(habitId).startsWith("local-")) {
          const actions = await localDb.getPendingActions();
          for (const a of actions) {
            if (a.localId === habitId) {
              await localDb.removePendingAction(a.actionId);
            }
          }
        } else {
          await syncEngine.enqueueAction({
            actionType: "HABIT_DELETE",
            dedupeKey: `habit-delete-${habitId}`,
            habitId
          });
        }
      });
    });
  }

  document.getElementById("createGoalForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    const payload = {
      title: document.getElementById("goalTitle").value.trim(),
      targetValue: Number(document.getElementById("goalTarget").value),
      currentValue: Number(document.getElementById("goalCurrent").value || 0),
      unit: document.getElementById("goalUnit").value.trim(),
      period: document.getElementById("goalPeriod").value,
      startDate: document.getElementById("goalStart").value,
      endDate: document.getElementById("goalEnd").value
    };
    const localId = `local-${generateUuid()}`;
    const pct = payload.targetValue > 0 ? Math.min(100, (payload.currentValue / payload.targetValue) * 100) : 0;
    const optimisticGoal = {
      ...payload,
      goalId: localId,
      progressPercentage: pct,
      status: pct >= 100 ? "COMPLETED" : "ACTIVE",
      _pendingSync: true
    };
    const currentGoals = (await localDb.getCache(goalsCacheKey)) || [];
    const nextGoals = [optimisticGoal, ...currentGoals];
    await localDb.setCache(goalsCacheKey, nextGoals);
    renderGoals(nextGoals);

    e.target.reset();
    document.getElementById("goalStart").value = today;
    document.getElementById("goalEnd").value = shiftIsoDate(today, 30);

    await syncEngine.enqueueAction({
      actionType: "GOAL_CREATE",
      localId,
      payload
    });
  });

  document.getElementById("createHabitForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    const payload = {
      title: document.getElementById("habitTitle").value.trim(),
      description: document.getElementById("habitDesc").value.trim(),
      recurrenceRule: document.getElementById("habitRule").value
    };
    const localId = `local-${generateUuid()}`;
    const optimisticHabit = {
      ...payload,
      habitId: localId,
      doneToday: false,
      currentStreakDays: 0,
      totalDoneCount: 0,
      _pendingSync: true
    };
    const currentHabits = (await localDb.getCache(habitsCacheKey)) || [];
    const nextHabits = [optimisticHabit, ...currentHabits];
    await localDb.setCache(habitsCacheKey, nextHabits);
    renderHabits(nextHabits);
    e.target.reset();

    await syncEngine.enqueueAction({
      actionType: "HABIT_CREATE",
      localId,
      payload
    });
  });

  await refreshAll();
}
