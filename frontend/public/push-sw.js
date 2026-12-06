// 유통기한 알림을 받아 보여 준다. vite-plugin-pwa가 만든 서비스 워커가 이 파일을 불러온다 (vite.config.ts importScripts).
// 내용은 서버 PushMessage: { title, body, tag, url }
self.addEventListener('push', (event) => {
  let message = { title: '냉큼 먹자', body: '', tag: 'fridge-bot', url: '/' }
  try {
    message = { ...message, ...event.data.json() }
  } catch {
    // 내용이 없거나 JSON이 아니면 기본 문구
  }
  event.waitUntil(
    self.registration.showNotification(message.title, {
      body: message.body,
      tag: message.tag,
      // 같은 tag의 새 알림도 소리·진동으로 알린다 (하루 한 번 오는 알림이 조용히 바뀌지 않게)
      renotify: true,
      icon: '/pwa-192.png',
      badge: '/pwa-192.png',
      lang: 'ko',
      data: { url: message.url },
    }),
  )
})

// 알림을 누르면 열려 있는 앱 창으로 가고, 없으면 새로 연다
self.addEventListener('notificationclick', (event) => {
  event.notification.close()
  const url = new URL(event.notification.data?.url ?? '/', self.location.origin).href
  event.waitUntil(
    self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((windows) => {
      const open = windows.find((w) => new URL(w.url).origin === self.location.origin)
      if (open) return open.focus().then((w) => w.navigate(url)).catch(() => self.clients.openWindow(url))
      return self.clients.openWindow(url)
    }),
  )
})
