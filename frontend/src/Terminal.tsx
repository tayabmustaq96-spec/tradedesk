import { useEffect, useMemo, useState } from 'react'
import { api, keyOf, money, type Instrument, type Me, type Quote } from './api'
import Chart from './Chart'
import OrderTicket from './OrderTicket'
import Panels from './Panels'
import Watchlist from './Watchlist'
import { usePoll } from './usePoll'

const DEFAULT_WATCHLIST: Instrument[] = [
  ['SBIN-EQ', '3045'], ['RELIANCE-EQ', '2885'], ['TCS-EQ', '11536'], ['INFY-EQ', '1594'], ['HDFCBANK-EQ', '1333'],
  ['ICICIBANK-EQ', '4963'], ['ITC-EQ', '1660'], ['LT-EQ', '11483'], ['AXISBANK-EQ', '5900'], ['BHARTIARTL-EQ', '10604'],
].map(([symbol, token]) => ({ exchange: 'NSE', symbol, token }))

const same = (a: Instrument, b: Instrument) => a.token === b.token && a.exchange === b.exchange

export default function Terminal({ me, onLogout }: { me: Me; onLogout: () => void }) {
  const storeKey = `watchlist:${me.mode}:${me.clientCode}`
  const [list, setList] = useState<Instrument[]>(() => {
    try { return JSON.parse(localStorage.getItem(storeKey) ?? '') } catch { return DEFAULT_WATCHLIST }
  })
  const [selected, setSelected] = useState<Instrument>(list[0] ?? DEFAULT_WATCHLIST[0])
  const [version, setVersion] = useState(0)

  useEffect(() => localStorage.setItem(storeKey, JSON.stringify(list)), [list, storeKey])

  const watched = useMemo(() => (list.some((i) => same(i, selected)) ? list : [...list, selected]).slice(0, 50), [list, selected])
  const { data: quoteList = [] } = usePoll(() => api.quotes(watched), me.mode === 'PAPER' ? 1500 : 3000, [watched])
  const quotes = useMemo(() => Object.fromEntries(quoteList.map((q) => [keyOf(q), q])) as Record<string, Quote>, [quoteList])
  const { data: funds } = usePoll(api.funds, 10000, [version])
  const ltp = quotes[keyOf(selected)]?.ltp

  return (
    <div className="terminal">
      <header>
        <strong className="brand">TradeDesk</strong>
        <span className={'badge ' + (me.mode === 'LIVE' ? 'live' : 'paper')}>{me.mode === 'LIVE' ? 'LIVE · Angel One' : 'PAPER'}</span>
        {me.mode === 'PAPER' && (
          <span className="demo-note" role="note">
            Demo simulator: prices and charts are not actual market data. For real market data,{' '}
            <button className="link" onClick={() => { sessionStorage.setItem('loginMode', 'LIVE'); onLogout() }}>log in with your Angel One ID</button>.
          </span>
        )}
        <span className="spacer" />
        <span className="muted">Available</span> <strong>₹{money(funds?.availableCash)}</strong>
        <span className="muted">{me.name} ({me.clientCode})</span>
        <button onClick={onLogout}>Log out</button>
      </header>
      <Watchlist list={list} quotes={quotes} selected={selected} onSelect={setSelected}
        onAdd={(i) => setList((l) => (l.some((x) => same(x, i)) ? l : [...l, i]))}
        onRemove={(i) => setList((l) => l.filter((x) => !same(x, i)))} />
      <main>
        <Chart instrument={selected} ltp={ltp} />
        <OrderTicket key={keyOf(selected)} me={me} instrument={selected} ltp={ltp} onPlaced={() => setVersion((v) => v + 1)} />
      </main>
      <Panels version={version} onChange={() => setVersion((v) => v + 1)} />
    </div>
  )
}
