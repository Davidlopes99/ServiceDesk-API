import { randomBytes, randomUUID } from 'node:crypto'
import { mkdir } from 'node:fs/promises'
import { resolve } from 'node:path'
import { setTimeout as delay } from 'node:timers/promises'
import { expect, test, type Browser, type Page } from '@playwright/test'

const technician = process.env.SERVICEDESK_E2E_TECHNICIAN ?? 'technician-one@servicedesk.invalid'
const secondTechnician = process.env.SERVICEDESK_E2E_TECHNICIAN_TWO ?? 'technician-two@servicedesk.invalid'
const admin = process.env.SERVICEDESK_E2E_ADMIN ?? 'administrator@servicedesk.invalid'
const password = process.env.SERVICEDESK_E2E_PASSWORD ?? ''
const api = '/api/v1'

async function captureEvidence(page: Page, name: string) {
  const root = process.env.SERVICEDESK_E2E_SHOTS
  if (!root || test.info().project.name !== 'chromium') return
  const folder = resolve(root, 'concorrencia')
  await mkdir(folder, { recursive: true })
  await page.screenshot({ path: resolve(folder, name + '.png'), fullPage: true })
}

async function login(page: Page, email: string, secret = password) {
  if (!secret) throw new Error('Configure the password for disposable demo accounts')
  await page.goto('/login')
  await page.getByLabel('E-mail').fill(email)
  await page.getByLabel('Senha', { exact: true }).fill(secret)
  await page.getByRole('button', { name: 'Entrar', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Visão geral' })).toBeVisible()
}

async function csrf(page: Page) {
  const response = await page.request.get(api + '/auth/csrf')
  expect(response.ok()).toBe(true)
  const { headerName, token } = await response.json()
  return { [headerName]: token }
}

async function requester(page: Page) {
  const email = randomUUID() + '@example.invalid'
  const secret = randomBytes(24).toString('hex')
  const result = await page.request.post(api + '/auth/register', {
    headers: await csrf(page), data: { email, password: secret, displayName: 'Solicitante M1C' },
  })
  expect(result.status()).toBe(201)
  await login(page, email, secret)
  return { email, secret }
}

async function authenticated(browser: Browser, baseURL: string, email: string) {
  const context = await browser.newContext({ baseURL })
  const page = await context.newPage()
  await login(page, email)
  return { context, page }
}

async function fixture(page: Page, label: string, count = 1) {
  const categories = await page.request.get(api + '/categories')
  expect(categories.ok()).toBe(true)
  const { id: categoryId } = (await categories.json())[0]
  const headers = await csrf(page)
  return Promise.all(Array.from({ length: count }, async (_, index) => {
    const title = label + ' ' + (index + 1)
    const response = await page.request.post(api + '/tickets', {
      headers, data: { title, categoryId, priority: 'LOW', description: 'Fixture fictícia do teste de navegador.' },
    })
    expect(response.status()).toBe(201)
    const { id } = await response.json()
    return { title, path: '/tickets/' + id, categoryId: categoryId as string }
  }))
}

const responseFor = (page: Page, suffix: string) => page.waitForResponse(response =>
  response.request().method() === 'POST' && new URL(response.url()).pathname.endsWith(suffix))

test('real paging, combined filters and requester isolation', async ({ page, browser, baseURL }) => {
  await requester(page)
  const label = 'Validação de fila ' + randomUUID().slice(0, 8)
  const [first] = await fixture(page, label, 11)
  await page.goto('/tickets')
  await page.getByLabel('Itens por página').selectOption('10')
  await page.getByLabel('Estado').selectOption('OPEN')
  await page.getByLabel('Prioridade').selectOption('LOW')
  await page.getByLabel('Categoria').selectOption(first.categoryId)
  const filtered = page.waitForResponse(response => new URL(response.url()).searchParams.get('q') === label,
    { timeout: 10_000 })
  await page.getByLabel('Pesquisar por título').fill(label)
  expect((await (await filtered).json()).totalItems).toBe(11)
  await expect(page.getByText('Página 1 / 2')).toBeVisible()
  await expect(page.locator('tbody tr')).toHaveCount(10)
  const next = page.waitForResponse(response => {
    const url = new URL(response.url())
    return url.pathname === api + '/tickets' && url.searchParams.get('page') === '1'
      && url.searchParams.get('categoryId') === first.categoryId && url.searchParams.get('q') === label
      && url.searchParams.get('status') === 'OPEN' && url.searchParams.get('priority') === 'LOW'
  }, { timeout: 10_000 })
  await page.getByRole('button', { name: 'Próxima' }).click()
  expect((await (await next).json()).totalItems).toBe(11)
  await expect(page.locator('tbody tr')).toHaveCount(1)
  await expect(page.getByText('Página 2 / 2')).toBeVisible()
  const other = await browser.newContext({ baseURL })
  try {
    const stranger = await other.newPage()
    await requester(stranger)
    await stranger.goto(first.path)
    await expect(stranger.getByText('O chamado não está disponível para esta conta.')).toBeVisible()
    await expect(stranger.getByText(first.title)).toHaveCount(0)
  } finally { await other.close() }
})

test('logout discards a pending private response, blocks missing CSRF and handles an invalidated session', async ({ page }) => {
  await requester(page)
  const [ticket] = await fixture(page, 'Privado ' + randomUUID().slice(0, 8))
  const denied = await page.request.post(api + ticket.path + '/comments', { data: { body: 'Comentário recusado' } })
  expect(denied.status()).toBe(403)
  expect((await denied.json()).code).toBe('INVALID_CSRF_TOKEN')

  let release!: () => void
  let arrived!: () => void
  const gate = new Promise<void>(resolve => { release = resolve })
  const ready = new Promise<void>(resolve => { arrived = resolve })
  await page.route('**/api/v1' + ticket.path, async route => {
    const response = await route.fetch()
    expect(response.status()).toBe(200)
    arrived()
    await gate
    // The client can have already cancelled the pending network request.
    await route.fulfill({ response }).catch(() => {})
  })
  try {
    await page.goto(ticket.path)
    await ready
    await page.getByRole('button', { name: 'Sair', exact: true }).click()
    await expect(page.getByRole('heading', { name: 'Entrar' })).toBeVisible()
  } finally { release() }
  await page.unrouteAll({ behavior: 'wait' })
  await requester(page)
  await page.goto(ticket.path)
  await expect(page.getByText('O chamado não está disponível para esta conta.')).toBeVisible()
  await expect(page.getByText(ticket.title)).toHaveCount(0)

  const logout = await page.request.post(api + '/auth/logout', { headers: await csrf(page) })
  expect(logout.status()).toBe(204)
  await page.getByRole('link', { name: 'Voltar aos chamados' }).click()
  await expect(page.getByRole('heading', { name: 'Entrar' })).toBeVisible()
  await expect(page.getByText('Sua sessão expirou. Entre novamente.')).toBeVisible()
})

test('slow submission and reduced motion keep a single real mutation', async ({ page }) => {
  await page.emulateMedia({ reducedMotion: 'reduce' })
  const initialApi: string[] = []
  const track = (request: { url: () => string }) => {
    const path = new URL(request.url()).pathname
    if (path.startsWith(api)) initialApi.push(path)
  }
  page.on('request', track)
  await page.route('**/ui-assets/*.js', async route => { await delay(600); await route.continue() })
  await page.goto('/login')
  await expect(page.getByRole('heading', { name: 'Entrar' })).toBeVisible()
  expect(initialApi).toEqual([api + '/auth/me'])
  page.off('request', track)
  await page.unroute('**/ui-assets/*.js')
  await requester(page)
  await page.getByRole('link', { name: 'Abrir chamado' }).last().click()
  await page.getByLabel('Título').fill('Rede lenta ' + randomUUID().slice(0, 8))
  await page.getByLabel('Descrição').fill('Teste fictício de envio em rede lenta.')
  await page.getByLabel('Categoria').selectOption({ label: 'Acesso' })
  let release!: () => void
  let received!: () => void
  const gate = new Promise<void>(resolve => { release = resolve })
  const pending = new Promise<void>(resolve => { received = resolve })
  let posts = 0
  await page.route('**/api/v1/tickets', async route => {
    if (route.request().method() === 'POST') {
      posts += 1
      received()
      await gate
    }
    await route.continue()
  })
  const submit = page.getByRole('button', { name: 'Registrar chamado' })
  await submit.focus()
  try {
    await page.keyboard.press('Enter')
    await pending
    await expect(page.getByRole('button', { name: 'Enviando…' })).toBeDisabled()
    await page.keyboard.press('Enter')
  } finally { release() }
  await expect(page.getByRole('heading', { name: /Rede lenta/ })).toBeVisible()
  expect(posts).toBe(1)
  expect(await page.evaluate(() => matchMedia('(prefers-reduced-motion: reduce)').matches)).toBe(true)
})

test('two technicians claim and comment competes with closing using independent sessions', async ({ page, browser, baseURL }) => {
  await requester(page)
  const [ticket] = await fixture(page, 'Concorrência M1C ' + randomUUID().slice(0, 8))
  const technicians = await Promise.all([technician, secondTechnician].map(email => authenticated(browser, baseURL!, email)))
  try {
    await Promise.all(technicians.map(({ page }) => page.goto(ticket.path)))
    const results = await Promise.all(technicians.map(async ({ page }) => {
      const response = responseFor(page, ticket.path + '/assignments')
      await page.getByRole('button', { name: 'Assumir chamado' }).click()
      return response
    }))
    expect(results.filter(result => result.status() === 200)).toHaveLength(1)
    const winnerIndex = results.findIndex(result => result.status() === 200)
    const loss = results[1 - winnerIndex]
    const lossCode = (await loss.json()).code
    expect(['NOT_FOUND', 'TICKET_VERSION_CONFLICT']).toContain(lossCode)
    const winner = technicians[winnerIndex].page
    const loser = technicians[1 - winnerIndex].page
    await expect(loser.getByText('O chamado não está disponível para esta conta.')).toBeVisible()
    await expect(loser.getByText(ticket.title)).toHaveCount(0)
    await captureEvidence(loser, '404-perda-de-acesso')
    await winner.getByRole('button', { name: 'Marcar como resolvido' }).click()
    await expect(winner.getByText('Resolvido', { exact: true }).first()).toBeVisible()

    await page.goto(ticket.path)
    await page.getByRole('button', { name: 'Encerrar chamado', exact: true }).click()
    const draft = 'Registro do técnico <em>em texto simples</em>.'
    await winner.getByLabel('Novo comentário').fill(draft)
    let commentPosts = 0
    winner.on('request', request => {
      if (request.method() === 'POST' && request.url().endsWith('/comments')) commentPosts += 1
    })
    const comment = responseFor(winner, ticket.path + '/comments')
    const close = responseFor(page, ticket.path + '/transitions')
    await Promise.all([
      winner.getByRole('button', { name: 'Enviar comentário' }).click(),
      page.getByRole('dialog').getByRole('button', { name: 'Encerrar chamado' }).click(),
    ])
    const commentResult = await comment
    const closeResult = await close
    expect([200, 409]).toContain(closeResult.status())
    expect([201, 409]).toContain(commentResult.status())
    expect(closeResult.status() === 200 || commentResult.status() === 201).toBe(true)
    const conflictCodes: string[] = []
    for (const result of [commentResult, closeResult]) {
      if (result.status() === 409) {
        const code = (await result.json()).code
        expect(['TICKET_STATE_CONFLICT', 'TICKET_VERSION_CONFLICT']).toContain(code)
        conflictCodes.push(code)
      }
    }
    if (closeResult.status() === 409) {
      await expect(page.getByRole('alert')).toBeVisible()
      await page.getByRole('button', { name: 'Encerrar chamado', exact: true }).click()
      const retry = responseFor(page, ticket.path + '/transitions')
      await page.getByRole('dialog').getByRole('button', { name: 'Encerrar chamado' }).click()
      expect((await retry).status()).toBe(200)
    }
    await expect(page.getByText('Encerrado', { exact: true }).first()).toBeVisible()
    expect(commentPosts).toBe(1)
    const history = await (await page.request.get(api + ticket.path + '/history')).json()
    expect(history.items.filter((event: { kind: string }) => event.kind === 'ASSIGNED')).toHaveLength(1)
    const comments = await (await page.request.get(api + ticket.path + '/comments')).json()
    expect(comments.items).toHaveLength(commentResult.status() === 201 ? 1 : 0)
    if (commentResult.status() === 201) {
      await page.reload()
      await expect(page.getByText(draft, { exact: true })).toBeVisible()
      await expect(page.locator('.user-text em')).toHaveCount(0)
    }
    console.log(JSON.stringify({ scenario: 'browser-race', browser: test.info().project.name, ticket: ticket.path.split('/').at(-1),
      assignment: results.map(result => result.status()), lossCode, comment: commentResult.status(),
      close: closeResult.status(), conflictCodes, savedComments: comments.items.length, commentPosts }))
  } finally { await Promise.all(technicians.map(({ context }) => context.close())) }
})

test('a stale transition refreshes the ticket and preserves the comment draft', async ({ page, browser, baseURL }) => {
  await requester(page)
  const [ticket] = await fixture(page, 'Estado M1C ' + randomUUID().slice(0, 8))
  const tech = await authenticated(browser, baseURL!, technician)
  const supervisor = await authenticated(browser, baseURL!, admin)
  try {
    await tech.page.goto(ticket.path)
    await tech.page.getByRole('button', { name: 'Assumir chamado' }).click()
    await expect(tech.page.getByRole('button', { name: 'Marcar como resolvido' })).toBeVisible()
    await tech.page.getByLabel('Novo comentário').fill('Rascunho após atualização.')
    await supervisor.page.goto(ticket.path)
    await supervisor.page.getByRole('button', { name: 'Marcar como resolvido' }).click()
    await expect(supervisor.page.getByRole('button', { name: 'Encerrar chamado' })).toBeVisible()
    const pending = responseFor(tech.page, ticket.path + '/transitions')
    await tech.page.getByRole('button', { name: 'Marcar como resolvido' }).click()
    const response = await pending
    expect(response.status()).toBe(409)
    expect((await response.json()).code).toBe('TICKET_STATE_CONFLICT')
    await expect(tech.page.getByRole('alert')).toContainText('O estado atual do chamado')
    await expect(tech.page.getByRole('button', { name: 'Marcar como resolvido' })).toHaveCount(0)
    await expect(tech.page.getByLabel('Novo comentário')).toHaveValue('Rascunho após atualização.')
    await captureEvidence(tech.page, '409-estado-e-rascunho')
  } finally { await Promise.all([tech.context.close(), supervisor.context.close()]) }
})

const restored = process.env.SERVICEDESK_E2E_RESTORED_TICKET

test('technician search is administrative and clears a selection when the search changes', async ({ page, browser, baseURL }) => {
  await requester(page)
  const [ticket] = await fixture(page, 'Seleção M2 ' + randomUUID().slice(0, 8))
  expect((await page.request.get(api + '/administration/technicians')).status()).toBe(403)
  const tech = await authenticated(browser, baseURL!, technician)
  const supervisor = await authenticated(browser, baseURL!, admin)
  try {
    expect((await tech.page.request.get(api + '/administration/technicians')).status()).toBe(403)
    const me = await (await tech.page.request.get(api + '/auth/me')).json()
    const response = await supervisor.page.request.get(api + '/administration/technicians?size=1&page=0')
    expect(response.status()).toBe(200)
    const result = await response.json()
    expect(result.items).toHaveLength(1)
    expect(Object.keys(result.items[0]).sort()).toEqual(['displayName', 'id'])
    expect(result.totalItems).toBeGreaterThanOrEqual(2)
    await supervisor.page.goto(ticket.path)
    const search = supervisor.page.getByLabel('Pesquisar técnico por nome')
    const select = supervisor.page.getByLabel('Técnico responsável')
    const assign = supervisor.page.getByRole('button', { name: 'Atribuir técnico' })
    await search.fill(me.displayName)
    await expect(select.locator(`option[value="${me.id}"]`)).toContainText(me.displayName)
    await select.selectOption(me.id)
    await expect(assign).toBeEnabled()
    await search.fill('Inexistente ' + randomUUID())
    await expect(assign).toBeDisabled()
    await expect(supervisor.page.getByText('Nenhum técnico encontrado.')).toBeVisible()
    await search.fill(me.displayName)
    await expect(select.locator(`option[value="${me.id}"]`)).toContainText(me.displayName)
    await expect(assign).toBeDisabled()
    await select.selectOption(me.id)
    await assign.click()
    await expect(supervisor.page.getByText('Atribuiu o chamado')).toBeVisible()
    await tech.page.goto(ticket.path)
    await expect(tech.page.getByRole('button', { name: 'Marcar como resolvido' })).toBeVisible()
  } finally { await Promise.all([tech.context.close(), supervisor.context.close()]) }
})

if (restored) {
  test('reads the same closed ticket and audit history after Compose recreated both containers', async ({ page }) => {
    await login(page, 'smoke-requester@example.invalid')
    await page.goto('/tickets/' + restored)
    await expect(page.getByRole('heading', { name: 'Smoke access issue' })).toBeVisible()
    await expect(page.getByText('Encerrado', { exact: true }).first()).toBeVisible()
    await expect(page.getByText('Access configuration checked.', { exact: true })).toBeVisible()
    await expect(page.locator('.timeline li')).toHaveCount(5)
  })
}
