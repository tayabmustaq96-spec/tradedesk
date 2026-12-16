import { createChart, type IChartApi, type ISeriesApi, type UTCTimestamp } from 'lightweight-charts'
import { useEffect, useRef, useState } from 'react'
import { api, type Candle, type Instrument, type Interval } from './api'

const IST_OFFSET = 5.5 * 3600 // the chart draws UTC; shift so the axis shows Indian market time
const SECONDS: Record<Interval, number> = { ONE_MINUTE: 60, FIVE_MINUTE: 300, FIFTEEN_MINUTE: 900, ONE_HOUR: 3600, ONE_DAY: 86400 }
const LABELS: Record<Interval, string> = { ONE_MINUTE: '1m', FIVE_MINUTE: '5m', FIFTEEN_MINUTE: '15m', ONE_HOUR: '1h', ONE_DAY: '1D' }

type Props = { instrument: Instrument; ltp?: number }

export default function Chart({ instrument, ltp }: Props) {
  const box = useRef<HTMLDivElement>(null)
  const chart = useRef<IChartApi>(null)
  const candles = useRef<ISeriesApi<'Candlestick'>>(null)
  const volume = useRef<ISeriesApi<'Histogram'>>(null)
  const last = useRef<Candle>(null)
  const [interval, setTimeframe] = useState<Interval>('FIVE_MINUTE')
  const [error, setError] = useState('')

  useEffect(() => {
    const c = createChart(box.current!, {
      autoSize: true,
      layout: { background: { color: '#0f1419' }, textColor: '#9aa4b2' },
      grid: { vertLines: { color: '#1c232c' }, horzLines: { color: '#1c232c' } },
      timeScale: { timeVisible: true, secondsVisible: false, borderColor: '#2a323c' },
      rightPriceScale: { borderColor: '#2a323c' },
    })
    candles.current = c.addCandlestickSeries({ upColor: '#26a69a', downColor: '#ef5350', wickUpColor: '#26a69a', wickDownColor: '#ef5350', borderVisible: false })
    volume.current = c.addHistogramSeries({ priceScaleId: '', priceFormat: { type: 'volume' } })
    volume.current.priceScale().applyOptions({ scaleMargins: { top: 0.82, bottom: 0 } })
    chart.current = c
    return () => c.remove()
  }, [])

  useEffect(() => {
    let stale = false
    setError('')
    api.candles(instrument, interval).then((data) => {
      if (stale) return
      const shifted = data.map((d) => ({ ...d, time: d.time + IST_OFFSET }))
      candles.current!.setData(shifted.map((d) => ({ ...d, time: d.time as UTCTimestamp })))
      volume.current!.setData(shifted.map((d) => ({
        time: d.time as UTCTimestamp, value: d.volume, color: d.close >= d.open ? '#26a69a55' : '#ef535055',
      })))
      last.current = shifted.at(-1) ?? null
      chart.current!.timeScale().fitContent()
    }, (e) => !stale && setError(e.message))
    return () => { stale = true }
  }, [instrument, interval])

  // Move the last candle with each new price, opening a new one when its time bucket has passed
  useEffect(() => {
    const prev = last.current
    if (ltp == null || !prev) return
    const step = SECONDS[interval]
    const bucket = Math.floor((Date.now() / 1000 + IST_OFFSET) / step) * step
    const next: Candle = interval !== 'ONE_DAY' && bucket > prev.time
      ? { time: bucket, open: ltp, high: ltp, low: ltp, close: ltp, volume: 0 }
      : { ...prev, high: Math.max(prev.high, ltp), low: Math.min(prev.low, ltp), close: ltp }
    candles.current!.update({ ...next, time: next.time as UTCTimestamp })
    last.current = next
  }, [ltp, interval])

  return (
    <div className="chart">
      <div className="chart-bar">
        <strong>{instrument.symbol}</strong>
        <span className="muted">{instrument.exchange}</span>
        <div className="seg small">
          {(Object.keys(LABELS) as Interval[]).map((i) => (
            <button key={i} className={i === interval ? 'on' : ''} onClick={() => setTimeframe(i)}>{LABELS[i]}</button>
          ))}
        </div>
        {error && <span className="error">{error}</span>}
      </div>
      <div ref={box} className="chart-box" />
    </div>
  )
}
