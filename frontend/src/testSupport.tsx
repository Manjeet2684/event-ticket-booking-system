import { render } from '@testing-library/react'
import { vi } from 'vitest'
import { App } from './App'

export const event = {
  id: 'event-1', eventCode: 'JAZZ', name: 'Blue Hour Jazz', category: 'MUSIC',
  venue: 'Delhi', startsAt: '2099-02-06T13:30:00Z', ticketPrice: 1200,
  seatsAvailable: 2, totalSeats: 10, bookable: true,
}

export const booking = {
  id: 'booking-1', eventId: event.id, event, totalPrice: 2400, unitPrice: 1200, tickets: 2,
  bookedAt: '2026-01-02T13:30:00Z', status: 'CONFIRMED', cancellable: true,
}

export function session(role = 'USER') {
  return { token: 'test-token', email: 'sam@example.org', role, expiresAt: new Date(Date.now() + 60000).toISOString() }
}

export function start(path = '/', role = 'USER', handle = (_url: string, _init: RequestInit): Response | undefined => undefined) {
  history.replaceState(null, '', path)
  if (role) sessionStorage.setItem('entry.session', JSON.stringify(session(role)))
  const fetcher = vi.fn(async (url: string, init: RequestInit = {}) =>
    handle(url, init) ?? Response.json(url === '/api/health' ? { status: 'UP' } : [event]))
  vi.stubGlobal('fetch', fetcher)
  render(<App />)
  return fetcher
}

export function setupDialog() {
  HTMLDialogElement.prototype.showModal = function () { this.setAttribute('open', '') }
  HTMLDialogElement.prototype.close = function () { this.removeAttribute('open') }
}
