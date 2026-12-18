import { defineConfig, devices } from '@playwright/test'

const channel = process.env.SERVICEDESK_E2E_CHANNEL

export default defineConfig({
  testDir: './e2e',
  workers: 1,
  retries: 0,
  timeout: 90_000,
  expect: { timeout: process.env.SERVICEDESK_WORKSPACE_URL ? 20_000 : 5_000 },
  reporter: [['list'], ['junit', { outputFile: 'test-results/smoke.xml' }]],
  projects: [
    { name: 'chromium', use: { ...devices['Desktop Chrome'], channel } },
    { name: 'firefox', use: { ...devices['Desktop Firefox'] } },
    { name: 'webkit', use: { ...devices['Desktop Safari'] } },
  ],
  use: {
    baseURL: process.env.SERVICEDESK_E2E_URL ?? 'http://127.0.0.1:8080',
    ignoreHTTPSErrors: Boolean(process.env.SERVICEDESK_WORKSPACE_URL),
    actionTimeout: process.env.SERVICEDESK_WORKSPACE_URL ? 30_000 : 10_000,
    trace: 'off',
  },
})
