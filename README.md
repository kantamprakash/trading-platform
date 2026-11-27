# Swing Trader

A personal swing-trading platform for a Zerodha account: buy fundamentally strong NSE stocks, hold for 3–4 weeks, and approve every trade by hand.

| Folder | What it is |
|---|---|
| `frontend/` | React + TypeScript (Vite) dashboard |
| `backend-java/` | Spring Boot 4 API, the only service that talks to Zerodha. Also holds the risk engine, scheduler and audit log. |
| `analytics-python/` | FastAPI service for fundamentals scoring, indicators, scans and backtests. It has no broker access. |
| `docker-compose.yml` | PostgreSQL plus all three services |

## Risk limits (`backend-java/src/main/resources/application.yml`)
| Limit | Value |
|---|---|
| Capital | ₹25,000 |
| Max risk per trade | 5% (₹1,250) |
| Max position size | 40% (₹10,000) |
| Max open positions | 3 |
| Max total open risk | 12% (₹3,000) |

The app starts in **PAPER** mode and stays there for one market week before any switch to LIVE.

## Run everything with Docker
```bash
cp .env.example .env        # set DB_PASSWORD
docker compose up --build
```
Open http://localhost:3000.

## Run for development
```bash
docker compose up db                                   # Postgres only
cd analytics-python && python3 -m venv .venv && .venv/bin/pip install -r requirements-dev.txt
.venv/bin/uvicorn app.main:app --reload --port 8000     # analytics
cd backend-java && ./mvnw spring-boot:run               # backend on :8080
cd frontend && npm install && npm run dev               # UI on :5173 (proxies /api)
```
For local runs, Spring falls back to user and password `trading`. Set `DB_USER` and `DB_PASSWORD` to match your `.env`, or use `trading` in `.env`.

## Tests
```bash
cd backend-java && ./mvnw test
cd analytics-python && .venv/bin/python -m pytest
cd frontend && npm run build
```

## Roadmap
1. ✅ Skeleton, Docker setup, schema, risk sizing
2. Zerodha login (Kite Connect), and read-only holdings and funds
3. NSE bhavcopy prices and Screener.in CSV import, with charts
4. Scans and backtests
5. One week of paper trading
6. Live trading with approval and GTT OCO exits
7. Deploy to the Hostinger VPS
