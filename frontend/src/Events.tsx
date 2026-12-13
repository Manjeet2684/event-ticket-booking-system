import { useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { Minus, Plus, Search, SlidersHorizontal } from 'lucide-react'
import { request, useAccount, useWrite, type Listing, type Booking } from './api'
import { date, Details, Heading, Modal, money, Results, useStarted } from './common'

function Filters() {
  const [params, update] = useSearchParams()
  const [open, setOpen] = useState(false)
  const count = [...params.keys()].filter(key => key !== 'name').length
  return <>
    <div className="search">
      <label><Search aria-hidden="true" />
        <input aria-label="Search events" type="search" placeholder="Search events" value={params.get('name') ?? ''}
          onChange={e => {
            const next = new URLSearchParams(params)
            if (e.target.value) next.set('name', e.target.value)
            else next.delete('name')
            update(next, { replace: true })
          }} />
      </label>
      <button className="outline" aria-expanded={open} onClick={() => setOpen(!open)}>
        <SlidersHorizontal size={21} />Filters{count ? ' (' + count + ')' : ''}
      </button>
    </div>
    {open && <form className="filters" onSubmit={e => {
      e.preventDefault()
      const next = new URLSearchParams()
      if (params.get('name')) next.set('name', params.get('name')!)
      new FormData(e.currentTarget).forEach((value, key) => {
        if (String(value).trim()) next.set(key, String(value).trim())
      })
      update(next)
      setOpen(false)
    }}>
      {[['venue', 'Venue', 'text'], ['category', 'Category', 'text'], ['dateFrom', 'From', 'date'],
        ['dateTo', 'Through', 'date'], ['minPrice', 'Min price (₹)', 'number'], ['maxPrice', 'Max price (₹)', 'number']]
        .map(([key, label, type]) => <label key={key}>{label}<input type={type} name={key}
          defaultValue={params.get(key) ?? ''} {...(type === 'number' ? { min: 0, step: '0.01' } : {})} /></label>)}
      <div className="col-span-full flex gap-3 justify-end">
        <button type="button" className="plain" onClick={() => { update({}); setOpen(false) }}>Reset</button>
        <button>Apply filters</button>
      </div>
    </form>}
  </>
}

function EventRow({ event, booked }: { event: Listing; booked: () => void }) {
  const started = useStarted(event.startsAt)
  const [open, setOpen] = useState(false)
  const [count, setCount] = useState(1)
  const purchase = useWrite(() => { setOpen(false); booked() })
  const seats = event.seatsAvailable
  const quantity = Math.min(seats, count)
  const disabled = started || seats === 0 || !event.bookable
  return <article className="row">
    <Details event={event} />
    <div className="actions">
      <div><strong>{money(event.ticketPrice)}</strong>
        <p className={seats && seats <= 5 ? 'low' : ''}>{seats === 0 ? 'Sold out' :
          (seats <= 5 ? 'Only ' : '') + seats + (seats === 1 ? ' seat left' : ' seats left')}</p>
      </div>
      <button disabled={disabled} onClick={() => { purchase.reset(); setCount(1); setOpen(true) }}>
        {started ? 'Started' : disabled ? 'Sold out' : 'Book'}
      </button>
    </div>
    {open && <Modal title="Book tickets" close={() => setOpen(false)} busy={purchase.isPending}>
      <h3>{event.name}</h3>
      <p>{date(event.startsAt)} IST</p><p>{event.venue}</p>
      <div className="summary">
        <span>Tickets</span>
        <div className="flex items-center gap-4">
          <button className="outline step" aria-label="Remove ticket" disabled={quantity <= 1 || purchase.isPending}
            onClick={() => setCount(quantity - 1)}><Minus size={16} /></button>
          <output>{quantity}</output>
          <button className="outline step" aria-label="Add ticket" disabled={quantity >= seats || purchase.isPending}
            onClick={() => setCount(quantity + 1)}><Plus size={16} /></button>
        </div>
      </div>
      <div className="flex justify-between mb-6"><b>Total</b>
        <strong>{money(Math.round(event.ticketPrice * 100) * quantity / 100)}</strong></div>
      {purchase.error && <p role="alert">{purchase.error.message}</p>}
      {disabled && <p role="alert">Booking is closed.</p>}
      <button className="w-full" disabled={disabled || purchase.isPending}
        onClick={() => purchase.mutate({ path: '/events/' + event.id + '/book', body: { tickets: quantity } })}>
        {purchase.isPending ? 'Booking…' : 'Confirm booking'}
      </button>
    </Modal>}
  </article>
}

export function useEvents(query = '') {
  const { email, token } = useAccount()
  return useQuery({
    queryKey: [email, 'events', query],
    queryFn: ({ signal }) => request<Listing[]>('/events' + (query ? '/search?' + query : ''), 'GET', undefined, token, signal),
  })
}

export function Events() {
  const [params, update] = useSearchParams()
  const [booked, setBooked] = useState(false)
  const events = useEvents(params.toString())
  return <>
    <Heading>Upcoming events</Heading>
    <Filters />
    {booked && <p role="status" className="notice">Booking confirmed. <Link to="/bookings">View my bookings</Link></p>}
    <Results pending={events.isPending} error={events.error} retry={events.refetch}>
      {events.data?.length ? events.data.map(event =>
        <EventRow key={event.id} event={event} booked={() => setBooked(true)} />) :
        <div className="empty"><h2>No events found</h2>
          {params.size > 0 ? <button onClick={() => update({})}>Clear search</button> : <p>Check back for upcoming dates.</p>}
        </div>}
    </Results>
  </>
}

function BookingRow({ booking }: { booking: Booking }) {
  const [open, setOpen] = useState(false)
  const cancel = useWrite(() => setOpen(false))
  const started = useStarted(booking.event.startsAt)
  const active = booking.status === 'CONFIRMED'
  return <article className="row">
    <Details event={booking.event} />
    <div className="actions">
      <div><strong>{money(booking.totalPrice)}</strong>
        <p>{booking.tickets} {booking.tickets === 1 ? 'ticket' : 'tickets'}</p>
        <b className={active ? 'confirmed' : ''}>{active ? 'Confirmed' : 'Cancelled'}</b>
      </div>
      {active && booking.cancellable && !started &&
        <button className="outline" onClick={() => { cancel.reset(); setOpen(true) }}>Cancel booking</button>}
    </div>
    {open && <Modal title="Cancel booking?" close={() => setOpen(false)} busy={cancel.isPending}>
      <p>All tickets for <b>{booking.event.name}</b> will be released. This cannot be undone.</p>
      {cancel.error && <p role="alert">{cancel.error.message}</p>}
      <button disabled={started || cancel.isPending} className="danger w-full mt-6"
        onClick={() => cancel.mutate({ path: '/bookings/' + booking.id + '/cancel' })}>Confirm cancellation</button>
    </Modal>}
  </article>
}

export function Bookings() {
  const { token, email } = useAccount()
  const bookings = useQuery({
    queryKey: [email, 'bookings'],
    queryFn: ({ signal }) => request<Booking[]>('/bookings/me', 'GET', undefined, token, signal),
  })
  return <>
    <Heading>My bookings</Heading>
    <Results pending={bookings.isPending} error={bookings.error} retry={bookings.refetch}>
      {bookings.data?.length ? bookings.data.map(b => <BookingRow key={b.id} booking={b} />) :
        <div className="empty"><h2>No bookings yet</h2><Link to="/">Browse events</Link></div>}
    </Results>
  </>
}
