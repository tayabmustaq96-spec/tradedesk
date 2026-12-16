import { useState, type FormEvent } from 'react'
import { api, money, type Instrument, type Me, type OrderType } from './api'

type Props = { me: Me; instrument: Instrument; ltp?: number; onPlaced: () => void }

export default function OrderTicket({ me, instrument, ltp, onPlaced }: Props) {
  const [side, setSide] = useState<'BUY' | 'SELL'>('BUY')
  const [product, setProduct] = useState<'DELIVERY' | 'INTRADAY'>('DELIVERY')
  const [orderType, setOrderType] = useState<OrderType>('MARKET')
  const [qty, setQty] = useState(1)
  const [price, setPrice] = useState('')
  const [trigger, setTrigger] = useState('')
  const [msg, setMsg] = useState<{ ok: boolean; text: string }>()
  const [busy, setBusy] = useState(false)

  const live = me.mode === 'LIVE'
  const blocked = live && !me.liveOrdersEnabled
  const needsPrice = orderType === 'LIMIT' || orderType === 'STOPLOSS_LIMIT'
  const needsTrigger = orderType.startsWith('STOPLOSS')
  const estimate = (needsPrice ? Number(price) : ltp ?? 0) * qty

  function pickType(t: OrderType) {
    setOrderType(t)
    if (ltp && !price) setPrice(ltp.toFixed(2))
    if (ltp && !trigger) setTrigger(ltp.toFixed(2))
  }

  async function submit(e: FormEvent) {
    e.preventDefault()
    const what = `${side} ${qty} ${instrument.symbol} ${orderType}${needsPrice ? ' @ ' + price : ''} (${product})`
    if (live && !confirm(`Place a REAL order with Angel One?\n\n${what}`)) return
    setBusy(true)
    setMsg(undefined)
    try {
      const { orderId } = await api.place({
        ...instrument, side, orderType, product, quantity: qty,
        price: needsPrice ? Number(price) : undefined,
        triggerPrice: needsTrigger ? Number(trigger) : undefined,
      })
      setMsg({ ok: true, text: `Order ${orderId} sent: ${what}` })
      onPlaced()
    } catch (err) {
      setMsg({ ok: false, text: (err as Error).message })
      onPlaced() // rejected orders still show in the order book
    } finally {
      setBusy(false)
    }
  }

  return (
    <form className={`ticket ${side === 'BUY' ? 'buy' : 'sell'}`} onSubmit={submit}>
      <div className="seg">
        {(['BUY', 'SELL'] as const).map((s) => (
          <button type="button" key={s} className={side === s ? 'on ' + s.toLowerCase() : ''} onClick={() => setSide(s)}>{s}</button>
        ))}
      </div>
      <div className="muted small">{instrument.symbol} · LTP {money(ltp)}</div>
      <div className="seg small">
        {(['DELIVERY', 'INTRADAY'] as const).map((p) => (
          <button type="button" key={p} className={product === p ? 'on' : ''} onClick={() => setProduct(p)}>
            {p === 'DELIVERY' ? 'Delivery (CNC)' : 'Intraday (MIS)'}
          </button>
        ))}
      </div>
      <label>Order type
        <select value={orderType} onChange={(e) => pickType(e.target.value as OrderType)}>
          <option value="MARKET">Market</option>
          <option value="LIMIT">Limit</option>
          <option value="STOPLOSS_LIMIT">Stop-loss limit</option>
          <option value="STOPLOSS_MARKET">Stop-loss market</option>
        </select>
      </label>
      <label>Quantity
        <input type="number" min={1} step={1} value={qty} onChange={(e) => setQty(Math.max(1, Math.floor(Number(e.target.value))))} required />
      </label>
      {needsPrice && (
        <label>Price
          <input type="number" min={0.05} step={0.05} value={price} onChange={(e) => setPrice(e.target.value)} required />
        </label>
      )}
      {needsTrigger && (
        <label>Trigger price
          <input type="number" min={0.05} step={0.05} value={trigger} onChange={(e) => setTrigger(e.target.value)} required />
        </label>
      )}
      <div className="muted small">Approx. value ₹{money(estimate)}</div>
      {blocked && <p className="warn small">Live orders are off. Set LIVE_ORDERS_ENABLED=true in backend/.env to trade.</p>}
      <button className={`primary ${side.toLowerCase()}`} disabled={busy || blocked}>
        {busy ? 'Sending…' : `${side} ${instrument.symbol.replace(/-EQ$/, '')}`}
      </button>
      {msg && <p className={msg.ok ? 'ok small' : 'error small'} role="status">{msg.text}</p>}
    </form>
  )
}
