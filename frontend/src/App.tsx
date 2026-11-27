import { useEffect, useState, type FormEvent } from 'react'
import { api, type RiskSettings, type SizingResult, type Status } from './api'
import { inr } from './format'
import { Zerodha } from './Zerodha'

function Dot({ ok }: { ok: boolean }) {
  return <span className={ok ? 'dot ok' : 'dot bad'} aria-label={ok ? 'up' : 'down'} />
}

export default function App({ username, onLogout }: { username: string; onLogout: () => void }) {
  const [status, setStatus] = useState<Status | null>(null)
  const [risk, setRisk] = useState<RiskSettings | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    Promise.all([api.status(), api.risk()])
      .then(([s, r]) => {
        setStatus(s)
        setRisk(r)
      })
      .catch((e: Error) => setError(e.message))
  }, [])

  return (
    <main>
      <header>
        <h1>Swing Trader</h1>
        <div className="row">
          {status && (
            <span className={`mode ${status.mode.toLowerCase()}`}>
              {status.mode === 'PAPER' ? `Paper trading · ${status.paperTradingDays} days` : 'LIVE'}
            </span>
          )}
          <span className="muted">{username}</span>
          <button className="secondary" onClick={onLogout}>Sign out</button>
        </div>
      </header>

      {error && <p className="error">Backend not reachable: {error}</p>}

      {status && <Zerodha />}

      {status && (
        <section className="card">
          <h2>System</h2>
          <ul className="plain">
            <li><Dot ok={true} /> Backend (Java)</li>
            <li><Dot ok={status.analytics} /> Analytics (Python)</li>
            <li><Dot ok={status.database} /> Database</li>
          </ul>
        </section>
      )}

      {risk && (
        <section className="card">
          <h2>Risk limits</h2>
          <dl className="grid">
            <dt>Capital</dt><dd>{inr(risk.capital)}</dd>
            <dt>Max risk per trade</dt>
            <dd>{risk.maxRiskPerTradePct}% ({inr((risk.capital * risk.maxRiskPerTradePct) / 100)})</dd>
            <dt>Max position size</dt>
            <dd>{risk.maxPositionPct}% ({inr((risk.capital * risk.maxPositionPct) / 100)})</dd>
            <dt>Max open positions</dt><dd>{risk.maxOpenPositions}</dd>
            <dt>Max total open risk</dt>
            <dd>{risk.maxTotalOpenRiskPct}% ({inr((risk.capital * risk.maxTotalOpenRiskPct) / 100)})</dd>
          </dl>
        </section>
      )}

      {risk && <SizeCalculator />}
    </main>
  )
}

function SizeCalculator() {
  const [entry, setEntry] = useState('')
  const [stop, setStop] = useState('')
  const [result, setResult] = useState<SizingResult | null>(null)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setResult(await api.size(Number(entry), Number(stop)))
  }

  return (
    <section className="card">
      <h2>Position size calculator</h2>
      <form onSubmit={submit} className="row">
        <label>Entry ₹<input type="number" step="0.05" min="0" value={entry} onChange={(e) => setEntry(e.target.value)} required /></label>
        <label>Stop-loss ₹<input type="number" step="0.05" min="0" value={stop} onChange={(e) => setStop(e.target.value)} required /></label>
        <button type="submit">Calculate</button>
      </form>
      {result &&
        (result.accepted ? (
          <p>
            Buy <strong>{result.quantity}</strong> shares · position {inr(result.positionValue)} · risk{' '}
            {inr(result.riskAmount)}
          </p>
        ) : (
          <p className="error">Not allowed: {result.reason}</p>
        ))}
    </section>
  )
}
