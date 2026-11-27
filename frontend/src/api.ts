export type Status = {
  mode: 'PAPER' | 'LIVE'
  paperTradingDays: number
  database: boolean
  analytics: boolean
}

export type RiskSettings = {
  capital: number
  maxRiskPerTradePct: number
  maxPositionPct: number
  maxOpenPositions: number
  maxTotalOpenRiskPct: number
}

export type SizingResult = {
  accepted: boolean
  quantity: number
  positionValue: number
  riskAmount: number
  reason: string | null
}

async function get<T>(path: string): Promise<T> {
  const res = await fetch(path)
  if (!res.ok) throw new Error(`${path} → ${res.status}`)
  return res.json() as Promise<T>
}

export const api = {
  status: () => get<Status>('/api/status'),
  risk: () => get<RiskSettings>('/api/settings/risk'),
  size: (entry: number, stop: number) =>
    get<SizingResult>(`/api/risk/size?entry=${entry}&stop=${stop}`),
}
