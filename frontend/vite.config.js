import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const proxy = { '/api': env.FLOWLINE_API_TARGET || 'http://localhost:8080' }

  return {
    plugins: [vue()],
    server: { proxy },
    preview: { proxy },
  }
})
