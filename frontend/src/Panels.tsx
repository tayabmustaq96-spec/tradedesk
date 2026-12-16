import { useState } from 'react'
import { api, money, pnlClass, type Order, type OrderType } from './api'
import { usePoll } from './usePoll'

const TABS = ['Positions', 'Holdings', 'Orders', 'Trades', 'Funds', 'Profile', 'Audit'] as const
type Tab = (typeof TABS)[number]

export default function Panels({ version, onChange }: { version: number; onChange: () => void }) {
  const [tab, setTab] = useState<Tab>('Positions')
  return (
    <section className="panels">
      <nav className="tabs" role="tablist">
        {TABS.map((t) => (
          <button key={t} role="tab" aria-selected={t === tab} className={t === tab ? 'on' : ''} onClick={() => setTab(t)}>{t}</button>
        ))}
      </nav>
      <div className="panel-body">
        {tab === 'Positions' && <Positions version={version} />}
        {tab === 'Holdings' && <Holdings version={version} />}
        {tab === 'Orders' && <Orders version={version} onChange={onChange} />}
        {tab === 'Trades' && <Trades version={version} />}
        {tab === 'Funds' && <FundsView version={version} />}
        {tab === 'Profile' && <ProfileView />}
        {tab === 'Audit' && <AuditView version={version} />}
      </div>
    </section>
  )
}

function Status({ error, empty }: { error?: string; empty: boolean }) {
  if (error) return <p className="error">{error}</p>
  return empty ? <p className="muted">Nothing here yet.</p> : null
}

const Pnl = ({ v }: { v: number }) => <span className={pnlClass(v)}>{money(v)}</span>

function Positions({ version }: { version: number }) {
  const { data = [], error } = usePoll(api.positions, 3000, [version])
  const total = data.reduce((s, p) => s + p.pnl, 0)
  return (
    <>
      <Status error={error} empty={!data.length} />
      {data.length > 0 && (
        <table>
          <thead><tr><th>Symbol</th><th>Product</th><th>Net qty</th><th>Buy avg</th><th>Sell avg</th><th>LTP</th><th>Realised</th><th>Unrealised</th><th>P&L</th></tr></thead>
          <tbody>
            {data.map((p) => (
              <tr key={p.token + p.product}>
                <td>{p.symbol}</td><td>{p.product}</td><td>{p.netQty}</td><td>{money(p.buyAvg)}</td><td>{money(p.sellAvg)}</td>
                <td>{money(p.ltp)}</td><td><Pnl v={p.realised} /></td><td><Pnl v={p.unrealised} /></td><td><Pnl v={p.pnl} /></td>
              </tr>
            ))}
          </tbody>
          <tfoot><tr><td colSpan={8}>Total P&L</td><td><Pnl v={total} /></td></tr></tfoot>
        </table>
      )}
    </>
  )
}

