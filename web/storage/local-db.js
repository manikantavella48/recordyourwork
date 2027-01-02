const DB_NAME = "recordyourwork_local";
const DB_VERSION = 2;
const STORES = ["activities", "notes", "categories", "syncQueue", "meta", "cache", "pendingActions"];

export function createInMemoryStorage() {
  const tables = {
    activities: new Map(),
    notes: new Map(),
    categories: new Map(),
    syncQueue: new Map(),
    meta: new Map(),
    cache: new Map(),
    pendingActions: new Map()
  };

  return {
    async put(storeName, record) {
      const keyField = getKeyField(storeName);
      tables[storeName].set(record[keyField], structuredClone(record));
      return record;
    },
    async get(storeName, key) {
      const item = tables[storeName].get(key);
      return item ? structuredClone(item) : null;
    },
    async getAll(storeName) {
      return Array.from(tables[storeName].values()).map((v) => structuredClone(v));
    },
    async delete(storeName, key) {
      tables[storeName].delete(key);
    },
    async clearAll() {
      for (const map of Object.values(tables)) {
        map.clear();
      }
    }
  };
}

function getKeyField(storeName) {
  switch (storeName) {
    case "activities":
      return "activityUuid";
    case "notes":
      return "noteUuid";
    case "categories":
      return "categoryId";
    case "syncQueue":
      return "clientOperationId";
    case "meta":
      return "key";
    case "cache":
      return "cacheKey";
    case "pendingActions":
      return "actionId";
    default:
      throw new Error(`Unknown store: ${storeName}`);
  }
}

let dbPromise = null;
let fallbackStore = null;

function openIndexedDb() {
  if (typeof indexedDB === "undefined") {
    if (!fallbackStore) {
      fallbackStore = createInMemoryStorage();
    }
    return Promise.resolve(null);
  }
  if (dbPromise) {
    return dbPromise;
  }
  dbPromise = new Promise((resolve, reject) => {
    const request = indexedDB.open(DB_NAME, DB_VERSION);
    request.onupgradeneeded = (event) => {
      const db = event.target.result;
      if (!db.objectStoreNames.contains("activities")) {
        const s = db.createObjectStore("activities", { keyPath: "activityUuid" });
        s.createIndex("activityDate", "activityDate", { unique: false });
        s.createIndex("syncState", "syncState", { unique: false });
      }
      if (!db.objectStoreNames.contains("notes")) {
        const s = db.createObjectStore("notes", { keyPath: "noteUuid" });
        s.createIndex("activityUuid", "activityUuid", { unique: false });
      }
      if (!db.objectStoreNames.contains("categories")) {
        db.createObjectStore("categories", { keyPath: "categoryId" });
      }
      if (!db.objectStoreNames.contains("syncQueue")) {
        const s = db.createObjectStore("syncQueue", { keyPath: "clientOperationId" });
        s.createIndex("syncState", "syncState", { unique: false });
      }
      if (!db.objectStoreNames.contains("meta")) {
        db.createObjectStore("meta", { keyPath: "key" });
      }
      if (!db.objectStoreNames.contains("cache")) {
        db.createObjectStore("cache", { keyPath: "cacheKey" });
      }
      if (!db.objectStoreNames.contains("pendingActions")) {
        db.createObjectStore("pendingActions", { keyPath: "actionId" });
      }
    };
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error);
  });
  return dbPromise;
}

async function runTx(storeName, mode, callback) {
  const db = await openIndexedDb();
  if (!db) {
    return null;
  }
  return new Promise((resolve, reject) => {
    const tx = db.transaction(storeName, mode);
    const store = tx.objectStore(storeName);
    const req = callback(store);
    tx.oncomplete = () => resolve(req ? req.result : undefined);
    tx.onerror = () => reject(tx.error);
  });
}

