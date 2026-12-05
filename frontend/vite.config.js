import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  test: { environment: 'jsdom' },
  server: { proxy: { '/api': process.env.API_PROXY_TARGET || 'http://localhost:8080' } }
})
