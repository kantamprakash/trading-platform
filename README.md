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

## Sign in
The dashboard has a single user. It uses two-step sign-in: a password, then a 6-digit code from an authenticator app.

1. In `.env`, set `APP_ENCRYPTION_KEY` (`openssl rand -base64 32`), `ADMIN_USERNAME` and `ADMIN_PASSWORD` (at least 12 characters).
2. Run `docker compose up -d`. On first start the backend creates the user (check with `docker compose logs backend`).
3. Open the dashboard and sign in. The first time, scan the QR code with Google Authenticator, Microsoft Authenticator or a similar app, then enter the code it shows.
4. Remove `ADMIN_PASSWORD` from `.env`. It's only used to create the user.

Security details:
- Passwords are hashed with bcrypt.
- The authenticator secret is stored encrypted, and a code can't be reused.
- 5 wrong attempts lock the account for 15 minutes.
- Sessions use an HttpOnly cookie and time out after 8 hours idle. POST requests need the CSRF token.
- There's no sign-up page.
- Every sign-in, failure and sign-out is recorded in `audit_log`.

**Lost your phone?** Clear the authenticator so you can set it up again on next sign-in:
`docker compose exec db psql -U trading -d trading -c "update app_users set totp_secret_encrypted = null"`

## Connect Zerodha (once per day)
1. Create a Kite Connect app at https://developers.kite.trade.
   - Redirect URL: `http://127.0.0.1:3000/api/kite/callback` while running locally. Change it to `https://trade.tekworld.tech/api/kite/callback` after deployment.
   - Static IP: `189.72.181.68` (the VPS)
2. Put `KITE_API_KEY`, `KITE_API_SECRET` and `APP_ENCRYPTION_KEY` (`openssl rand -base64 32`) in `.env`, then run `docker compose up -d backend`.
3. Each morning, click **Connect Zerodha** in the dashboard. Kite tokens expire at 06:00 IST.

The access token is stored encrypted with AES-256-GCM. The API secret never leaves the backend. Every login, logout and rejected login is written to `audit_log`.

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
2. ✅ Zerodha login (Kite Connect), and read-only holdings, positions and funds
3. NSE bhavcopy prices and Screener.in CSV import, with charts
4. Scans and backtests
5. One week of paper trading
6. Live trading with approval and GTT OCO exits
7. ✅ App login (password + authenticator code)
8. Deploy to the Hostinger VPS at trade.tekworld.tech
