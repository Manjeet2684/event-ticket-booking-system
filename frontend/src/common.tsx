import { useEffect, useRef, useState, type ReactNode } from 'react'
import { Clock3, MapPin, X } from 'lucide-react'
import type { Summary } from './api'

export const money = (n: number) => new Intl.NumberFormat('en-IN', {
  style: 'currency', currency: 'INR', minimumFractionDigits: 0, maximumFractionDigits: 2,
}).format(n)

export function date(value: string) {
  const when = new Date(value)
  const timeZone = 'Asia/Kolkata'
  const day = when.toLocaleDateString('en-GB', { weekday: 'short', day: '2-digit', month: 'short', year: 'numeric', timeZone })
  return day + '  •  ' + when.toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit', timeZone })
}

export function useStarted(value: string) {
  const [now, setNow] = useState(Date.now)
  useEffect(() => {
    const remaining = Date.parse(value) - now
    if (remaining <= 0) return
    const timer = setTimeout(() => setNow(Date.now()), Math.min(remaining, 86400000))
    return () => clearTimeout(timer)
  }, [value, now])
  return Date.parse(value) <= now
}

export function Heading({ children }: { children: ReactNode }) {
  return <div className="heading"><h1>{children}</h1><span><Clock3 size={18} />India time (IST)</span></div>
}

function palette(category: string) {
  if (/music|jazz|concert/i.test(category)) return 'blue'
  if (/workshop|clay|art/i.test(category)) return 'orange'
  if (/run|sports|outdoor/i.test(category)) return 'green'
  return ['yellow', 'pink', 'blue', 'green', 'orange'][category.charCodeAt(0) % 5]
}

export function Details({ event }: { event: Summary }) {
  return <>
    <div aria-hidden="true" className={'poster ' + palette(event.category)} />
    <div className="info">
      <time dateTime={event.startsAt}>{date(event.startsAt)}</time>
      <h2>{event.name}</h2>
      <p><MapPin size={18} />{event.venue}</p>
      <small>{event.category}</small>
    </div>
  </>
}

export function Modal({ title, close, busy, children }: {
  title: string; close: () => void; busy: boolean; children: ReactNode
}) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const dialog = ref.current!
    dialog.showModal()
    return () => dialog.close()
  }, [])
  return <dialog ref={ref} aria-labelledby="dialog-title" onCancel={e => { e.preventDefault(); if (!busy) close() }}>
    <div className="flex items-center justify-between gap-4 mb-6">
      <h2 id="dialog-title">{title}</h2>
      <button type="button" className="plain" onClick={close} disabled={busy} aria-label="Close"><X /></button>
    </div>
    {children}
  </dialog>
}

export function Results({ pending, error, retry, children }: {
  pending: boolean; error: Error | null; retry: () => void; children: ReactNode
}) {
  if (pending) return <p className="empty" role="status">Loading…</p>
  if (error) return <div className="empty"><p role="alert">{error.message}</p><button onClick={retry}>Try again</button></div>
  return children
}
