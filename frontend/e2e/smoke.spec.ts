import { randomBytes, randomUUID } from 'node:crypto'
import { mkdir } from 'node:fs/promises'
import { resolve } from 'node:path'
import AxeBuilder from '@axe-core/playwright'
import { expect, test, type Page } from '@playwright/test'

const password = process.env.SERVICEDESK_E2E_PASSWORD
const technician = process.env.SERVICEDESK_E2E_TECHNICIAN ?? 'technician-one@servicedesk.invalid'
const admin = process.env.SERVICEDESK_E2E_ADMIN ?? 'administrator@servicedesk.invalid'
const output = process.env.SERVICEDESK_E2E_SHOTS

async function capture(page: Page, name: string) {
  if (!output) return
  await expect(page.getByRole('status').filter({ hasText: 'Carregando…' })).toHaveCount(0)
  await mkdir(output, { recursive: true })
  await page.screenshot({ path: resolve(output, name + '.png'), fullPage: true })
}

async function login(page: Page, email: string, secret: string) {
  await page.goto('/login')
  await page.getByLabel('E-mail').fill(email)
  await page.getByLabel('Senha', { exact: true }).fill(secret)
  await page.getByRole('button', { name: 'Entrar', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Visão geral' })).toBeVisible()
}

async function logout(page: Page) {
  await page.getByRole('button', { name: 'Sair', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Entrar' })).toBeVisible()
}

async function audit(page: Page) {
  const result = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa']).analyze()
  expect(result.violations.map(issue => ({ id: issue.id, nodes: issue.nodes.map(node => node.target) }))).toEqual([])
}

test('real browser workflow, roles, pages and accessibility on the packaged application', async ({ page }) => {
  if (!password) throw new Error('Set SERVICEDESK_E2E_PASSWORD for the provisioned technician and admin')
  const browserErrors: string[] = []
  page.on('pageerror', error => browserErrors.push(error.message))
  page.on('console', message => {
    if (message.type() === 'error' && !/401 \(/.test(message.text())) {
      browserErrors.push(message.text() + ' ' + message.location().url)
    }
  })
  const key = randomUUID().slice(0, 8)
  const requester = 'review-' + key + '@example.invalid'
  const requesterPassword = randomBytes(24).toString('hex')
  const title = 'Acesso à estação ' + key
  const note = 'Acesso validado. Referência interna <SD-942>.'

  await page.goto('/login')
  await expect(page.getByRole('heading', { name: 'Entrar' })).toBeVisible()
  await audit(page)
  await capture(page, '01-login')
  await page.getByRole('link', { name: 'Criar conta' }).click()
  await expect(page.getByRole('heading', { name: 'Criar conta' })).toBeVisible()
  await audit(page)
  await capture(page, '02-cadastro')
  await page.getByLabel('Nome completo').fill('Solicitante de teste')
  await page.getByLabel('E-mail').fill(requester)
  await page.getByLabel('Senha', { exact: true }).fill(requesterPassword)
  await page.getByLabel('Confirme a senha').fill('different')
  await page.getByRole('button', { name: 'Criar conta', exact: true }).click()
  await expect(page.getByText('As senhas devem ser iguais.')).toBeVisible()
  await page.getByLabel('Confirme a senha').fill(requesterPassword)
  await page.getByRole('button', { name: 'Criar conta', exact: true }).click()
  await expect(page.getByText('Conta criada. Entre para continuar.')).toBeVisible()
  await login(page, requester, requesterPassword)
  await page.getByRole('link', { name: 'Abrir chamado' }).last().click()
  await expect(page.getByLabel('Categoria')).toBeEnabled()
  await audit(page)
  await capture(page, '04-abertura')
  await page.getByLabel('Título').fill(title)
  await page.getByLabel('Descrição').fill('A estação de teste perdeu a permissão após a troca de conta.')
  await page.getByLabel('Categoria').selectOption({ label: 'Acesso' })
  await page.getByLabel('Prioridade').selectOption('HIGH')
  await page.getByRole('button', { name: 'Registrar chamado' }).click()
  await expect(page.getByRole('heading', { name: title })).toBeVisible()
  const ticketPath = new URL(page.url()).pathname
  if (output) {
    await page.goto('/')
    await expect(page.locator('.metric strong')).toHaveCount(4)
    await capture(page, '03-solicitante')
    await page.getByRole('link', { name: 'Visão geral' }).focus()
    await page.goto(ticketPath)
  }
  await page.reload()
  await expect(page.getByRole('heading', { name: title })).toBeVisible()
  await page.getByLabel('Novo comentário').fill(note)
  await page.getByRole('button', { name: 'Enviar comentário' }).click()
  await expect(page.getByText(note, { exact: true })).toBeVisible()
  await expect(page.getByText('Adicionou um comentário')).toBeVisible()
  await capture(page, '05-detalhe-comentarios-historico')
  await logout(page)
  await expect(page.getByText(title)).toHaveCount(0)

  await login(page, technician, password)
  const technicianAccount = await page.evaluate(async () => (await (await fetch('/api/v1/auth/me')).json()) as { id: string; displayName: string })
  await page.goto('/tickets')
  await expect(page.getByRole('link', { name: title })).toBeVisible()
  await audit(page)
  await capture(page, '06-fila-tecnica')
  const searched = page.waitForResponse(response => response.url().includes('/api/v1/tickets?')
    && new URL(response.url()).searchParams.get('q') === key && response.ok())
  await page.getByLabel('Pesquisar por título').fill(key)
  await searched
  await expect(page.getByRole('link', { name: title })).toBeVisible()
  await page.getByRole('link', { name: title }).click()
  await expect(page.getByLabel('Novo comentário')).toHaveCount(0)
  await expect(page.getByRole('button', { name: 'Assumir chamado' })).toBeVisible()
  await logout(page)

  await login(page, admin, password)
  await page.goto(ticketPath)
  await expect(page.getByLabel('Técnico responsável')).toBeEnabled()
  await audit(page)
  await page.getByLabel('Pesquisar técnico por nome').fill(technicianAccount.displayName)
  await expect(page.getByLabel('Técnico responsável').locator(`option[value="${technicianAccount.id}"]`)).toContainText(technicianAccount.displayName)
  await page.getByLabel('Técnico responsável').selectOption(technicianAccount.id)
  await capture(page, '07-administracao')
  await page.getByRole('button', { name: 'Atribuir técnico' }).click()
  await expect(page.getByText('Atribuiu o chamado')).toBeVisible()
  await logout(page)

  await login(page, technician, password)
  await page.goto('/tickets')
  await page.getByRole('button', { name: 'Atribuídos a mim' }).click()
  await page.getByLabel('Pesquisar por título').fill(key)
  await page.getByRole('link', { name: title }).click()
  await page.getByRole('button', { name: 'Marcar como resolvido' }).click()
  await expect(page.getByRole('button', { name: 'Marcar como resolvido' })).toHaveCount(0)
  await expect(page.getByText('Alterou o estado', { exact: true })).toBeVisible()
  await logout(page)

  await login(page, requester, requesterPassword)
  await page.goto(ticketPath)
  const close = page.getByRole('button', { name: 'Encerrar chamado', exact: true })
  await close.click()
  const dialog = page.getByRole('dialog')
  await expect(dialog.getByRole('button', { name: 'Cancelar' })).toBeFocused()
  await page.keyboard.press('Escape')
  await expect(close).toBeFocused()
  await close.click()
  await dialog.getByRole('button', { name: 'Encerrar chamado' }).click()
  await expect(page.getByLabel('Novo comentário')).toHaveCount(0)
  await expect(page.getByText('Encerrado', { exact: true }).first()).toBeVisible()
  await audit(page)
  await capture(page, '08-tema-claro')
  await page.getByRole('button', { name: 'Tema escuro' }).click()
  await audit(page)
  await capture(page, '09-tema-escuro')
  await page.getByRole('button', { name: 'Idioma PT' }).click()
  await expect(page.getByRole('heading', { name: 'History' })).toBeVisible()
  await page.getByRole('button', { name: 'Language EN' }).click()

  for (const width of [320, 390, 768, 1280, 1440, 1920]) {
    await page.setViewportSize({ width, height: 920 })
    await expect(page.getByRole('heading', { name: title })).toBeVisible()
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
  }
  await page.setViewportSize({ width: 390, height: 844 })
  await capture(page, '10-mobile')
  await page.goto('/tickets')
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(390)
  await capture(page, '11-fila-mobile')
  const menu = page.getByRole('button', { name: 'Alternar navegação' })
  await expect(page.getByRole('main')).toBeFocused()
  await menu.focus()
  await expect(menu).toBeFocused()
  await menu.press('Space')
  await expect(page.getByRole('link', { name: 'Visão geral' })).toBeVisible()
  await expect(page.getByRole('link', { name: 'Visão geral' })).toBeFocused()
  await page.keyboard.press('Escape')
  await expect(menu).toBeFocused()
  await menu.press('Space')
  await expect(page.getByRole('link', { name: 'Visão geral' })).toBeFocused()
  await page.keyboard.press('Enter')
  await expect(page.getByRole('heading', { name: 'Visão geral' })).toBeVisible()

  const unknown = await page.request.get('/api/v1/absent')
  expect(unknown.status()).toBe(404)
  expect(unknown.headers()['content-type']).toContain('application/problem+json')
  const health = await page.request.get('/actuator/health')
  expect(health.status()).toBe(200)
  expect(await health.json()).toEqual({ status: 'UP' })
  const html = await page.request.get(ticketPath)
  expect(html.headers()['cache-control']).toContain('no-cache')
  const bundledScript = (await html.text()).match(/src="(\/ui-assets\/[^"]+\.js)"/)?.[1]
  expect(bundledScript).toBeTruthy()
  const script = await page.request.get(bundledScript!)
  expect(script.status()).toBe(200)
  expect(script.headers()['cache-control']).toContain('immutable')
  const swagger = await page.request.get('/v3/api-docs')
  expect(swagger.status()).toBe(200)
  expect((await swagger.json()).paths['/api/v1/tickets']).toBeTruthy()
  expect(browserErrors).toEqual([])
})
