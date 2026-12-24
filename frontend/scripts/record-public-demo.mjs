import { mkdir } from 'node:fs/promises'
import { resolve } from 'node:path'
import { setTimeout as hold } from 'node:timers/promises'
import { chromium, expect } from '@playwright/test'

const origin = 'https://servicedesk-api-servicedesk-demo.up.railway.app'
const output = process.env.SERVICEDESK_E2E_VIDEO
if (!output) throw new Error('Set SERVICEDESK_E2E_VIDEO to a local output directory')
await mkdir(output, { recursive: true })

// A single warm-up request and, if needed, one retry for the documented cold start.
const started = Date.now()
let health = await fetch(origin + '/actuator/health')
console.log(JSON.stringify({ probe: 'initial health', status: health.status, ms: Date.now() - started }))
if (health.status === 502) {
  await hold(5000)
  const retry = Date.now()
  health = await fetch(origin + '/actuator/health')
  console.log(JSON.stringify({ probe: 'retry', status: health.status, ms: Date.now() - retry }))
}
if (!health.ok) throw new Error('Public demonstration is unavailable')

const browser = await chromium.launch({ channel: process.env.SERVICEDESK_E2E_CHANNEL || undefined })
const context = await browser.newContext({ baseURL: origin, viewport: { width: 1280, height: 800 },
  recordVideo: { dir: output, size: { width: 1280, height: 800 } } })
const page = await context.newPage()
const errors = []
page.on('pageerror', error => errors.push(error.message))
try {
  await page.goto('/login')
  await expect(page.getByRole('button', { name: 'Iniciar demonstração' })).toBeVisible()
  await hold(2500)
  await page.getByRole('button', { name: 'Iniciar demonstração' }).click()
  await expect(page.getByRole('heading', { name: 'Visão geral' })).toBeVisible({ timeout: 90000 })
  await hold(1500)
  await page.screenshot({ path: resolve(output, 'dashboard.png') })
  await page.setViewportSize({ width: 1280, height: 640 })
  await page.screenshot({ path: resolve(output, 'social-preview.png') })
  await page.setViewportSize({ width: 1280, height: 800 })
  await page.getByRole('main').getByRole('link', { name: 'Abrir chamado' }).click()
  await expect(page.getByLabel('Categoria')).toBeEnabled()
  await page.getByLabel('Categoria').selectOption({ index: 1 })
  await hold(2400)
  await page.getByRole('button', { name: 'Registrar chamado' }).click()
  await expect(page.getByRole('heading', { name: 'Problema na impressora de teste' })).toBeVisible()
  await hold(2000)
  await page.getByLabel('Perfil da demonstração').selectOption('ADMIN')
  await expect(page.getByRole('banner').getByText('Demo Administrator', { exact: true })).toBeVisible()
  await expect(page.getByLabel('Técnico responsável')).toBeEnabled()
  await page.getByLabel('Técnico responsável').selectOption({ index: 1 })
  await hold(2400)
  await page.getByRole('button', { name: 'Atribuir técnico' }).click()
  await expect(page.getByText('Atribuiu o chamado')).toBeVisible()
  await page.screenshot({ path: resolve(output, 'admin-assignment.png') })
  await hold(2000)
  await page.getByLabel('Perfil da demonstração').selectOption('TECHNICIAN')
  await expect(page.getByRole('banner').getByText('Demo Technician', { exact: true })).toBeVisible()
  await page.getByLabel('Novo comentário').selectOption({ index: 1 })
  await page.getByRole('button', { name: 'Enviar comentário' }).click()
  await expect(page.locator('p.user-text').filter({ hasText: 'Verifiquei o problema fictício.' })).toBeVisible()
  await hold(2000)
  await page.getByRole('button', { name: 'Marcar como resolvido' }).click()
  await expect(page.getByText('Resolvido', { exact: true }).first()).toBeVisible()
  await hold(2000)
  await page.getByLabel('Perfil da demonstração').selectOption('REQUESTER')
  await expect(page.getByRole('banner').getByText('Demo Requester', { exact: true })).toBeVisible()
  await page.getByRole('button', { name: 'Encerrar chamado', exact: true }).click()
  await hold(2000)
  await page.getByRole('dialog').getByRole('button', { name: 'Encerrar chamado' }).click()
  await expect(page.getByText('Encerrado', { exact: true }).first()).toBeVisible()
  await page.getByRole('heading', { name: 'Histórico' }).scrollIntoViewIfNeeded()
  await hold(2500)
  await page.screenshot({ path: resolve(output, 'closed-ticket.png') })
  await hold(2000)
  expect(errors).toEqual([])
  const video = page.video()
  await page.close()
  await video.saveAs(resolve(output, 'ServiceDesk-public-demo.webm'))
  console.log('Public demonstration workflow and capture completed.')
} finally {
  await context.close()
  await browser.close()
}
