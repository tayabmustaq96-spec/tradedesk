import { useEffect, useState } from 'react'
import { api, keyOf, money, pnlClass, type Instrument, type Quote } from './api'

type Props = {
  list: Instrument[]
  quotes: Record<string, Quote>
  selected: Instrument
  onSelect: (i: Instrument) => void
  onAdd: (i: Instrument) => void
  onRemove: (i: Instrument) => void
}

export default function Watchlist({ list, quotes, selected, onSelect, onAdd, onRemove }: Props) {
  const [q, setQ] = useState('')
  const [results, setResults] = useState<Instrument[]>([])
  const [error, setError] = useState('')

  useEffect(() => {
    if (q.trim().length < 2) { setResults([]); setError(''); return }
    const t = setTimeout(() => api.search(q.trim()).then((r) => { setResults(r); setError('') }, (e) => setError(e.message)), 300)
    return () => clearTimeout(t)
  }, [q])

  return (
    <aside className="watchlist">
      <div className="search">
        <input placeholder="Search stocks, e.g. INFY" value={q} onChange={(e) => setQ(e.target.value)} aria-label="Search stocks" />
        {(results.length > 0 || error) && (
          <ul className="results">
            {error && <li className="error">{error}</li>}
            {results.map((r) => (
              <li key={r.exchange + r.token}>
                <button onClick={() => { onAdd(r); onSelect(r); setQ('') }}>
                  {r.symbol} <span className="muted">{r.exchange}</span>
                </button>
              </li>
            ))}
          </ul>
        )}
      </div>
      <ul className="rows">
        {list.map((i) => {
          const quote = quotes[keyOf(i)]
          const active = i.token === selected.token && i.exchange === selected.exchange
          return (
            <li key={i.exchange + i.token} className={active ? 'active' : ''}>
              <button className="row" onClick={() => onSelect(i)}>
                <span>{i.symbol.replace(/-EQ$/, '')}</span>
                <span className={pnlClass(quote?.change ?? 0)}>
                  {money(quote?.ltp)}
                  <small> {quote ? `${quote.changePct > 0 ? '+' : ''}${quote.changePct.toFixed(2)}%` : ''}</small>
                </span>
              </button>
              <button className="x" aria-label={`Remove ${i.symbol}`} onClick={() => onRemove(i)}>×</button>
            </li>
          )
        })}
      </ul>
    </aside>
  )
}
