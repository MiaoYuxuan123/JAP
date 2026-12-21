import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  // 组件入口不执行 Element Plus 全量安装，路由可以独立加载表格和日期选择器。
  resolve: { alias: [{ find: /^element-plus$/, replacement: 'element-plus/es/components/index.mjs' }] },
  build: {
    rollupOptions: {
      output: {
        // 将稳定的 Vue 运行时单独缓存，业务页面更新时复用。
        manualChunks: { 'vue-runtime': ['vue', 'vue-router', 'pinia'] }
      }
    }
  },
  test: { environment: 'jsdom' },
  server: { proxy: { '/api': process.env.API_PROXY_TARGET || 'http://localhost:8080' } }
})
