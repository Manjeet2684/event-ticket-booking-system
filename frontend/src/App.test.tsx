import { cleanup, render, screen, waitFor } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import { App } from './App'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

it('announces availability only after a successful health response', async () => {
  const request = vi.fn().mockResolvedValue(Response.json({ status: 'UP' }))
  vi.stubGlobal('fetch', request)
  render(<App />)

  const status = screen.getByRole('status')
  expect(status.textContent).toBe('Checking service…')
  await waitFor(() => expect(status.textContent).toBe('Service available'))
  expect(request.mock.calls[0][0]).toBe('/api/health')
})

it.each([
  ['unhealthy', () => Response.json({ status: 'DOWN' })],
  ['HTTP error', () => new Response(null, { status: 503 })],
  ['unreachable', () => Promise.reject(new TypeError('Offline'))],
])('announces an unavailable service when the API is %s', async (_, response) => {
  vi.stubGlobal('fetch', vi.fn(response))
  render(<App />)

  await waitFor(() => expect(screen.getByRole('status').textContent).toBe('Service unavailable'))
})
