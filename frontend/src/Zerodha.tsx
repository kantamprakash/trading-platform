import { useCallback, useEffect, useState } from 'react'
import { api, NotConnectedError, type Funds, type Holding, type KiteSession, type Position } from './api'
import { inr, signClass } from './format'

/** Reads and removes ?kite=connected|error&reason=… left by the login callback. */
function takeLoginResult(): { ok: boolean; message: string } | null {
  const params = new URLSearchParams(window.location.search)
  const result = params.get('kite')
  if (!result) return null
  window.history.replaceState(null, '', window.location.pathname)
  return result === 'connected'
    ? { ok: true, message: 'Zerodha connected.' }
    : { ok: false, message: params.get('reason') ?? 'Zerodha login failed.' }
}

export function Zerodha() {
  const [notice] = useState(takeLoginResult)
  const [session, setSession] = useState<KiteSession | null>(null)
  const [error, setError] = useState<string | null>(null)

  const refresh = useCallback(() => {
    api.kiteSession().then(setSession).catch((e: Error) => setError(e.message))
  }, [])

  useEffect(refresh, [refresh])

  async function disconnect() {
    await api.kiteLogout()
    refresh()
  }

  return (
    <>
      {notice && <p className={notice.ok ? 'notice ok' : 'notice bad'}>{notice.message}</p>}

      <section className="card">
        <h2>Zerodha</h2>
        {error && <p className="error">{error}</p>}
        {session && !session.configured && (
          <p className="muted">
            Not configured. Add <code>KITE_API_KEY</code>, <code>KITE_API_SECRET</code> and{' '}
            <code>APP_ENCRYPTION_KEY</code> to <code>.env</code> and restart the backend.
          </p>
        )}
        {session?.configured && !session.connected && (
          <div className="row between">
            <span className="muted">Not connected today. Log in once each morning.</span>
            <a className="button" href="/api/kite/login">Connect Zerodha</a>
          </div>
        )}
        {session?.connected && (
          <div className="row between">
            <span>
              Connected as <strong>{session.userId}</strong>
              <span className="muted">
                {' '}· until{' '}
                {new Date(session.expiresAt!).toLocaleString('en-IN', {
                  timeZone: 'Asia/Kolkata', dateStyle: 'medium', timeStyle: 'short',
                })}
              </span>
            </span>
            <button className="secondary" onClick={disconnect}>Disconnect</button>
          </div>
        )}
      </section>

      {session?.connected && <Portfolio onExpired={refresh} />}
    </>
  )
}

function Portfolio({ onExpired }: { onExpired: () => void }) {
  const [funds, setFunds] = useState<Funds | null>(null)
  const [holdings, setHoldings] = useState<Holding[] | null>(null)
  const [positions, setPositions] = useState<Position[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    Promise.all([api.funds(), api.holdings(), api.positions()])
      .then(([f, h, p]) => {
        setFunds(f)
        setHoldings(h)
        setPositions(p.net.filter((x) => x.quantity !== 0))
      })
      .catch((e: Error) => (e instanceof NotConnectedError ? onExpired() : setError(e.message)))
  }, [onExpired])

  if (error) return <p className="error">Could not load portfolio: {error}</p>
  if (!funds || !holdings || !positions) return <p className="muted">Loading portfolio…</p>

  const invested = holdings.reduce((s, h) => s + h.averagePrice * (h.quantity + h.t1Quantity), 0)
  const current = holdings.reduce((s, h) => s + h.lastPrice * (h.quantity + h.t1Quantity), 0)
  const pnl = current - invested

  return (
    <>
      <section className="card">
        <h2>Funds &amp; holdings value</h2>
        <dl className="stats">
          <div><dt>Available cash</dt><dd>{inr(funds.available.liveBalance)}</dd></div>
          <div><dt>Invested</dt><dd>{inr(invested)}</dd></div>
          <div><dt>Current value</dt><dd>{inr(current)}</dd></div>
          <div><dt>Total P&amp;L</dt><dd className={signClass(pnl)}>{inr(pnl)}</dd></div>
        </dl>
      </section>

      <section className="card">
        <h2>Holdings ({holdings.length})</h2>
        {holdings.length === 0 ? (
          <p className="muted">No holdings yet.</p>
        ) : (
          <table>
            <thead>
              <tr><th>Stock</th><th>Qty</th><th>Avg</th><th>LTP</th><th>P&amp;L</th><th>Day</th></tr>
            </thead>
            <tbody>
              {holdings.map((h) => (
                <tr key={h.tradingsymbol}>
                  <td>{h.tradingsymbol}</td>
                  <td>{h.quantity + h.t1Quantity}{h.t1Quantity > 0 && <span className="muted"> (T1 {h.t1Quantity})</span>}</td>
                  <td>{inr(h.averagePrice, 2)}</td>
                  <td>{inr(h.lastPrice, 2)}</td>
                  <td className={signClass(h.pnl)}>{inr(h.pnl, 2)}</td>
                  <td className={signClass(h.dayChangePercentage)}>{h.dayChangePercentage.toFixed(2)}%</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>

      {positions.length > 0 && (
        <section className="card">
          <h2>Today's positions</h2>
          <table>
            <thead>
              <tr><th>Stock</th><th>Product</th><th>Qty</th><th>Avg</th><th>LTP</th><th>P&amp;L</th></tr>
            </thead>
            <tbody>
              {positions.map((p) => (
                <tr key={p.tradingsymbol + p.product}>
                  <td>{p.tradingsymbol}</td>
                  <td>{p.product}</td>
                  <td>{p.quantity}</td>
                  <td>{inr(p.averagePrice, 2)}</td>
                  <td>{inr(p.lastPrice, 2)}</td>
                  <td className={signClass(p.pnl)}>{inr(p.pnl, 2)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </section>
      )}
    </>
  )
}
