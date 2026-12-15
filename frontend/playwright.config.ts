import { defineConfig, devices } from '@playwright/test'

export default defineConfig({
  testDir: './e2e',
  workers: 1,
  retries: 0,
  timeout: 70_000,
  reporter: [['list'], ['junit', { outputFile: 'test-results/smoke.xml' }]],
  use: {
    ...devices['Desktop Chrome'],
    baseURL: process.env.SERVICEDESK_E2E_URL ?? 'http://127.0.0.1:8080',
    channel: process.env.SERVICEDESK_E2E_CHANNEL || undefined,
    trace: 'off',
  },
})