export function createLocalDb(customBackend = null) {
  const backend = customBackend || (typeof indexedDB === "undefined" ? createInMemoryStorage() : null);

  async function put(storeName, record) {
    if (backend) return backend.put(storeName, record);
    await runTx(storeName, "readwrite", (s) => s.put(record));
    return record;
  }

  async function get(storeName, key) {
    if (backend) return backend.get(storeName, key);
    return (await runTx(storeName, "readonly", (s) => s.get(key))) || null;
  }

  async function getAll(storeName) {
    if (backend) return backend.getAll(storeName);
    return (await runTx(storeName, "readonly", (s) => s.getAll())) || [];
  }

  async function remove(storeName, key) {
    if (backend) return backend.delete(storeName, key);
    await runTx(storeName, "readwrite", (s) => s.delete(key));
  }

  return {
    async saveActivity(activity) {
      return put("activities", activity);
    },
    async getActivityByUuid(uuid) {
      return get("activities", uuid);
    },
    async getActivityByIdOrUuid(idOrUuid) {
      const all = await getAll("activities");
      return (
        all.find(
          (a) =>
            !a.deletedAt &&
            (String(a.activityUuid) === String(idOrUuid) ||
              (a.activityId != null && String(a.activityId) === String(idOrUuid)))
        ) || null
      );
    },
    async getAllActivities(userId = null) {
      const all = await getAll("activities");
      return all
        .filter((a) => !a.deletedAt && (userId == null || a.userId == null || a.userId === userId))
        .sort((a, b) => (a.activityDate || "").localeCompare(b.activityDate || "") || (a.startTime || "").localeCompare(b.startTime || ""));
    },
    async getActivitiesByDate(isoDate, userId = null) {
      const all = await getAll("activities");
      return all
        .filter(
          (a) =>
            !a.deletedAt &&
            a.activityDate === isoDate &&
            (userId == null || a.userId == null || a.userId === userId)
        )
        .sort((a, b) => (a.startTime || "").localeCompare(b.startTime || ""));
    },
    async searchLocalActivities(query = "", from = "", to = "", userId = null) {
      const q = (query || "").trim().toLowerCase();
      const all = await getAll("activities");
      return all
        .filter((a) => {
          if (a.deletedAt) return false;
          if (userId != null && a.userId != null && a.userId !== userId) return false;
          if (from && a.activityDate < from) return false;
          if (to && a.activityDate > to) return false;
          if (!q) return true;
          return (
            (a.title || "").toLowerCase().includes(q) ||
            (a.description || "").toLowerCase().includes(q) ||
            (a.remarks || "").toLowerCase().includes(q)
          );
        })
        .sort((a, b) => (b.activityDate || "").localeCompare(a.activityDate || "") || (a.startTime || "").localeCompare(b.startTime || ""));
    },
    async saveNote(note) {
      return put("notes", note);
    },
    async getAllNotes(userId = null) {
      const all = await getAll("notes");
      return all
        .filter((n) => !n.deletedAt && (userId == null || n.userId == null || n.userId === userId))
        .sort((a, b) => (b.updatedAt || b.createdAt || "").localeCompare(a.updatedAt || a.createdAt || ""));
    },
    async getNotesForActivity(activityUuid, activityId = null) {
      const all = await getAll("notes");
      return all
        .filter(
          (n) =>
            !n.deletedAt &&
            ((activityUuid && n.activityUuid === activityUuid) ||
              (activityId != null && n.activityId != null && String(n.activityId) === String(activityId)))
        )
        .sort((a, b) => (a.createdAt || "").localeCompare(b.createdAt || ""));
    },
    async getNoteByIdOrUuid(idOrUuid) {
      const all = await getAll("notes");
      return (
        all.find(
          (n) =>
            !n.deletedAt &&
            (String(n.noteUuid) === String(idOrUuid) ||
              (n.noteId != null && String(n.noteId) === String(idOrUuid)))
        ) || null
      );
    },
    async saveCategories(categories) {
      for (const cat of categories || []) {
        await put("categories", cat);
      }
    },
    async getCategories() {
      return getAll("categories");
    },
    async enqueueOperation(op) {
      return put("syncQueue", op);
    },
    async getQueueItems() {
      const all = await getAll("syncQueue");
      return all.sort((a, b) => (a.createdAt || "").localeCompare(b.createdAt || ""));
    },
    async removeQueueItem(clientOperationId) {
      return remove("syncQueue", clientOperationId);
    },
    async enqueuePendingAction(action) {
      return put("pendingActions", action);
    },
    async getPendingActions() {
      const all = await getAll("pendingActions");
      return all.sort((a, b) => (a.createdAt || "").localeCompare(b.createdAt || ""));
    },
    async removePendingAction(actionId) {
      return remove("pendingActions", actionId);
    },
    async setCache(cacheKey, value) {
      return put("cache", { cacheKey, value, updatedAt: Date.now() });
    },
    async getCache(cacheKey) {
      const row = await get("cache", cacheKey);
      return row ? row.value : null;
    },
    async setMeta(key, value) {
      return put("meta", { key, value });
    },
    async getMeta(key) {
      const row = await get("meta", key);
      return row ? row.value : null;
    },
    async clearUserData() {
      if (backend) {
        return backend.clearAll();
      }
      for (const storeName of STORES) {
        await runTx(storeName, "readwrite", (s) => s.clear());
      }
    }
  };
}

export const localDb = createLocalDb();
