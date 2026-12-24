import { randomBytes } from 'node:crypto'
import { mkdir } from 'node:fs/promises'
import { resolve } from 'node:path'
import { setTimeout as hold } from 'node:timers/promises'
import { chromium, expect } from '@playwright/test'

const baseURL = process.env.SERVICEDESK_E2E_URL
const demoPassword = process.env.SERVICEDESK_E2E_PASSWORD
const technician = process.env.SERVICEDESK_E2E_TECHNICIAN ?? 'technician-one@servicedesk.invalid'
const output = process.env.SERVICEDESK_E2E_VIDEO
if (!baseURL || !['127.0.0.1', 'localhost'].includes(new URL(baseURL).hostname) || !demoPassword || !output) {
  throw new Error('Use a disposable loopback instance and set SERVICEDESK_E2E_PASSWORD and SERVICEDESK_E2E_VIDEO')
}

await mkdir(output, { recursive: true })
const browser = await chromium.launch()
const context = await browser.newContext({
  baseURL,
  viewport: { width: 1280, height: 800 },
  recordVideo: { dir: output, size: { width: 1280, height: 800 } },
})
const api = context.request
const nonce = randomBytes(4).toString('hex')
const owner = 'video-' + nonce + '@example.invalid'
const password = randomBytes(24).toString('hex')

async function csrf() {
  const response = await api.get('/api/v1/auth/csrf')
  if (!response.ok()) throw new Error('CSRF unavailable')
  const { headerName, token } = await response.json()
  return { [headerName]: token }
}

async function authenticate(email, secret) {
  const response = await api.post('/api/v1/auth/login', { form: { email, password: secret }, headers: await csrf() })
  if (response.status() !== 204) throw new Error('Login failed for recording fixture')
}

async function switchAccount(email, secret) {
  const response = await api.post('/api/v1/auth/logout', { headers: await csrf() })
  if (response.status() !== 204) throw new Error('Logout failed for recording fixture')
  await authenticate(email, secret)
}

try {
  const registration = await api.post('/api/v1/auth/register', {
    headers: await csrf(),
    data: { email: owner, password, displayName: 'Marina Costa · conta fictícia' },
  })
  if (registration.status() !== 201) throw new Error('Could not register recording fixture')
  await authenticate(owner, password)

  const page = await context.newPage()
  const title = 'Restaurar acesso à pasta de suporte'
  const comment = 'Permissões revisadas e acesso confirmado na estação de teste.'
  await page.goto('/tickets/new')
  await page.getByLabel('Título').fill(title)
  await page.getByLabel('Descrição').fill('Após a troca de equipe, a pasta de procedimentos deixou de aparecer.')
  await page.getByLabel('Categoria').selectOption({ label: 'Acesso' })
  await page.getByLabel('Prioridade').selectOption('HIGH')
  await hold(4400)
  await page.getByRole('button', { name: 'Registrar chamado' }).click()
  await expect(page.getByRole('heading', { name: title })).toBeVisible()
  const path = new URL(page.url()).pathname
  await hold(4300)

  await switchAccount(technician, demoPassword)
  await page.goto(path)
  await expect(page.getByRole('button', { name: 'Assumir chamado' })).toBeVisible()
  await hold(3800)
  await page.getByRole('button', { name: 'Assumir chamado' }).click()
  await page.getByLabel('Novo comentário').fill(comment)
  await hold(4200)
  await page.getByRole('button', { name: 'Enviar comentário' }).click()
  await expect(page.getByText(comment, { exact: true })).toBeVisible()
  await hold(4300)
  await page.getByRole('button', { name: 'Marcar como resolvido' }).click()
  await expect(page.getByText('Resolvido', { exact: true }).first()).toBeVisible()
  await hold(4400)

  await switchAccount(owner, password)
  await page.goto(path)
  await page.getByRole('button', { name: 'Encerrar chamado', exact: true }).click()
  await hold(3800)
  await page.getByRole('dialog').getByRole('button', { name: 'Encerrar chamado' }).click()
  await expect(page.getByText('Encerrado', { exact: true }).first()).toBeVisible()
  await page.getByRole('heading', { name: 'Histórico' }).scrollIntoViewIfNeeded()
  await expect(page.locator('.timeline li')).toHaveCount(5)
  await hold(5900)

  const video = page.video()
  await page.close()
  const raw = await video.path()
  await video.saveAs(resolve(output, 'ServiceDesk-fluxo-real.webm'))
  const { unlink } = await import('node:fs/promises')
  await unlink(raw)
} finally {
  await context.close()
  await browser.close()
}
