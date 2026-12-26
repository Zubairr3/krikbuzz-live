const CACHE = 'krikbuzz-v2';
const SHELL = ['/', '/manifest.webmanifest', '/icon.svg'];

function cacheable(request, url) {
  if (request.method !== 'GET' || url.origin !== self.location.origin) return false;
  if (request.mode === 'navigate' || url.pathname.startsWith('/assets/')) return true;
  if (url.pathname === '/manifest.webmanifest' || url.pathname === '/sw.js') return true;

  // These match reads are public. Never cache private account data such as /predictions/mine.
  return url.pathname === '/api/matches'
    || /^\/api\/matches\/[^/]+\/(scoreboard|balls|chat|leaderboard|predictions\/next)$/.test(url.pathname)
    || /^\/api\/matches\/[^/]+\/innings\/\d+\/\d+\/summary$/.test(url.pathname);
}

self.addEventListener('install', event => {
  event.waitUntil(caches.open(CACHE).then(cache => cache.addAll(SHELL)));
  self.skipWaiting();
});

self.addEventListener('activate', event => {
  event.waitUntil(caches.keys().then(keys => Promise.all(
    keys.filter(key => key.startsWith('krikbuzz-') && key !== CACHE).map(key => caches.delete(key)),
  )).then(() => self.clients.claim()));
});

self.addEventListener('fetch', event => {
  const request = event.request;
  const url = new URL(request.url);
  if (!cacheable(request, url)) return;

  // Cache keys omit Authorization because only public match reads reach this path.
  const cacheRequest = new Request(request.url, { method: 'GET' });
  event.respondWith(fetch(request).then(response => {
    if (response.ok) {
      const copy = response.clone();
      caches.open(CACHE).then(cache => cache.put(cacheRequest, copy));
    }
    return response;
  }).catch(() => caches.match(cacheRequest).then(cached => {
    if (cached) return cached;
    if (request.mode === 'navigate') return caches.match('/');
    throw new Error('Offline and no cached response is available');
  })));
});

self.addEventListener('push', event => {
  let data = { title: 'Krikbuzz Live', body: 'A wicket just fell.' };
  try { data = { ...data, ...event.data.json() }; } catch { /* Use the default notification. */ }
  event.waitUntil(self.registration.showNotification(data.title, {
    body: data.body,
    tag: 'krikbuzz-wicket',
    data: { url: '/' },
  }));
});

self.addEventListener('notificationclick', event => {
  event.notification.close();
  event.waitUntil(self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then(windows => {
    const existing = windows.find(client => new URL(client.url).origin === self.location.origin);
    return existing ? existing.focus() : self.clients.openWindow('/');
  }));
});
