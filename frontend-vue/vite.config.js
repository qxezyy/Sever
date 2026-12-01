import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5173,
    proxy: { '/users': 'http://localhost:8080', '/deliveries': 'http://localhost:8080', '/couriers': 'http://localhost:8080' }
  }
})