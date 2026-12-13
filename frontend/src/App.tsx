import { useEffect, useState } from 'react'

export function App() {
  const [status, setStatus] = useState('Checking service…')

  useEffect(() => {
    const controller = new AbortController()
    const { signal } = controller
    async function checkHealth() {
      try {
        const response = await fetch('/api/health', { signal })
        const available = response.ok && (await response.json()).status === 'UP'
        if (!signal.aborted) setStatus(available ? 'Service available' : 'Service unavailable')
      } catch {
        if (!signal.aborted) setStatus('Service unavailable')
      }
    }
    void checkHealth()
    return () => controller.abort()
  }, [])

  return (
    <main className="mx-auto max-w-3xl px-6 py-16 text-slate-950">
      <h1 className="text-3xl font-semibold tracking-tight">Event Ticket Booking System</h1>
      <p role="status" className="mt-3 text-slate-600">{status}</p>
    </main>
  )
}
