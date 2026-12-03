import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// Tarayıcı her iki servise de aynı origin'den konuşur (CORS yok, ADR-009):
// /api/chat → asistan (8081), diğer /api → sunucu (8080). Faz 10'da nginx aynı yönlendirmeyi yapar.
const server = process.env.DEPOPILOT_SERVER_URL ?? 'http://localhost:8080'
const assistant = process.env.DEPOPILOT_ASSISTANT_URL ?? 'http://localhost:8081'

export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 5173,
    strictPort: true,
    proxy: {
      // Sıra önemli: daha özel önek önce.
      '/api/chat': { target: assistant, changeOrigin: true },
      '/api': { target: server, changeOrigin: true },
    },
  },
})
