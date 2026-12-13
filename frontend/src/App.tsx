import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { BrowserRouter, Link, Navigate, NavLink, Route, Routes } from 'react-router-dom'
import { MutationCache, QueryCache, QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { LogOut } from 'lucide-react'
import { Account, ApiError, request, type Session } from './api'
import { ServiceStatus } from './ServiceStatus'
import { Events, Bookings } from './Events'
import { Admin } from './Admin'

const storageKey = 'entry.session'

function readSession(): Session | null {
  try {
    const saved = JSON.parse(sessionStorage.getItem(storageKey) ?? 'null')
    if (saved?.token && Date.parse(saved.expiresAt) > Date.now()) return saved
  } catch { /* Discard an unreadable session when storage is restored. */ }
  sessionStorage.removeItem(storageKey)
  return null
}

function Brand() {
  return <span className="brand"><i aria-hidden="true" />entry</span>
}

function Auth({ register, signedIn }: { register: boolean; signedIn: (s: Session) => void }) {
  const [pending, setPending] = useState(false)
  const [error, setError] = useState('')
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    if (pending) return
    const data = new FormData(e.currentTarget)
    const email = String(data.get('email')).trim().toLowerCase()
    const password = String(data.get('password'))
    setError('')
    setPending(true)
    try {
      if (register) {
        const length = new TextEncoder().encode(password).length
        if (length < 8 || length > 72) throw new Error('Use 8 to 72 UTF-8 bytes for your password.')
        await request('/auth/register', 'POST', { name: data.get('name'), email, password })
      }
      const session = await request<Session>('/auth/login', 'POST', { email, password })
      signedIn({ ...session, email })
    } catch (err) {
      setError((err as Error).message)
    } finally {
      setPending(false)
    }
  }
  const action = register ? 'Create account' : 'Sign in'
  return <main className="auth">
    <div className="auth-art" aria-hidden="true"><div className="poster blue" /><div className="poster orange" /><div className="poster green" /></div>
    <section>
      <Brand />
      <h1>{action}</h1>
      <form onSubmit={submit} className="grid gap-5">
        {register && <label>Name<input name="name" autoComplete="name" required maxLength={100} /></label>}
        <label>Email<input name="email" type="email" autoComplete="email" required maxLength={254} /></label>
        <label>Password<input name="password" type="password" required
          autoComplete={register ? 'new-password' : 'current-password'} /></label>
        {register && <small>Use 8–72 UTF-8 bytes. Some characters take more than one byte.</small>}
        {error && <p role="alert">{error}</p>}
        <button disabled={pending}>{pending ? 'Please wait…' : action}</button>
      </form>
      <p className="my-6">{register ? 'Already registered? ' : 'New to entry? '}
        <Link to={register ? '/login' : '/register'}>{register ? 'Sign in' : 'Create account'}</Link>
      </p>
      <ServiceStatus />
    </section>
  </main>
}

function PrivateApp({ session, logout }: { session: Session; logout: () => void }) {
  const [client] = useState(() => {
    const onError = (error: Error) => {
      if (error instanceof ApiError && error.status === 401) logout()
    }
    return new QueryClient({
      queryCache: new QueryCache({ onError }), mutationCache: new MutationCache({ onError }),
      defaultOptions: { queries: { retry: false } },
    })
  })
  useEffect(() => {
    const timer = setTimeout(logout, Math.max(0, Date.parse(session.expiresAt) - Date.now()))
    return () => { clearTimeout(timer); client.clear() }
  }, [client, logout, session.expiresAt])
  return <Account value={session}><QueryClientProvider client={client}>
    <header><div className="wrap nav">
      <Link aria-label="entry home" to="/"><Brand /></Link>
      <nav>
        <NavLink to="/">Events</NavLink><NavLink to="/bookings">My bookings</NavLink>
        {session.role === 'ADMIN' && <NavLink to="/admin">Manage events</NavLink>}
      </nav>
      <button className="plain" onClick={logout}><LogOut size={19} />Sign out</button>
    </div></header>
    <main className="wrap">
      <Routes>
        <Route path="/" element={<Events />} />
        <Route path="/bookings" element={<Bookings />} />
        {session.role === 'ADMIN' && <Route path="/admin" element={<Admin />} />}
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </main>
  </QueryClientProvider></Account>
}

export function App() {
  const [session, setSession] = useState(readSession)
  function signedIn(next: Session) {
    sessionStorage.setItem(storageKey, JSON.stringify(next))
    setSession(next)
  }
  const logout = useCallback(() => {
    const current = readSession()
    if (current && current.token !== session?.token) return
    sessionStorage.removeItem(storageKey)
    setSession(null)
  }, [session])
  return <BrowserRouter>
    {session ? <PrivateApp session={session} logout={logout} /> : <Routes>
      <Route path="/login" element={<Auth key="login" register={false} signedIn={signedIn} />} />
      <Route path="/register" element={<Auth key="register" register signedIn={signedIn} />} />
      <Route path="*" element={<Navigate to="/login" replace />} />
    </Routes>}
  </BrowserRouter>
}
