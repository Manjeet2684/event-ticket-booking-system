import { useEffect, useState } from 'react'

export function ServiceStatus() {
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

  return <p role="status" className="text-sm text-neutral-600">{status}</p>
}
