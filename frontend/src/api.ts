import { createContext, useContext } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'

export type Session = { token: string; role: 'USER' | 'ADMIN'; expiresAt: string; email: string }
export type Summary = { name: string; venue: string; category: string; eventCode: string; startsAt: string }
export type Listing = Summary & {
  id: string; ticketPrice: number; seatsAvailable: number; totalSeats: number; bookable: boolean
}
export type Booking = {
  id: string; event: Summary; totalPrice: number; tickets: number; status: 'CONFIRMED' | 'CANCELLED'
  bookedAt: string; cancellable: boolean
}

export class ApiError extends Error {
  constructor(message: string, readonly status: number) { super(message) }
}

export async function request<T>(path: string, method = 'GET', body?: unknown, token?: string, signal?: AbortSignal): Promise<T> {
  const headers: Record<string, string> = {}
  if (token) headers.Authorization = 'Bearer ' + token
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  const response = await fetch('/api' + path, { method, body: JSON.stringify(body), headers, signal })
  if (!response.ok) {
    const problem = await response.json().catch(() => ({}))
    const fields = Object.entries(problem.errors ?? {}).map(([key, value]) => key + ' ' + value).join('. ')
    throw new ApiError(fields || problem.detail || 'Could not complete this request.', response.status)
  }
  return response.status === 204 ? undefined as T : response.json()
}

export const Account = createContext<Session | null>(null)
export function useAccount() {
  const account = useContext(Account)
  if (!account) throw new Error('Sign in required')
  return account
}

export function useWrite(onSuccess: () => void) {
  const cache = useQueryClient()
  const { token } = useAccount()
  return useMutation({
    mutationFn: ({ path, method, body }: { path: string; method?: string; body?: unknown }) =>
      request(path, method ?? 'POST', body, token),
    retry: false,
    onSuccess,
    onSettled: () => cache.invalidateQueries(),
  })
}
