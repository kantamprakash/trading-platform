export type Status = {
  mode: 'PAPER' | 'LIVE'
  paperTradingDays: number
  database: boolean
  analytics: boolean
}

export type RiskSettings = {
  capital: number
  maxRiskPerTradePct: number
  maxPositionPct: number
  maxOpenPositions: number
  maxTotalOpenRiskPct: number
}

export type SizingResult = {
  accepted: boolean
  quantity: number
  positionValue: number
  riskAmount: number
  reason: string | null
}

export type KiteSession = {
  configured: boolean
  connected: boolean
  userId: string | null
  expiresAt: string | null
}

export type Holding = {
  tradingsymbol: string
  exchange: string
  quantity: number
  t1Quantity: number
  averagePrice: number
  lastPrice: number
  pnl: number
  dayChangePercentage: number
}

export type Position = {
  tradingsymbol: string
  product: string
  quantity: number
  averagePrice: number
  lastPrice: number
  pnl: number
}

export type Funds = {
  net: number
  available: { cash: number; liveBalance: number; openingBalance: number; collateral: number }
  utilised: { debits: number }
}

export type Me = { authenticated: boolean; username: string | null }

/** Thrown when Zerodha is not connected or the daily Kite token has expired (HTTP 409). */
export class NotConnectedError extends Error {}

/** Thrown when the app session is missing or expired (HTTP 401). */
export class UnauthenticatedError extends Error {}

/** Error from the auth endpoints, carrying the server's error code. */
export class ApiError extends Error {
  readonly status: number
  readonly code: string

  constructor(status: number, code: string, message: string) {
    super(message)
    this.status = status
    this.code = code
  }
}

export const AUTH_REQUIRED_EVENT = 'auth:required'

function csrfHeader(): Record<string, string> {
  const match = document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]+)/)
  return match ? { 'X-XSRF-TOKEN': decodeURIComponent(match[1]) } : {}
}

async function request<T>(method: 'GET' | 'POST', path: string, body?: unknown): Promise<T> {
  const res = await fetch(path, {
    method,
    headers: {
      ...(method === 'POST' ? csrfHeader() : {}),
      ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}),
    },
    body: body !== undefined ? JSON.stringify(body) : undefined,
  })
  const data = res.status === 204 ? null : await res.json().catch(() => null)
  if (res.ok) return data as T
  if (path.startsWith('/api/auth/')) {
    throw new ApiError(res.status, data?.error ?? 'ERROR', data?.message ?? `Request failed (${res.status})`)
  }
  if (res.status === 401) {
    window.dispatchEvent(new Event(AUTH_REQUIRED_EVENT))
    throw new UnauthenticatedError('Signed out')
  }
  if (res.status === 409) throw new NotConnectedError('Zerodha not connected')
  throw new Error(data?.message ?? `${path} → ${res.status}`)
}

const get = <T>(path: string) => request<T>('GET', path)
const post = <T>(path: string, body?: unknown) => request<T>('POST', path, body)

export const api = {
  me: () => get<Me>('/api/auth/me'),
  login: (username: string, password: string) =>
    post<{ next: 'TOTP' | 'ENROLL' }>('/api/auth/login', { username, password }),
  totpSetup: () => post<{ secret: string; otpauthUri: string }>('/api/auth/totp/setup'),
  totpVerify: (code: string) => post<Me>('/api/auth/totp/verify', { code }),
  logout: () => post<void>('/api/auth/logout'),

  status: () => get<Status>('/api/status'),
  risk: () => get<RiskSettings>('/api/settings/risk'),
  size: (entry: number, stop: number) =>
    get<SizingResult>(`/api/risk/size?entry=${entry}&stop=${stop}`),
  kiteSession: () => get<KiteSession>('/api/kite/session'),
  kiteLogout: () => post<void>('/api/kite/logout'),
  holdings: () => get<Holding[]>('/api/portfolio/holdings'),
  positions: () => get<{ net: Position[]; day: Position[] }>('/api/portfolio/positions'),
  funds: () => get<Funds>('/api/portfolio/funds'),
}