function Holdings({ version }: { version: number }) {
  const { data = [], error } = usePoll(api.holdings, 5000, [version])
  const invested = data.reduce((s, h) => s + h.avgPrice * h.quantity, 0)
  const current = data.reduce((s, h) => s + h.ltp * h.quantity, 0)
  const dayPnl = data.reduce((s, h) => s + (h.ltp - h.close) * h.quantity, 0)
  return (
    <>
      {data.length > 0 && (
        <div className="stats">
          <div><span className="muted">Invested</span>₹{money(invested)}</div>
          <div><span className="muted">Current value</span>₹{money(current)}</div>
          <div><span className="muted">Total P&L</span><Pnl v={current - invested} /> ({invested ? ((current - invested) / invested * 100).toFixed(2) : '0.00'}%)</div>
          <div><span className="muted">Day's P&L</span><Pnl v={dayPnl} /></div>
        </div>
      )}
      <Status error={error} empty={!data.length} />
      {data.length > 0 && (
        <table>
          <thead><tr><th>Symbol</th><th>Qty</th><th>Avg price</th><th>LTP</th><th>Current value</th><th>P&L</th><th>P&L %</th><th>Day change</th></tr></thead>
          <tbody>
            {data.map((h) => (
              <tr key={h.exchange + h.token}>
                <td>{h.symbol}</td><td>{h.quantity}</td><td>{money(h.avgPrice)}</td><td>{money(h.ltp)}</td>
                <td>{money(h.ltp * h.quantity)}</td><td><Pnl v={h.pnl} /></td>
                <td className={pnlClass(h.pnlPct)}>{h.pnlPct.toFixed(2)}%</td><td><Pnl v={(h.ltp - h.close) * h.quantity} /></td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </>
  )
}

const WORKING = ['open', 'trigger pending']

function Orders({ version, onChange }: { version: number; onChange: () => void }) {
  const { data = [], error, refresh } = usePoll(api.orders, 3000, [version])
  const [editing, setEditing] = useState<string>()
  const [actionError, setActionError] = useState('')

  async function act(fn: () => Promise<void>) {
    setActionError('')
    try {
      await fn()
      setEditing(undefined)
    } catch (e) {
      setActionError((e as Error).message)
    }
    refresh()
    onChange()
  }

  return (
    <>
      {actionError && <p className="error">{actionError}</p>}
      <Status error={error} empty={!data.length} />
      {data.length > 0 && (
        <table>
          <thead><tr><th>Time</th><th>Order id</th><th>Symbol</th><th>Side</th><th>Type</th><th>Product</th><th>Qty</th><th>Price</th><th>Trigger</th><th>Avg</th><th>Status</th><th></th></tr></thead>
          <tbody>
            {data.map((o) => editing === o.orderId
              ? <ModifyRow key={o.orderId} order={o} onCancel={() => setEditing(undefined)}
                  onSave={(r) => act(() => api.modify(o.orderId, r))} />
              : (
                <tr key={o.orderId}>
                  <td>{o.time}</td><td className="mono">{o.orderId}</td><td>{o.symbol}</td>
                  <td className={o.side === 'BUY' ? 'up' : 'down'}>{o.side}</td><td>{o.orderType}</td><td>{o.product}</td>
                  <td>{o.filledQty}/{o.quantity}</td><td>{money(o.price)}</td><td>{money(o.triggerPrice)}</td><td>{money(o.avgPrice)}</td>
                  <td><span className={'badge ' + o.status.replace(' ', '-')} title={o.message}>{o.status}</span>
                    {o.message && <div className="muted small">{o.message}</div>}</td>
                  <td className="actions">
                    {WORKING.includes(o.status) && (
                      <>
                        <button onClick={() => setEditing(o.orderId)}>Modify</button>
                        <button onClick={() => confirm(`Cancel order ${o.orderId}?`) && act(() => api.cancel(o.orderId))}>Cancel</button>
                      </>
                    )}
                  </td>
                </tr>
              ))}
          </tbody>
        </table>
      )}
    </>
  )
}

function ModifyRow({ order, onSave, onCancel }: {
  order: Order
  onSave: (r: { orderType: OrderType; quantity: number; price?: number; triggerPrice?: number }) => void
  onCancel: () => void
}) {
  const [qty, setQty] = useState(order.quantity)
  const [price, setPrice] = useState(String(order.price))
  const [trigger, setTrigger] = useState(String(order.triggerPrice))
  const type = order.orderType as OrderType
  const needsPrice = type === 'LIMIT' || type === 'STOPLOSS_LIMIT'
  const needsTrigger = type.startsWith('STOPLOSS')
  return (
    <tr className="editing">
      <td colSpan={2}>Modify {order.orderId}</td><td>{order.symbol}</td><td>{order.side}</td><td>{type}</td><td>{order.product}</td>
      <td><input type="number" min={1} value={qty} onChange={(e) => setQty(Math.max(1, Math.floor(Number(e.target.value))))} aria-label="Quantity" /></td>
      <td>{needsPrice ? <input type="number" step={0.05} value={price} onChange={(e) => setPrice(e.target.value)} aria-label="Price" /> : '—'}</td>
      <td>{needsTrigger ? <input type="number" step={0.05} value={trigger} onChange={(e) => setTrigger(e.target.value)} aria-label="Trigger price" /> : '—'}</td>
      <td colSpan={3} className="actions">
        <button className="primary" onClick={() => onSave({ orderType: type, quantity: qty,
          price: needsPrice ? Number(price) : undefined, triggerPrice: needsTrigger ? Number(trigger) : undefined })}>Save</button>
        <button onClick={onCancel}>Back</button>
      </td>
    </tr>
  )
}

function Trades({ version }: { version: number }) {
  const { data = [], error } = usePoll(api.trades, 5000, [version])
  return (
    <>
      <Status error={error} empty={!data.length} />
      {data.length > 0 && (
        <table>
          <thead><tr><th>Time</th><th>Trade id</th><th>Order id</th><th>Symbol</th><th>Side</th><th>Product</th><th>Qty</th><th>Price</th><th>Value</th></tr></thead>
          <tbody>
            {data.map((t) => (
              <tr key={t.tradeId + t.orderId}>
                <td>{t.time}</td><td className="mono">{t.tradeId}</td><td className="mono">{t.orderId}</td><td>{t.symbol}</td>
                <td className={t.side === 'BUY' ? 'up' : 'down'}>{t.side}</td><td>{t.product}</td><td>{t.quantity}</td>
                <td>{money(t.price)}</td><td>{money(t.price * t.quantity)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </>
  )
}

function FundsView({ version }: { version: number }) {
  const { data, error } = usePoll(api.funds, 5000, [version])
  if (error) return <p className="error">{error}</p>
  if (!data) return <p className="muted">Loading…</p>
  return (
    <dl className="kv">
      <dt>Available cash</dt><dd>₹{money(data.availableCash)}</dd>
      <dt>Net available</dt><dd>₹{money(data.net)}</dd>
      <dt>Used margin</dt><dd>₹{money(data.utilised)}</dd>
      <dt>Collateral</dt><dd>₹{money(data.collateral)}</dd>
      <dt>Realised M2M</dt><dd><Pnl v={data.m2mRealised} /></dd>
      <dt>Unrealised M2M</dt><dd><Pnl v={data.m2mUnrealised} /></dd>
    </dl>
  )
}

function ProfileView() {
  const { data, error } = usePoll(api.profile, 60000)
  if (error) return <p className="error">{error}</p>
  if (!data) return <p className="muted">Loading…</p>
  return (
    <dl className="kv">
      <dt>Name</dt><dd>{data.name}</dd>
      <dt>Client code</dt><dd>{data.clientCode}</dd>
      <dt>Email</dt><dd>{data.email || '—'}</dd>
      <dt>Mobile</dt><dd>{data.mobile || '—'}</dd>
      <dt>Broker</dt><dd>{data.broker}</dd>
      <dt>Exchanges</dt><dd>{data.exchanges.join(', ')}</dd>
      <dt>Products</dt><dd>{data.products.join(', ')}</dd>
      <dt>Last login</dt><dd>{data.lastLogin}</dd>
    </dl>
  )
}

function AuditView({ version }: { version: number }) {
  const { data = [], error } = usePoll(api.audit, 10000, [version])
  return (
    <>
      <Status error={error} empty={!data.length} />
      {data.length > 0 && (
        <table>
          <thead><tr><th>Time</th><th>Action</th><th>Order id</th><th>Symbol</th><th>Side</th><th>Type</th><th>Qty</th><th>Price</th><th>Result</th></tr></thead>
          <tbody>
            {data.map((a) => (
              <tr key={a.id}>
                <td>{new Date(a.createdAt).toLocaleString('en-IN')}</td><td>{a.action}</td><td className="mono">{a.orderId ?? '—'}</td>
                <td>{a.symbol ?? '—'}</td><td>{a.side ?? '—'}</td><td>{a.orderType ?? '—'}</td><td>{a.quantity ?? '—'}</td>
                <td>{money(a.price)}</td><td className={a.success ? 'up' : 'down'}>{a.success ? 'OK' : a.message}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </>
  )
}
