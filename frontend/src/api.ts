export type Mode = 'LIVE' | 'PAPER'
export type Me = { clientCode: string; name: string; mode: Mode; liveOrdersEnabled: boolean }
export type Instrument = { exchange: string; symbol: string; token: string }
export type Quote = Instrument & { ltp: number; open: number; high: number; low: number; close: number; change: number; changePct: number }
export type Candle = { time: number; open: number; high: number; low: number; close: number; volume: number }
export type Order = {
  orderId: string; symbol: string; exchange: string; token: string; side: string; orderType: string; product: string
  variety: string; quantity: number; filledQty: number; price: number; triggerPrice: number; avgPrice: number
  status: string; message: string; time: string
}
export type Trade = { orderId: string; tradeId: string; symbol: string; exchange: string; side: string; product: string; quantity: number; price: number; time: string }
export type Holding = { symbol: string; exchange: string; token: string; isin: string; quantity: number; avgPrice: number; ltp: number; close: number; pnl: number; pnlPct: number }
export type Position = {
  symbol: string; exchange: string; token: string; product: string; netQty: number; buyQty: number; sellQty: number
  buyAvg: number; sellAvg: number; ltp: number; realised: number; unrealised: number; pnl: number
}
export type Funds = { availableCash: number; net: number; utilised: number; collateral: number; m2mRealised: number; m2mUnrealised: number }
export type Profile = { clientCode: string; name: string; email: string; mobile: string; broker: string; exchanges: string[]; products: string[]; lastLogin: string }
export type Audit = { id: number; action: string; orderId: string | null; symbol: string | null; side: string | null; orderType: string | null; quantity: number | null; price: number | null; success: boolean; message: string; createdAt: string }
export type OrderType = 'MARKET' | 'LIMIT' | 'STOPLOSS_LIMIT' | 'STOPLOSS_MARKET'
export type OrderRequest = {
  exchange: string; symbol: string; token: string; side: 'BUY' | 'SELL'; orderType: OrderType
  product: 'DELIVERY' | 'INTRADAY'; quantity: number; price?: number; triggerPrice?: number
}
export type Interval = 'ONE_MINUTE' | 'FIVE_MINUTE' | 'FIFTEEN_MINUTE' | 'ONE_HOUR' | 'ONE_DAY'

export class ApiError extends Error {
  status: number
  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

/** Fired on any 401 so the app can drop back to the login screen. */
export const onUnauthorized = new EventTarget()

async function call<T>(method: string, path: string, body?: unknown): Promise<T> {
  const res = await fetch('/api' + path, {
    method,
    credentials: 'same-origin',
    headers: body === undefined ? undefined : { 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  if (res.status === 401 && path !== '/auth/me') onUnauthorized.dispatchEvent(new Event('401'))
  const text = await res.text()
  const data = text ? JSON.parse(text) : undefined
  if (!res.ok) throw new ApiError(res.status, data?.error ?? res.statusText)
  return data as T
}

export const api = {
  me: () => call<Me>('GET', '/auth/me'),
  login: (mode: Mode, clientCode: string, pin: string, totp: string) => call<Me>('POST', '/auth/login', { mode, clientCode, pin, totp }),
  logout: () => call<void>('POST', '/auth/logout'),
  profile: () => call<Profile>('GET', '/profile'),
  funds: () => call<Funds>('GET', '/funds'),
  holdings: () => call<Holding[]>('GET', '/holdings'),
  positions: () => call<Position[]>('GET', '/positions'),
  orders: () => call<Order[]>('GET', '/orders'),
  trades: () => call<Trade[]>('GET', '/trades'),
  audit: () => call<Audit[]>('GET', '/audit'),
  place: (r: OrderRequest) => call<{ orderId: string }>('POST', '/orders', r),
  modify: (id: string, r: { orderType: OrderType; quantity: number; price?: number; triggerPrice?: number }) =>
    call<void>('PUT', '/orders/' + encodeURIComponent(id), r),
  cancel: (id: string) => call<void>('DELETE', '/orders/' + encodeURIComponent(id)),
  quotes: (list: Instrument[]) => call<Quote[]>('POST', '/quotes', list),
  candles: (i: Instrument, interval: Interval) =>
    call<Candle[]>('GET', `/candles?exchange=${i.exchange}&token=${i.token}&interval=${interval}`),
  search: (q: string) => call<Instrument[]>('GET', '/instruments/search?q=' + encodeURIComponent(q)),
}

const inr = new Intl.NumberFormat('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
/** NSE and BSE can reuse a token number, so prices are keyed by both. */
export const keyOf = (i: { exchange: string; token: string }) => i.exchange + ':' + i.token

export const money = (n: number | null | undefined) => (n == null ? '—' : inr.format(n))
export const pnlClass = (n: number) => (n > 0 ? 'up' : n < 0 ? 'down' : '')
