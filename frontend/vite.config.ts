import { defineConfig } from 'vite'

// Киоск ходит в Java-бэкенд по /api: в dev и в preview Vite проксирует запросы на 127.0.0.1:8080,
// поэтому CORS не нужен. Пульт и /admin работают с C++ сервисом напрямую по WebSocket и прокси не используют.
const backend = process.env.BACKEND_URL ?? 'http://127.0.0.1:8080'
const proxy = { '/api': { target: backend, changeOrigin: false } }

export default defineConfig({
  server: { proxy },
  preview: { proxy },
})
