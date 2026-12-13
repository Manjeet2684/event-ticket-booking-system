import { afterEach, beforeAll, expect, it, vi } from 'vitest'
import { cleanup, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { booking, event, session, setupDialog, start } from './testSupport'

beforeAll(setupDialog)
afterEach(() => {
  cleanup()
  sessionStorage.clear()
  vi.unstubAllGlobals()
  history.replaceState(null, '', '/')
})

it('protects bookings, registers and signs in without retaining the password', async () => {
  const user = userEvent.setup()
  const fetcher = start('/bookings', '', url => {
    if (url.endsWith('/register')) return Response.json({}, { status: 201 })
    if (url.endsWith('/login')) return Response.json(session())
  })
  await user.click(await screen.findByRole('link', { name: 'Create account' }))
  await user.type(screen.getByLabelText('Name'), 'Sam')
  await user.type(screen.getByLabelText('Email'), 'sam@example.org')
  await user.type(screen.getByLabelText('Password'), 'example123')
  await user.click(screen.getByRole('button', { name: 'Create account' }))
  await screen.findByText(event.name)
  expect(JSON.stringify(sessionStorage)).not.toContain('example123')
  expect(fetcher.mock.calls.some(([path]) => path.endsWith('/register'))).toBe(true)
  expect(screen.queryByText('Manage events')).toBeNull()
  await user.click(screen.getByRole('button', { name: 'Sign out' }))
  expect(sessionStorage.getItem('entry.session')).toBeNull()
  expect(screen.queryByText(event.name)).toBeNull()
})

it('retains search and applied filters in the URL, including literal wildcard characters', async () => {
  const user = userEvent.setup()
  const fetcher = start()
  await user.type(await screen.findByLabelText('Search events'), '100%')
  await user.click(screen.getByRole('button', { name: /Filters/ }))
  await user.type(screen.getByLabelText('Venue'), 'Delhi')
  await user.click(screen.getByRole('button', { name: 'Apply filters' }))
  await waitFor(() => expect(location.search).toContain('venue=Delhi'))
  expect(new URLSearchParams(location.search).get('name')).toBe('100%')
  expect(fetcher.mock.calls.at(-1)?.[0]).toContain('/api/events/search?')
})

it('disables sold out and started events and rejects a stale inventory response without retrying', async () => {
  const user = userEvent.setup()
  const fetcher = start('/', 'USER', url => url.endsWith('/book')
    ? Response.json({ detail: 'Not enough seats remain.' }, { status: 409 })
    : Response.json([event, { ...event, id: '2', seatsAvailable: 0 }, { ...event, id: '3', startsAt: '2000-01-01T00:00:00Z' }]))
  expect((await screen.findByRole('button', { name: 'Sold out' }) as HTMLButtonElement).disabled).toBe(true)
  expect((screen.getByRole('button', { name: 'Started' }) as HTMLButtonElement).disabled).toBe(true)
  await user.click(screen.getByRole('button', { name: 'Book' }))
  const dialog = within(screen.getByRole('dialog'))
  const plus = dialog.getByRole('button', { name: 'Add ticket' })
  await user.click(plus)
  expect((plus as HTMLButtonElement).disabled).toBe(true)
  expect(dialog.getByText('₹2,400')).toBeTruthy()
  await user.click(dialog.getByText('Confirm booking'))
  await screen.findByText('Not enough seats remain.')
  expect(fetcher.mock.calls.filter(([url]) => url.endsWith('/book'))).toHaveLength(1)
})

it('refreshes private history after cancellation and removes the action', async () => {
  const user = userEvent.setup()
  let cancelled = false
  start('/bookings', 'USER', url => {
    if (url.endsWith('/cancel')) cancelled = true
    return Response.json([{ ...booking, cancellable: !cancelled, status: cancelled ? 'CANCELLED' : 'CONFIRMED' }])
  })
  await user.click(await screen.findByRole('button', { name: 'Cancel booking' }))
  await user.click(screen.getByRole('button', { name: 'Confirm cancellation' }))
  await screen.findByText('Cancelled')
  expect(screen.queryByRole('button', { name: 'Cancel booking' })).toBeNull()
})

it('renders a recoverable error and an empty result', async () => {
  let failed = true
  start('/', 'USER', () => failed ? Response.json({ detail: 'Temporarily unavailable' }, { status: 500 }) : Response.json([]))
  await screen.findByText('Temporarily unavailable')
  failed = false
  await userEvent.click(screen.getByText('Try again'))
  await screen.findByText('No events found')
})

it('clears the session when the server rejects a token', async () => {
  start('/bookings', 'USER', url => url === '/api/health' ? undefined : new Response(null, { status: 401 }))
  await waitFor(() => expect(sessionStorage.getItem('entry.session')).toBeNull())
  expect(await screen.findByRole('button', { name: 'Sign in' })).toBeTruthy()
})
