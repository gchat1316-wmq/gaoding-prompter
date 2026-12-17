const cacheName = "gaoding-iphone-060a";
const files = [
  "./",
  "./index.html",
  "./studio.css",
  "./studio.js",
  "./media.js",
  "./speech.js",
  "./app.webmanifest",
  "./icon.png",
  "./poster.jpg",
];
self.addEventListener("install", (event) =>
  event.waitUntil(caches.open(cacheName).then((cache) => cache.addAll(files))),
);
self.addEventListener("activate", (event) =>
  event.waitUntil(
    (async () => {
      for (const k of await caches.keys())
        if (k.startsWith("gaoding-iphone-") && k !== cacheName)
          await caches.delete(k);
      await self.clients.claim();
    })(),
  ),
);
self.addEventListener("fetch", (event) => {
  const req = event.request;
  if (
    req.method !== "GET" ||
    req.headers.has("range") ||
    !req.url.startsWith(self.registration.scope)
  )
    return;
  event.respondWith(
    (async () => {
      const cache = await caches.open(cacheName);
      const hit = await cache.match(req);
      if (hit) return hit;
      const result = await fetch(req);
      if (
        result.ok &&
        result.status === 200 &&
        req.url.endsWith("/lib/vosk.js")
      )
        await cache.put(req, result.clone()).catch(() => {});
      return result;
    })(),
  );
});
