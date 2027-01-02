import { listActivityNotes } from "../services/notes-api.js";
import { localDb } from "../storage/local-db.js";
import { generateUuid, syncEngine } from "../storage/sync-queue.js";
import { registerPageCleanup } from "./router.js";
import { escapeHtml } from "./validation.js";

export async function initNotesSection({ activityId, activityUuid, userId }) {
  const listContainer = document.getElementById("notesList");
  const noteForm = document.getElementById("addNoteForm");
  const noteAlert = document.getElementById("noteAlert");

  async function renderLocalNotes() {
    const notes = await localDb.getNotesForActivity(activityUuid, activityId);
    if (notes.length === 0) {
      listContainer.innerHTML = `<p style="color:var(--color-muted);margin:0;">No notes attached to this activity yet.</p>`;
      return;
    }

    listContainer.innerHTML = notes
      .map(
        (n) => `
      <div class="note-card" data-note-uuid="${escapeHtml(n.noteUuid)}">
        <div class="note-card-header">
          <strong>${escapeHtml(n.noteTitle || "Untitled Note")}</strong>
          <div class="quick-actions">
            <button type="button" class="btn btn-ghost btn-sm" data-edit-note="${escapeHtml(n.noteUuid)}">Edit</button>
            <button type="button" class="btn btn-danger btn-sm" data-delete-note="${escapeHtml(n.noteUuid)}">Delete</button>
          </div>
        </div>
        <p style="margin:6px 0;white-space:pre-wrap;">${escapeHtml(n.noteContent)}</p>
        <div style="font-size:0.75rem;color:var(--color-muted);">
          Updated: ${escapeHtml(new Date(n.updatedAt || n.createdAt).toLocaleString())}
          ${n.syncState && n.syncState !== "SYNCED" ? ` · <span class="badge badge-warning">${escapeHtml(n.syncState)}</span>` : ""}
        </div>
      </div>`
      )
      .join("");

    listContainer.querySelectorAll("[data-edit-note]").forEach((btn) => {
      btn.addEventListener("click", async () => {
        const targetUuid = btn.getAttribute("data-edit-note");
        const existing = notes.find((x) => x.noteUuid === targetUuid);
        if (!existing) return;
        const nextTitle = prompt("Note title (optional):", existing.noteTitle || "");
        if (nextTitle === null) return;
        const nextContent = prompt("Note content:", existing.noteContent);
        if (!nextContent || !nextContent.trim()) return;

        try {
          await syncEngine.saveNoteOfflineFirst({
            activityId,
            activityUuid,
            noteUuid: existing.noteUuid,
            noteTitle: nextTitle.trim() || null,
            noteContent: nextContent.trim(),
            version: existing.version,
            isEdit: true,
            userId,
            backgroundSync: true
          });
          await renderLocalNotes();
        } catch (err) {
          noteAlert.textContent = err.message;
          noteAlert.className = "alert alert-error";
        }
      });
    });

    listContainer.querySelectorAll("[data-delete-note]").forEach((btn) => {
      btn.addEventListener("click", async () => {
        const targetUuid = btn.getAttribute("data-delete-note");
        const existing = notes.find((x) => x.noteUuid === targetUuid);
        if (!existing || !confirm("Delete this note?")) return;
        try {
          await syncEngine.deleteNoteOfflineFirst(existing.noteUuid, { backgroundSync: true });
          await renderLocalNotes();
        } catch (err) {
          noteAlert.textContent = err.message;
          noteAlert.className = "alert alert-error";
        }
      });
    });
  }

  async function refreshFromServer() {
    await renderLocalNotes();
    if (activityId == null || !navigator.onLine) return;

    try {
      const serverNotes = await listActivityNotes(activityId);
      const queue = (await syncEngine.getSyncSummary()).items;
      const dirtyUuids = new Set(queue.map((q) => q.recordUuid));
      for (const n of serverNotes) {
        if (!dirtyUuids.has(n.noteUuid)) {
          await localDb.saveNote({ ...n, activityUuid, syncState: "SYNCED" });
        }
      }
      await renderLocalNotes();
    } catch {
      // Keep local notes silently
    }
  }

  const onSyncUpdated = () => {
    void renderLocalNotes();
  };
  window.addEventListener("ryw:data-synced", onSyncUpdated);
  registerPageCleanup(() => window.removeEventListener("ryw:data-synced", onSyncUpdated));

  await renderLocalNotes();
  void refreshFromServer();

  if (noteForm) {
    noteForm.addEventListener("submit", async (e) => {
      e.preventDefault();
      noteAlert.classList.add("hidden");
      const noteTitle = document.getElementById("noteTitle").value.trim();
      const noteContent = document.getElementById("noteContent").value.trim();
      if (!noteContent) {
        noteAlert.textContent = "Note content is required.";
        noteAlert.className = "alert alert-error";
        return;
      }

      const noteUuid = generateUuid();
      try {
        await syncEngine.saveNoteOfflineFirst({
          activityId,
          activityUuid,
          noteUuid,
          noteTitle: noteTitle || null,
          noteContent,
          isEdit: false,
          userId,
          backgroundSync: true
        });
        noteForm.reset();
        await renderLocalNotes();
      } catch (err) {
        noteAlert.textContent = err.message;
        noteAlert.className = "alert alert-error";
      }
    });
  }
}
