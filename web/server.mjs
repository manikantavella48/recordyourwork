import http from "node:http";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const WEB_ROOT = __dirname;
const PORT = Number(process.env.WEB_PORT || 3000);
const API_HOST = process.env.API_HOST || "127.0.0.1";
const API_PORT = Number(process.env.API_PORT || 8080);

const MIME_TYPES = {
  ".html": "text/html; charset=utf-8",
  ".js": "application/javascript; charset=utf-8",
  ".mjs": "application/javascript; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".svg": "image/svg+xml",
  ".png": "image/png",
  ".ico": "image/x-icon",
  ".txt": "text/plain; charset=utf-8"
};

function shouldProxy(urlPath) {
  return (
    urlPath.startsWith("/api/") ||
    urlPath.startsWith("/actuator/") ||
    urlPath.startsWith("/swagger-ui") ||
    urlPath.startsWith("/v3/api-docs") ||
    urlPath.startsWith("/h2-console")
  );
}

function proxyRequest(req, res) {
  const proxyReq = http.request(
    {
      hostname: API_HOST,
      port: API_PORT,
      path: req.url,
      method: req.method,
      headers: {
        ...req.headers,
        host: `${API_HOST}:${API_PORT}`
      }
    },
    (proxyRes) => {
      res.writeHead(proxyRes.statusCode || 502, proxyRes.headers);
      proxyRes.pipe(res);
    }
  );

  proxyReq.on("error", (err) => {
    if (!res.headersSent) {
      res.writeHead(502, { "Content-Type": "application/json" });
      res.end(JSON.stringify({ message: `Backend unavailable: ${err.message}` }));
    }
  });

  req.pipe(proxyReq);
}

function serveStatic(req, res) {
  const urlObj = new URL(req.url, `http://127.0.0.1:${PORT}`);
  let relPath = decodeURIComponent(urlObj.pathname);
  if (relPath === "/") {
    relPath = "/index.html";
  }

  const candidate = path.resolve(WEB_ROOT, `.${relPath}`);
  if (!candidate.startsWith(WEB_ROOT)) {
    res.writeHead(403, { "Content-Type": "text/plain" });
    res.end("Forbidden");
    return;
  }

  fs.stat(candidate, (err, stat) => {
    if (err || !stat.isFile()) {
      res.writeHead(404, { "Content-Type": "text/plain" });
      res.end("Not Found");
      return;
    }
    const ext = path.extname(candidate).toLowerCase();
    res.writeHead(200, { "Content-Type": MIME_TYPES[ext] || "application/octet-stream" });
    fs.createReadStream(candidate).pipe(res);
  });
}

const server = http.createServer((req, res) => {
  if (shouldProxy(req.url || "/")) {
    proxyRequest(req, res);
  } else {
    serveStatic(req, res);
  }
});

server.listen(PORT, "127.0.0.1", () => {
  console.log(`RecordYourWork Web UI listening on http://localhost:${PORT} (proxying /api -> http://${API_HOST}:${API_PORT})`);
});
