const SESSION_KEY = "ryw_session_v1";
const API_BASE_KEY = "ryw_api_base_url";

let memoryAccessToken = null;
let memoryUser = null;
let refreshPromise = null;

function isBrowser() {
  return typeof window !== "undefined";
}

export function getDefaultApiBaseUrl() {
  if (!isBrowser()) {
    return "http://localhost:8080";
  }
  const saved = window.sessionStorage?.getItem(API_BASE_KEY) || window.localStorage?.getItem(API_BASE_KEY);
  if (saved) {
    return saved.replace(/\/+$/, "");
  }
  const { protocol, hostname, port } = window.location;
  if (protocol === "tauri:" || hostname === "tauri.localhost" || hostname === "127.0.0.1" || hostname === "localhost") {
    if (port === "8080" || port === "3000") {
      return "";
    }
    if (!port || port === "80" || port === "443") {
      return protocol === "tauri:" ? "http://localhost:8080" : "";
    }
    return "http://localhost:8080";
  }
  return "";
}

export function setApiBaseUrl(url) {
  if (!isBrowser()) {
    return;
  }
  const clean = (url || "").trim().replace(/\/+$/, "");
  if (clean) {
    window.sessionStorage.setItem(API_BASE_KEY, clean);
  } else {
    window.sessionStorage.removeItem(API_BASE_KEY);
  }
}

export function getAccessToken() {
  if (memoryAccessToken) {
    return memoryAccessToken;
  }
  if (isBrowser() && window.sessionStorage) {
    try {
      const raw = window.sessionStorage.getItem(SESSION_KEY);
      if (raw) {
        const parsed = JSON.parse(raw);
        memoryAccessToken = parsed.accessToken || null;
        memoryUser = parsed.user || null;
      }
    } catch {
      return null;
    }
  }
  return memoryAccessToken;
}

export function getCachedUser() {
  getAccessToken();
  return memoryUser;
}

export function setSession(authResponse) {
  if (!authResponse) {
    return;
  }
  if (authResponse.accessToken) {
    memoryAccessToken = authResponse.accessToken;
  }
  if (authResponse.user) {
    memoryUser = authResponse.user;
  }
  if (isBrowser() && window.sessionStorage) {
    window.sessionStorage.setItem(
      SESSION_KEY,
      JSON.stringify({
        accessToken: memoryAccessToken,
        user: memoryUser
      })
    );
  }
}

export function clearSession() {
  memoryAccessToken = null;
  memoryUser = null;
  if (isBrowser() && window.sessionStorage) {
    window.sessionStorage.removeItem(SESSION_KEY);
  }
}

export async function refreshAccessToken() {
  if (refreshPromise) {
    return refreshPromise;
  }
  refreshPromise = (async () => {
    try {
      const base = getDefaultApiBaseUrl();
      const res = await fetch(`${base}/api/auth/refresh`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        credentials: "include",
        body: JSON.stringify({})
      });
      if (!res.ok) {
        clearSession();
        return null;
      }
      const data = await res.json();
      setSession(data);
      return data.accessToken;
    } catch {
      return null;
    } finally {
      refreshPromise = null;
    }
  })();
  return refreshPromise;
}

export async function ensureAuthenticated({ redirectTo = "/pages/login.html" } = {}) {
  let token = getAccessToken();
  if (!token && isBrowser() && navigator.onLine !== false) {
    token = await refreshAccessToken();
  }
  if (!token && !getCachedUser()) {
    if (isBrowser() && redirectTo) {
      window.location.href = redirectTo;
    }
    return null;
  }
  return getCachedUser();
}

export async function apiRequest(path, options = {}) {
  const {
    method = "GET",
    body = undefined,
    headers = {},
    skipAuth = false,
    retryOn401 = true
  } = options;

  const base = getDefaultApiBaseUrl();
  const reqHeaders = { ...headers };
  if (body !== undefined && !reqHeaders["Content-Type"]) {
    reqHeaders["Content-Type"] = "application/json";
  }
  if (!skipAuth) {
    const token = getAccessToken();
    if (token) {
      reqHeaders["Authorization"] = `Bearer ${token}`;
    }
  }

  const response = await fetch(`${base}${path}`, {
    method,
    headers: reqHeaders,
    credentials: "include",
    body: body !== undefined ? (typeof body === "string" ? body : JSON.stringify(body)) : undefined
  });

  if (response.status === 401 && !skipAuth && retryOn401) {
    const nextToken = await refreshAccessToken();
    if (nextToken) {
      return apiRequest(path, { ...options, retryOn401: false });
    }
  }

  if (response.status === 204) {
    return null;
  }

  const contentType = response.headers.get("content-type") || "";
  const data = contentType.includes("application/json")
    ? await response.json().catch(() => null)
    : await response.text().catch(() => null);

  if (!response.ok) {
    const err = new Error((data && data.message) || `Request failed with status ${response.status}`);
    err.status = response.status;
    err.fieldErrors = data && data.fieldErrors ? data.fieldErrors : null;
    err.details = data && data.details ? data.details : null;
    throw err;
  }

  return data;
}
