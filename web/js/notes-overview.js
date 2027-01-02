import { searchAllNotes } from "../services/notes-api.js";
import { localDb } from "../storage/local-db.js";
import { syncEngine } from "../storage/sync-queue.js";
import { initAppShell } from "./navigation.js";
import { searchLocalNotesJoined } from "./offline-analytics.js";
import { registerPageCleanup } from "./router.js";
import { escapeHtml } from "./validation.js";

export async function initNotesOverviewPage() {
  const user = await initAppShell("notes");
  if (!user) return;

  const searchForm = document.getElementById("notesSearchForm");
  const queryInput = document.getElementById("notesQuery");
  const listEl = document.getElementById("allNotesList");
  const alertEl = document.getElementById("notesOverviewAlert");
  let loadSeq = 0;

  async function renderLocal(q = "") {
    const [notes, activities] = await Promise.all([
      localDb.getAllNotes(user.userId),
      localDb.getAllActivities(user.userId)
    ]);
    const items = searchLocalNotesJoined(notes, activities, q);
    paintNotesList(items, q);
  }

  function paintNotesList(items, q = "") {
    if (!listEl) return;
    if (items.length === 0) {
      listEl.innerHTML = `<p style="color:var(--color-muted);margin:0;">${
        q ? "No matching notes found." : "No notes found. Open any activity in Daily Planner to add notes."
      }</p>`;
      return;
    }
    listEl.innerHTML = items
      .map((n) => {
        const targetHref =
          n.activityId != null
            ? `/pages/activity-details.html?id=${encodeURIComponent(n.activityId)}`
            : n.activityUuid
              ? `/pages/activity-details.html?uuid=${encodeURIComponent(n.activityUuid)}`
              : "/pages/daily-planner.html";
        return `
        <div class="note-card">
          <div class="note-card-header">
            <div>
              <strong>${escapeHtml(n.noteTitle || "Untitled Note")}</strong>
              <span class="badge badge-info" style="margin-left:8px;">${escapeHtml(n.activityTitle)}${n.activityDate ? ` (${escapeHtml(n.activityDate)})` : ""}</span>
              ${n.syncState && n.syncState !== "SYNCED" ? `<span class="badge badge-warning" style="margin-left:6px;">${escapeHtml(n.syncState)}</span>` : ""}
            </div>
            <a class="btn btn-secondary btn-sm" href="${targetHref}">Open Activity</a>
          </div>
          <p style="margin:6px 0;white-space:pre-wrap;">${escapeHtml(n.noteContent)}</p>
          <div style="font-size:0.75rem;color:var(--color-muted);">
            Updated: ${escapeHtml(new Date(n.updatedAt || n.createdAt).toLocaleString())}
          </div>
        </div>`;
      })
      .join("");
  }

  async function load(q = "") {
    const seq = ++loadSeq;
    alertEl.classList.add("hidden");

    // 1. Instant local-first render
    await renderLocal(q);

    if (!navigator.onLine) {
      return;
    }

    // 2. Smooth background refresh
    void (async () => {
      try {
        const page = await searchAllNotes(q, 0, 50);
        if (seq !== loadSeq) return;
        const serverItems = page.content || [];
        const dirtyUuids = new Set((await syncEngine.getSyncSummary()).items.map((i) => i.recordUuid));
        for (const n of serverItems) {
          if (n.noteUuid && !dirtyUuids.has(n.noteUuid)) {
            await localDb.saveNote({
              ...n,
              userId: user.userId,
              syncState: "SYNCED"
            });
          }
        }
        await renderLocal(q);
      } catch {
        // Keep local notes visible silently
      }
    })();
  }

  const onSyncUpdated = () => {
    void renderLocal(queryInput?.value.trim() || "");
  };
  window.addEventListener("ryw:data-synced", onSyncUpdated);
  registerPageCleanup(() => window.removeEventListener("ryw:data-synced", onSyncUpdated));

  if (searchForm) {
    searchForm.addEventListener("submit", (e) => {
      e.preventDefault();
      void load(queryInput.value.trim());
    });
  }

  await load();
}
