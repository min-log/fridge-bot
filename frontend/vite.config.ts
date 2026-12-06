/// <reference types="vitest/config" />
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'
import { VitePWA } from 'vite-plugin-pwa'

// 백엔드로 넘길 경로. 운영에서는 Caddy가 같은 일을 한다 (같은 출처라 쿠키·CORS 설정이 단순함).
// changeOrigin을 끄면 Host가 localhost:5173으로 유지되어, 백엔드가 OAuth 콜백 주소를
// http://localhost:5173/login/oauth2/code/{provider} 로 만든다.
const backend = process.env.BACKEND_URL ?? 'http://localhost:8080'
const backendPaths = ['/api', '/oauth2', '/login/oauth2']

export default defineConfig({
  plugins: [
    react(),
    tailwindcss(),
    VitePWA({
      registerType: 'autoUpdate',
      includeAssets: ['favicon.svg', 'apple-touch-icon.png'],
      manifest: {
        name: '냉큼 먹자',
        short_name: '냉큼 먹자',
        description: '유통기한 지나기 전에 먹자',
        lang: 'ko',
        start_url: '/',
        display: 'standalone',
        theme_color: '#f3f3f1',
        background_color: '#f3f3f1',
        icons: [
          { src: 'pwa-192.png', sizes: '192x192', type: 'image/png' },
          { src: 'pwa-512.png', sizes: '512x512', type: 'image/png' },
          { src: 'pwa-512.png', sizes: '512x512', type: 'image/png', purpose: 'maskable' },
        ],
      },
      workbox: {
        // 화면 이동은 index.html로 처리하되, 서버가 처리해야 하는 주소는 서비스 워커가 가로채지 않게 한다.
        // (빠지면 "구글로 로그인"이 서버로 가지 않고 앱 화면이 다시 뜬다)
        navigateFallbackDenylist: [/^\/api\//, /^\/oauth2\//, /^\/login\/oauth2\//, /^\/actuator\//],
        // 유통기한 알림(Web Push) 받기·누르기 처리 (public/push-sw.js)
        importScripts: ['push-sw.js'],
      },
    }),
  ],
  server: {
    proxy: Object.fromEntries(backendPaths.map((path) => [path, { target: backend, changeOrigin: false }])),
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    restoreMocks: true,
  },
})
