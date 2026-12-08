import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// Сборка идёт прямо в static бэкенда: на выходе один jar, который отдаёт и API, и интерфейс.
export default defineConfig({
  plugins: [react()],
  build: {
    outDir: '../backend/src/main/resources/static',
    emptyOutDir: true
  },
  server: {
    port: 5173,
    proxy: {
      '/api': 'http://127.0.0.1:8080'
    }
  }
})
