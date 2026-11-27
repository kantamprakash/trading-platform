import { useEffect, useState, type FormEvent } from 'react'
import QRCode from 'qrcode'
import { api, ApiError } from './api'

type Stage = 'password' | 'totp' | 'enroll'

export function Login({ onSignedIn }: { onSignedIn: () => void }) {
  const [stage, setStage] = useState<Stage>('password')
  const [error, setError] = useState<string | null>(null)

  function fail(e: unknown) {
    if (e instanceof ApiError && e.code === 'LOGIN_REQUIRED') {
      setStage('password')
      setError('That took too long. Please sign in again.')
    } else {
      setError(e instanceof Error ? e.message : 'Something went wrong')
    }
  }

  return (
    <main className="login">
      <section className="card">
        <h1>Swing Trader</h1>
        {stage === 'password' && (
          <PasswordStep
            onNext={(next) => {
              setError(null)
              setStage(next === 'ENROLL' ? 'enroll' : 'totp')
            }}
            onError={fail}
          />
        )}
        {stage === 'enroll' && <EnrollStep onDone={onSignedIn} onError={fail} />}
        {stage === 'totp' && <CodeStep onDone={onSignedIn} onError={fail} />}
        {error && <p className="error" role="alert">{error}</p>}
      </section>
    </main>
  )
}

function PasswordStep({ onNext, onError }: {
  onNext: (next: 'TOTP' | 'ENROLL') => void
  onError: (e: unknown) => void
}) {
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    try {
      onNext((await api.login(username, password)).next)
    } catch (err) {
      onError(err)
    } finally {
      setBusy(false)
    }
  }

  return (
    <form onSubmit={submit} className="stack">
      <label>Username<input autoComplete="username" value={username} onChange={(e) => setUsername(e.target.value)} required autoFocus /></label>
      <label>Password<input type="password" autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} required /></label>
      <button type="submit" disabled={busy}>{busy ? 'Signing in…' : 'Sign in'}</button>
    </form>
  )
}

function CodeForm({ onDone, onError, label }: { onDone: () => void; onError: (e: unknown) => void; label: string }) {
  const [code, setCode] = useState('')
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    try {
      await api.totpVerify(code)
      onDone()
    } catch (err) {
      setCode('')
      onError(err)
    } finally {
      setBusy(false)
    }
  }

  return (
    <form onSubmit={submit} className="stack">
      <label>{label}
        <input inputMode="numeric" autoComplete="one-time-code" pattern="\d{6}" maxLength={6}
          value={code} onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))} required autoFocus />
      </label>
      <button type="submit" disabled={busy || code.length !== 6}>{busy ? 'Checking…' : 'Verify'}</button>
    </form>
  )
}

function CodeStep({ onDone, onError }: { onDone: () => void; onError: (e: unknown) => void }) {
  return <CodeForm onDone={onDone} onError={onError} label="6-digit code from your authenticator app" />
}

function EnrollStep({ onDone, onError }: { onDone: () => void; onError: (e: unknown) => void }) {
  const [secret, setSecret] = useState<string | null>(null)
  const [qr, setQr] = useState<string | null>(null)

  useEffect(() => {
    api.totpSetup()
      .then(async (s) => {
        setSecret(s.secret)
        setQr(await QRCode.toDataURL(s.otpauthUri, { margin: 1, width: 200 }))
      })
      .catch(onError)
  }, [onError])

  return (
    <div className="stack">
      <p>Set up two-step sign-in. Scan this with Google Authenticator, Microsoft Authenticator or a similar app.</p>
      {qr ? <img src={qr} alt="Authenticator QR code" width={200} height={200} className="qr" /> : <p className="muted">Generating…</p>}
      {secret && (
        <p className="muted small">
          Can't scan? Enter this key: <code className="secret">{secret.match(/.{1,4}/g)!.join(' ')}</code>
        </p>
      )}
      <CodeForm onDone={onDone} onError={onError} label="Then enter the 6-digit code it shows" />
    </div>
  )
}
