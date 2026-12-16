import { useState, type FormEvent } from 'react'
import { api, type Me, type Mode } from './api'

export default function Login({ onLogin }: { onLogin: (me: Me) => void }) {
  // the demo banner's "log in with Angel One" link opens this screen on the live tab
  const [mode, setMode] = useState<Mode>(() => (sessionStorage.getItem('loginMode') === 'LIVE' ? 'LIVE' : 'PAPER'))
  const [clientCode, setClientCode] = useState('')
  const [pin, setPin] = useState('')
  const [totp, setTotp] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError('')
    try {
      onLogin(await api.login(mode, clientCode, pin, totp))
    } catch (err) {
      setError((err as Error).message)
      setTotp('')
    } finally {
      setBusy(false)
      setPin('')
    }
  }

  return (
    <div className="center">
      <form className="card login" onSubmit={submit}>
        <h1>TradeDesk</h1>
        <div className="seg" role="radiogroup" aria-label="Account type">
          {(['PAPER', 'LIVE'] as Mode[]).map((m) => (
            <button type="button" key={m} role="radio" aria-checked={mode === m}
              className={mode === m ? 'on' : ''} onClick={() => setMode(m)}>
              {m === 'PAPER' ? 'Paper trading' : 'Angel One (live)'}
            </button>
          ))}
        </div>
        <label>
          Client code{mode === 'PAPER' && <span className="muted"> (optional)</span>}
          <input value={clientCode} onChange={(e) => setClientCode(e.target.value)} autoComplete="username"
            placeholder={mode === 'PAPER' ? 'DEMO' : 'e.g. A123456'} required={mode === 'LIVE'} />
        </label>
        {mode === 'LIVE' && (
          <>
            <label>
              PIN
              <input type="password" inputMode="numeric" value={pin} onChange={(e) => setPin(e.target.value)}
                autoComplete="current-password" pattern="\d{4,6}" required />
            </label>
            <label>
              TOTP (6-digit code from your authenticator app)
              <input inputMode="numeric" value={totp} onChange={(e) => setTotp(e.target.value)}
                autoComplete="one-time-code" pattern="\d{6}" maxLength={6} required />
            </label>
          </>
        )}
        {error && <p className="error" role="alert">{error}</p>}
        <button className="primary" disabled={busy}>{busy ? 'Signing in…' : 'Sign in'}</button>
        <p className="muted small">
          {mode === 'PAPER'
            ? 'Simulated prices and ₹10,00,000 virtual cash. No broker account needed.'
            : 'Your PIN and TOTP go straight to Angel One and are never stored.'}
        </p>
      </form>
    </div>
  )
}
