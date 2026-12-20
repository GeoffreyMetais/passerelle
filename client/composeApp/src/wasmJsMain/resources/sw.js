const CACHE_NAME = 'passerelle-pwa-v7';
const APP_SHELL_PATHS = [
  './',
  'index.html',
  'manifest.webmanifest',
  'composeApp.js',
  'favicon.ico',
  'icons/apple-touch-icon.png',
  'icons/icon-192.png',
  'icons/icon-512.png',
  'icons/icon-512-maskable.png',
];

function getAppShellUrls() {
  const scope = self.registration.scope;
  return APP_SHELL_PATHS.map((path) => new URL(path, scope).href);
}

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME).then((cache) => {
      return Promise.allSettled(
        getAppShellUrls().map((url) => cache.add(url))
      );
    }).then(() => self.skipWaiting())
  );
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(
        keys
          .filter((key) => key !== CACHE_NAME)
          .map((key) => caches.delete(key))
      )
    ).then(() => self.clients.claim())
  );
});

function shouldBypassCache(request) {
  if (request.method !== 'GET') return true;
  const url = new URL(request.url);
  if (url.origin !== self.location.origin) return true;
  const scope = self.registration.scope;
  if (!url.href.startsWith(scope)) return true;
  if (url.pathname.endsWith('/config.json')) return true;
  if (url.pathname.includes('/api/')) return true;
  if (url.pathname.startsWith('/d/') || url.pathname.includes('/d/')) return true;
  return false;
}

function isNetworkFirstEntrypoint(request) {
  if (request.mode === 'navigate') return true;
  const pathname = new URL(request.url).pathname;
  return (
    pathname.endsWith('/') ||
    pathname.endsWith('/index.html') ||
    pathname.endsWith('/composeApp.js') ||
    pathname.endsWith('/manifest.webmanifest')
  );
}

self.addEventListener('fetch', (event) => {
  if (shouldBypassCache(event.request)) {
    return;
  }

  // Network-First for HTML/JS entrypoints so a newly deployed composeApp.js
  // never gets served stale referencing a deleted hashed .wasm bundle.
  if (isNetworkFirstEntrypoint(event.request)) {
    event.respondWith(
      fetch(event.request)
        .then((networkResponse) => {
          if (networkResponse && networkResponse.status === 200 && networkResponse.type === 'basic') {
            const responseClone = networkResponse.clone();
            caches.open(CACHE_NAME).then((cache) => {
              cache.put(event.request, responseClone);
            });
          }
          return networkResponse;
        })
        .catch(() => caches.match(event.request))
    );
    return;
  }

  // Stale-While-Revalidate for immutable hashed .wasm bundles, icons, and resources.
  event.respondWith(
    caches.match(event.request).then((cachedResponse) => {
      const fetchPromise = fetch(event.request)
        .then((networkResponse) => {
          if (networkResponse && networkResponse.status === 200 && networkResponse.type === 'basic') {
            const responseClone = networkResponse.clone();
            caches.open(CACHE_NAME).then((cache) => {
              cache.put(event.request, responseClone);
            });
          }
          return networkResponse;
        })
        .catch(() => cachedResponse);

      return cachedResponse || fetchPromise;
    })
  );
});
