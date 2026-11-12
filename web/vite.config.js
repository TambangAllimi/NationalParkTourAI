import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'
import process from 'node:process'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    // 개발 중 /api/* 요청을 Spring Boot(localhost:8080)로 넘겨요.
    // 화면 코드는 계속 '/api/v1/...' 상대경로만 써요.
    proxy: {
      '/api': {
        target: process.env.NPJ_API_ORIGIN || 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
})
