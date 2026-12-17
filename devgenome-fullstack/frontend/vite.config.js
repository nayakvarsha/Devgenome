import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// Proxies API + WebSocket calls to the Spring Boot backend during local dev,
// so the frontend can just call relative paths like /api/... and /ws.
export default defineConfig({
  plugins: [react()],
  // sockjs-client expects Node's `global` object, which doesn't exist in
  // the browser. Vite doesn't polyfill it by default, so we alias it to
  // globalThis (the standard browser equivalent) — without this,
  // sockjs-client throws "ReferenceError: global is not defined" as soon
  // as it's imported.
  define: {
    global: 'globalThis',
  },
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
      '/ws': {
        target: 'http://localhost:8080',
        ws: true,
        changeOrigin: true,
      },
      '/oauth2': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
      '/login': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
})
