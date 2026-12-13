import assert from 'node:assert/strict'
import { execFileSync, spawn } from 'node:child_process'
import { randomBytes } from 'node:crypto'
import { mkdir } from 'node:fs/promises'
import { createServer as createSocket } from 'node:net'
import { once } from 'node:events'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from 'playwright-core'
import { createServer } from 'vite'

const origin = 'http://127.0.0.1:5173'
const secret = () => randomBytes(24).toString('hex')
const seed = {
  POSTGRES_DB: 'ticketing', POSTGRES_USER: 'ticketing', POSTGRES_PASSWORD: secret(),
  ADMIN_EMAIL: 'curator@example.test', ADMIN_PASSWORD: secret(),
  JWT_SECRET: randomBytes(48).toString('base64'), FRONTEND_ORIGIN: origin,
  SERVER_ADDRESS: '127.0.0.1', SERVER_PORT: '8080',
  SPRING_DATASOURCE_URL: 'jdbc:postgresql://127.0.0.1:5434/ticketing',
}
const output = process.argv.includes('--capture') ? '../docs/screenshots' : '../backend/target/browser'
await mkdir(output, { recursive: true })
for (const port of [5434, 8080, 5173]) {
  const socket = createSocket().listen(port, '127.0.0.1')
  await once(socket, 'listening')
  socket.close()
  await once(socket, 'close')
}
const docker = (...args) => execFileSync('docker', args, { encoding: 'utf8', env: { ...process.env, ...seed } }).trim()
const db = docker('run', '-d', '--rm', '--tmpfs', '/var/lib/postgresql/data', '-p', '127.0.0.1:5434:5432',
  '-e', 'POSTGRES_USER', '-e', 'POSTGRES_PASSWORD', '-e', 'POSTGRES_DB', 'postgres:17.11')
