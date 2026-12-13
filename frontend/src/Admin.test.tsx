import { cleanup, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeAll, expect, it, vi } from 'vitest'
import { event, setupDialog, start } from './testSupport'

beforeAll(setupDialog)
afterEach(() => {
  cleanup()
  sessionStorage.clear()
  vi.unstubAllGlobals()
  history.replaceState(null, '', '/')
})

it('guards the admin URL and does not expose management actions to users', async () => {
  start('/admin')
  await screen.findByText('Upcoming events')
  expect(screen.queryByText('Create event')).toBeNull()
  expect(location.pathname).toBe('/')
})

it('creates an event in India time with numeric prices and seats', async () => {
  const user = userEvent.setup()
  const fetcher = start('/admin', 'ADMIN')
  await user.click(await screen.findByRole('button', { name: 'Create event' }))
  const dialog = within(screen.getByRole('dialog'))
  for (const [label, value] of Object.entries({
    'Event name': 'Clay & Co.', 'Event code': 'CLAY', Venue: 'Goa', Category: 'Workshop',
    'Starts at (IST)': '2099-03-20T18:00', 'Ticket price (₹)': '850.50', 'Available seats': '24',
  })) await user.type(dialog.getByLabelText(label), value)
  await user.click(dialog.getByText('Save event'))
  await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
  const call = fetcher.mock.calls.find(([, init]) => init?.method === 'POST')
  expect(JSON.parse(String(call?.[1]?.body))).toMatchObject({ startsAt: '2099-03-20T18:00+05:30',
    ticketPrice: 850.5, seatsAvailable: 24, eventCode: 'CLAY' })
})

it('keeps inventory out of edits and preserves the original start instant', async () => {
  const user = userEvent.setup()
  const fetcher = start('/admin', 'ADMIN')
  await user.click(await screen.findByText('Edit'))
  expect(screen.queryByLabelText('Available seats')).toBeNull()
  const input = screen.getByLabelText('Event name')
  await user.clear(input)
  await user.type(input, 'Renamed')
  await user.click(screen.getByText('Save changes'))
  const call = fetcher.mock.calls.find(([, init]) => init?.method === 'PUT')
  const payload = JSON.parse(String(call?.[1]?.body))
  expect(payload.name).toBe('Renamed')
  expect(payload.seatsAvailable).toBeUndefined()
  expect(Date.parse(payload.startsAt)).toBe(Date.parse(event.startsAt))
})

it('bounds added seats by total capacity and uses the dedicated route', async () => {
  const user = userEvent.setup()
  const fetcher = start('/admin', 'ADMIN')
  await user.click(await screen.findByText('Add seats'))
  const input = screen.getByLabelText('Seats to add') as HTMLInputElement
  expect(input.max).toBe('99990')
  await user.type(input, '3')
  await user.click(screen.getByText('Confirm addition'))
  expect(fetcher.mock.calls.some(([path, init]) =>
    path === '/api/events/event-1/add-seats' && init?.body === '{"seats":3}')).toBe(true)
})

it('keeps the confirmation open on a deletion conflict and supports closing it', async () => {
  const user = userEvent.setup()
  start('/admin', 'ADMIN', (_, init) => init.method === 'DELETE'
    ? Response.json({ detail: 'Bookings still exist' }, { status: 409 }) : undefined)
  await user.click(await screen.findByText('Delete'))
  await user.click(screen.getByText('Confirm deletion'))
  await screen.findByText('Bookings still exist')
  await user.click(screen.getByRole('button', { name: 'Close' }))
  expect(screen.queryByRole('dialog')).toBeNull()
})
