import { StrictMode, useCallback, useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css'
import App from './App.tsx'
import { Login } from './Login.tsx'
import { api, AUTH_REQUIRED_EVENT, type Me } from './api.ts'

function Root() {
  const [me, setMe] = useState<Me | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    api.me().then(setMe).catch((e: Error) => setError(e.message))
  }, [])

  useEffect(load, [load])

  useEffect(() => {
    const signedOut = () => setMe({ authenticated: false, username: null })
    window.addEventListener(AUTH_REQUIRED_EVENT, signedOut)
    return () => window.removeEventListener(AUTH_REQUIRED_EVENT, signedOut)
  }, [])

  async function logout() {
    await api.logout().catch(() => undefined)
    load()
  }

  if (error) return <main><p className="error">Backend not reachable: {error}</p></main>
  if (!me) return null
  if (!me.authenticated) return <Login onSignedIn={load} />
  return <App username={me.username!} onLogout={logout} />
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <Root />
  </StrictMode>,
)
