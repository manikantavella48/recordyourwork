import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

import { getSkeletonHtml, registerPageCleanup, runPageCleanups } from "../js/router.js";

const WEB_ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");

test("Skeleton placeholders and cleanup registry work as expected", () => {
  const listHtml = getSkeletonHtml("list");
  assert.match(listHtml, /class="skeleton skeleton-line/);

  const cardsHtml = getSkeletonHtml("cards");
  assert.match(cardsHtml, /class="skeleton skeleton-card"/);

  let cleanupCount = 0;
  registerPageCleanup(() => {
    cleanupCount += 1;
  });
  runPageCleanups();
  runPageCleanups();
  assert.equal(cleanupCount, 1);
});

test("All HTML modules include anti-flash theme boot and preloads", () => {
  const htmlFiles = [
    "index.html",
    ...fs
      .readdirSync(path.join(WEB_ROOT, "pages"))
      .filter((f) => f.endsWith(".html"))
      .map((f) => `pages/${f}`)
  ];
  assert.equal(htmlFiles.length, 22);

  const authOnly = new Set(["index.html", "pages/login.html", "pages/register.html"]);

  for (const rel of htmlFiles) {
    const html = fs.readFileSync(path.join(WEB_ROOT, rel), "utf8");
    assert.ok(html.includes('<script src="/js/theme-boot.js"></script>'), `${rel} missing theme-boot.js`);
    assert.ok(html.includes('<link rel="preload" href="/css/style.css" as="style" />'), `${rel} missing style.css preload`);

    if (!authOnly.has(rel)) {
      assert.ok(html.includes('<link rel="modulepreload" href="/js/navigation.js" />'), `${rel} missing navigation.js modulepreload`);
      assert.ok(html.includes('<link rel="modulepreload" href="/js/router.js" />'), `${rel} missing router.js modulepreload`);
    }
  }
});

test("All Service Worker static assets exist on disk", () => {
  const swSource = fs.readFileSync(path.join(WEB_ROOT, "service-worker.js"), "utf8");
  const match = swSource.match(/const STATIC_ASSETS = \[([\s\S]*?)\];/);
  assert.ok(match, "STATIC_ASSETS array missing in service-worker.js");

  const assetPaths = [...match[1].matchAll(/"([^"]+)"/g)].map((m) => m[1]);
  assert.ok(assetPaths.includes("/js/theme-boot.js"));
  assert.ok(assetPaths.includes("/js/router.js"));

  for (const assetPath of assetPaths) {
    const target = assetPath === "/" ? "index.html" : assetPath.slice(1);
    assert.ok(fs.existsSync(path.join(WEB_ROOT, target)), `Missing static asset: ${assetPath}`);
  }
});
