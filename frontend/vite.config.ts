import { defineConfig } from 'vitest/config'

const backend = process.env.SERVICEDESK_VITE_TARGET ?? 'http://127.0.0.1:8080'

export default defineConfig({
  server: {
    host: '127.0.0.1',
    strictPort: true,
    proxy: { '/api/': backend, '/app-config.json': backend, '/actuator/': backend },
  },
  build: { assetsDir: 'ui-assets' },
  test: { environment: 'jsdom', include: ['src/**/*.test.{ts,tsx}'] },
})
