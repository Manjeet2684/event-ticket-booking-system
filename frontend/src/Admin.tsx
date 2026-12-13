import { useState, type FormEvent } from 'react'
import { Plus } from 'lucide-react'
import { useWrite, type Listing } from './api'
import { date, Heading, Modal, money, Results } from './common'
import { useEvents } from './Events'

type Action = { kind: 'create'; event?: undefined } | { kind: 'edit' | 'add' | 'delete'; event: Listing }
const labels = {
  create: ['Create event', 'Save event'], edit: ['Edit event', 'Save changes'],
  add: ['Add seats', 'Confirm addition'], delete: ['Delete event?', 'Confirm deletion'],
}

function indiaTime(value: string) {
  const local = new Date(Date.parse(value) + 330 * 60_000).toISOString()
  return local.slice(0, 19).replace(/:00$/, '')
}

function Editor({ action, close, saved }: { action: Action; close: () => void; saved: () => void }) {
  const { event, kind } = action
  const write = useWrite(saved)
  const start = event ? indiaTime(event.startsAt) : ''
  const [title, button] = labels[kind]

  function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    if (write.isPending) return
    const fields = Object.fromEntries(new FormData(e.currentTarget))
    const path = event ? '/events/' + event.id : '/events'
    if (kind === 'delete') {
      write.mutate({ method: 'DELETE', path })
    } else if (kind === 'add') {
      write.mutate({ path: path + '/add-seats', body: { seats: Number(fields.seats) } })
    } else {
      const startsAt = event && fields.startsAt === start ? event.startsAt : fields.startsAt + '+05:30'
      const body = {
        ...fields, startsAt, ticketPrice: Number(fields.ticketPrice),
        ...(kind === 'create' ? { seatsAvailable: Number(fields.seatsAvailable) } : {}),
      }
      write.mutate({ method: event ? 'PUT' : 'POST', path, body })
    }
  }

  return <Modal title={title} close={close} busy={write.isPending}>
    <form onSubmit={submit}>
      {kind === 'delete' ? <p className="mb-6">Remove <b>{event.name}</b> from listings? Events with confirmed bookings cannot be deleted.</p>
        : kind === 'add' ? <div className="grid gap-4 mb-6">
          <h3>{event.name}</h3>
          <p>{event.seatsAvailable} available of {event.totalSeats} seats</p>
          <label>Seats to add<input required name="seats" type="number" min="1" max={100000 - event.totalSeats} /></label>
        </div> : <div className="fields">
          <label className="col-span-full">Event name<input name="name" required maxLength={150} defaultValue={event?.name} /></label>
          <label>Event code<input name="eventCode" required pattern="[a-zA-Z0-9\-]{3,30}" title="3–30 letters, digits or hyphens" defaultValue={event?.eventCode} /></label>
          <label>Category<input name="category" required maxLength={50} defaultValue={event?.category} /></label>
          <label className="col-span-full">Venue<input name="venue" required maxLength={150} defaultValue={event?.venue} /></label>
          <label className="col-span-full">Starts at (IST)<input name="startsAt" type="datetime-local" required step="1" defaultValue={start} /></label>
          <label>Ticket price (₹)<input name="ticketPrice" type="number" required min="0" max="1000000" step="0.01" defaultValue={event?.ticketPrice} /></label>
          {!event && <label>Available seats<input name="seatsAvailable" type="number" required min="0" max="100000" /></label>}
        </div>}
      {write.error && <p role="alert">{write.error.message}</p>}
      <button disabled={write.isPending} className={kind === 'delete' ? 'danger w-full' : 'w-full'}>{button}</button>
    </form>
  </Modal>
}

export function Admin() {
  const events = useEvents()
  const [action, setAction] = useState<Action>()
  const [notice, setNotice] = useState('')
  function open(next: Action) {
    setAction(next)
    setNotice('')
  }
  return <>
    <Heading>Manage events</Heading>
    <div className="admin-bar">
      <p role="status">{notice}</p>
      <button onClick={() => open({ kind: 'create' })}><Plus size={19} />Create event</button>
    </div>
    <Results pending={events.isPending} error={events.error} retry={events.refetch}>
      {events.data?.length ? events.data.map(event => <article className="management" key={event.id}>
        <div className="info">
          <time dateTime={event.startsAt}>{date(event.startsAt)}</time>
          <h2>{event.name}</h2>
          <p>{event.venue}</p>
          <small>{event.eventCode} · {event.category}</small>
        </div>
        <div><strong>{money(event.ticketPrice)}</strong><p>{event.seatsAvailable} of {event.totalSeats} available</p></div>
        <div className="tools" role="group" aria-label={'Manage ' + event.name}>
          <button className="outline" onClick={() => open({ kind: 'edit', event })}>Edit</button>
          <button className="outline" disabled={event.totalSeats >= 100000}
            onClick={() => open({ kind: 'add', event })}>Add seats</button>
          <button className="plain" onClick={() => open({ kind: 'delete', event })}>Delete</button>
        </div>
      </article>) : <p className="empty">No upcoming events. Create the first one.</p>}
    </Results>
    {action && <Editor action={action} close={() => setAction(undefined)} saved={() => {
      setNotice({ create: 'Event created', edit: 'Changes saved', add: 'Seats added', delete: 'Event deleted' }[action.kind])
      setAction(undefined)
    }} />}
  </>
}
