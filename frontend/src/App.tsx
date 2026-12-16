import { useEffect, useState } from 'react'
import { api, onUnauthorized, type Me } from './api'
import Login from './Login'
import Terminal from './Terminal'

export default function App() {
  const [me, setMe] = useState<Me | null>()

  useEffect(() => {
    api.me().then(setMe, () => setMe(null))
    const drop = () => setMe(null)
    onUnauthorized.addEventListener('401', drop)
    return () => onUnauthorized.removeEventListener('401', drop)
  }, [])

  if (me === undefined) return <div className="center muted">Loading…</div>
  if (me === null) return <Login onLogin={setMe} />
  return <Terminal me={me} onLogout={() => api.logout().finally(() => setMe(null))} />
}
