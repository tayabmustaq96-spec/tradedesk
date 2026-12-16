import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// /api goes to the Spring Boot backend, so the session cookie stays same-origin
export default defineConfig({
  plugins: [react()],
  server: { port: 5173, proxy: { '/api': 'http://localhost:8080' } },
})