assert.match(db, /^[0-9a-f]{64}$/)
let api, vite, browser
try {
  for (let i = 0; ; i++) {
    try { docker('exec', db, 'pg_isready', '-q', '-h', '127.0.0.1', '-U', 'ticketing'); break }
    catch { if (i > 45) throw new Error('PostgreSQL did not start'); await delay(500) }
  }
  api = spawn('java', ['-jar', 'target/ticketing-0.0.1-SNAPSHOT.jar'],
    { cwd: '../backend', stdio: 'ignore', env: { ...process.env, ...seed } })
  for (let i = 0; ; i++) {
    if (api.exitCode !== null || i > 120) throw new Error('Backend did not start')
    if (await fetch('http://127.0.0.1:8080/api/health').then(r => r.ok).catch(() => false)) break
    await delay(500)
  }
  vite = await createServer({ server: { host: '127.0.0.1' } })
  await vite.listen()
  browser = await chromium.launch({ channel: 'chrome', headless: true })
  const page = await browser.newPage({ viewport: { width: 1487, height: 1058 } })
  page.setDefaultTimeout(9000)
  const failures = []
  page.on('pageerror', error => failures.push(error.message))
  page.on('console', msg => {
    if (['error','warning'].includes(msg.type()) && !msg.text().includes('Failed to load resource')) failures.push(msg.text())
  })
  const button = (name, scope = page) => scope.getByRole('button', { name, exact: true })
  const link = name => page.getByRole('link', { name, exact: true }).click()
  const field = (name, value) => page.getByLabel(name, { exact: true }).fill(value)
  const see = name => page.getByText(name, { exact: true }).first().waitFor()
  const row = name => page.getByRole('article').filter({ hasText: name })
  const closed = () => page.getByRole('dialog').waitFor({ state: 'hidden' })
  async function shot(name) {
    await page.evaluate(() => document.fonts.ready)
    assert.equal(await page.locator('vite-error-overlay').count(), 0)
    assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'Overflow on ' + name)
    await page.screenshot({ path: output + '/' + name + '.png', animations: 'disabled' })
    const issues = await page.evaluate(async () => (await window.axe.run(document, {
      runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'] },
    })).violations.map(v => v.id + ' ' + v.nodes.slice(0, 2).map(n => n.target.join(' ')).join(',')))
    console.log(name, issues.length ? issues : 'axe passed')
    failures.push(...issues)
  }
  async function signIn(email, password) {
    await field('Email', email)
    await field('Password', password)
    await button('Sign in').click()
    await see('Upcoming events')
  }
  await page.goto(origin)
  await button('Sign in').waitFor()
  assert.match(await page.title(), /entry/)
  assert.equal(new URL(page.url()).pathname, '/login')
  await page.addScriptTag({ path: 'node_modules/axe-core/axe.min.js' })
  await see('Service available')
  await shot('sign-in')
  await signIn(seed.ADMIN_EMAIL, seed.ADMIN_PASSWORD)
  await link('Manage events')
  await see('No upcoming events. Create the first one.')
  const year = new Date().getFullYear() + 1
  const series = [
    ['Blue Hour', 'JAZZ', 'The Piano Man, Delhi', 'Music', '02-06T19:00', 1200, 36],
    ['Clay & Co.', 'CLAY', 'Studio Kora, Bengaluru', 'Workshop', '02-07T11:00', 850, 4],
    ['The Long Run', 'RUN', 'Cubbon Park, Bengaluru', 'Run', '02-14T06:00', 500, 0],
    ['Raga Reimagined', 'RAGA', 'The Opera House, Mumbai', 'Festival', '02-20T20:00', 1000, 56],
  ]
  for (const [name, code, venue, category, time, price, seats] of series) {
    await button('Create event').click()
    for (const [key, value] of Object.entries({ 'Event name': name, 'Event code': code, Venue: venue,
      Category: category, 'Starts at (IST)': year + '-' + time, 'Ticket price (₹)': price, 'Available seats': seats })) {
      await field(key, String(value))
    }
    await button('Save event').click()
    await closed()
    await see(name)
  }
  const jazz = 'Blue Hour Jazz'
  await button('Edit', row('Blue Hour')).click()
  await field('Event name', jazz)
  await button('Save changes').click()
  await see(jazz)
  await button('Add seats', row(jazz)).click()
  await field('Seats to add', '2')
  await button('Confirm addition').click()
  await see('38 of 38 available')
  await shot('admin')
  await page.setViewportSize({ width: 390, height: 844 })
  await button('Edit', row(jazz)).click()
  await shot('edit-mobile')
  await page.keyboard.press('Escape')
  await closed()
  await page.setViewportSize({ width: 1487, height: 1058 })
  await button('Sign out').click()
  await link('Create account')
  const password = secret()
  await field('Name', 'Anita')
  await field('Email', 'anita@example.test')
  await field('Password', password)
  await button('Create account').click()
  await see(jazz)
  assert.equal(await page.getByText('Manage events').count(), 0)
  assert.ok(await button('Sold out').isDisabled())
  await shot('events')
  await field('Search events', 'Blue')
  await button('Filters').click()
  await field('Venue', 'Delhi')
  await button('Apply filters').click()
  await see(jazz)
  assert.equal(await page.getByRole('article').count(), 1)
  await page.goto(origin)
  await page.addScriptTag({ path: 'node_modules/axe-core/axe.min.js' })
  await see('Clay & Co.')
  await page.setViewportSize({ width: 390, height: 844 })
  await shot('mobile')
  await button('Book', row(jazz)).click()
  await button('Add ticket').click()
  await see('₹2,400')
  await shot('booking')
  await button('Confirm booking').click()
  await link('View my bookings')
  await see('Confirmed')
  await page.setViewportSize({ width: 1487, height: 1058 })
  await shot('my-bookings')
  await button('Cancel booking').click()
  await button('Confirm cancellation').click()
  await see('Cancelled')
  await link('Events')
  await see('38 seats left')
  await button('Sign out').click()
  await signIn(seed.ADMIN_EMAIL, seed.ADMIN_PASSWORD)
  await link('My bookings')
  await see('No bookings yet')
  await link('Manage events')
  await button('Delete', row(jazz)).click()
  await button('Confirm deletion').click()
  await see('Event deleted')
  await row(jazz).waitFor({ state: 'detached' })
  await button('Sign out').click()
  await signIn('anita@example.test', password)
  await link('My bookings')
  await see('Cancelled')
  await see(jazz)
  assert.deepEqual(failures, [])
  console.log('PASS: live admin, user, inventory, filters, private history and mobile flows')
} finally {
  await browser?.close()
  await vite?.close()
  if (api && api.exitCode === null) {
    api.kill()
    await once(api, 'exit')
  }
  docker('stop', '--timeout', '5', db)
}
