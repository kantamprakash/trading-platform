-- Core schema for the swing trading platform.

CREATE TABLE instruments (
    id               BIGSERIAL PRIMARY KEY,
    symbol           VARCHAR(32)  NOT NULL,
    exchange         VARCHAR(8)   NOT NULL DEFAULT 'NSE',
    name             VARCHAR(255),
    isin             VARCHAR(12),
    instrument_token BIGINT,                -- Kite instrument token
    sector           VARCHAR(128),
    active           BOOLEAN      NOT NULL DEFAULT TRUE,
    UNIQUE (exchange, symbol)
);

-- End-of-day prices from NSE bhavcopy.
CREATE TABLE daily_candles (
    instrument_id BIGINT        NOT NULL REFERENCES instruments (id),
    trade_date    DATE          NOT NULL,
    open          NUMERIC(14,2) NOT NULL,
    high          NUMERIC(14,2) NOT NULL,
    low           NUMERIC(14,2) NOT NULL,
    close         NUMERIC(14,2) NOT NULL,
    volume        BIGINT        NOT NULL,
    PRIMARY KEY (instrument_id, trade_date)
);

-- Fundamentals snapshot imported from a Screener.in CSV export.
CREATE TABLE fundamentals (
    instrument_id      BIGINT       NOT NULL REFERENCES instruments (id),
    as_of              DATE         NOT NULL,
    market_cap_cr      NUMERIC(16,2),
    roe_pct            NUMERIC(8,2),
    roce_pct           NUMERIC(8,2),
    debt_to_equity     NUMERIC(8,2),
    sales_growth_3y    NUMERIC(8,2),
    profit_growth_3y   NUMERIC(8,2),
    promoter_holding   NUMERIC(8,2),
    pledged_pct        NUMERIC(8,2),
    operating_cf_cr    NUMERIC(16,2),
    next_result_date   DATE,
    PRIMARY KEY (instrument_id, as_of)
);

-- Trade ideas produced by the analytics service, waiting for manual approval.
CREATE TABLE signals (
    id             BIGSERIAL PRIMARY KEY,
    instrument_id  BIGINT        NOT NULL REFERENCES instruments (id),
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    strategy       VARCHAR(64)   NOT NULL,
    side           VARCHAR(4)    NOT NULL CHECK (side IN ('BUY', 'SELL')),
    entry_price    NUMERIC(14,2) NOT NULL,
    stop_price     NUMERIC(14,2),
    target_price   NUMERIC(14,2),
    quantity       INTEGER       NOT NULL,
    risk_amount    NUMERIC(14,2),
    score          NUMERIC(6,2),
    notes          TEXT,
    status         VARCHAR(16)   NOT NULL DEFAULT 'PENDING'
                   CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'EXPIRED')),
    decided_at     TIMESTAMPTZ
);

-- Orders sent to the broker (or simulated in PAPER mode).
CREATE TABLE orders (
    id               BIGSERIAL PRIMARY KEY,
    signal_id        BIGINT REFERENCES signals (id),
    instrument_id    BIGINT        NOT NULL REFERENCES instruments (id),
    mode             VARCHAR(8)    NOT NULL CHECK (mode IN ('PAPER', 'LIVE')),
    kind             VARCHAR(8)    NOT NULL CHECK (kind IN ('REGULAR', 'AMO', 'GTT')),
    side             VARCHAR(4)    NOT NULL CHECK (side IN ('BUY', 'SELL')),
    quantity         INTEGER       NOT NULL,
    price            NUMERIC(14,2),
    trigger_price    NUMERIC(14,2),
    broker_order_id  VARCHAR(64),
    status           VARCHAR(16)   NOT NULL,
    filled_quantity  INTEGER       NOT NULL DEFAULT 0,
    average_price    NUMERIC(14,2),
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ   NOT NULL DEFAULT now()
);

-- One row per swing trade from entry to exit.
CREATE TABLE positions (
    id             BIGSERIAL PRIMARY KEY,
    instrument_id  BIGINT        NOT NULL REFERENCES instruments (id),
    mode           VARCHAR(8)    NOT NULL CHECK (mode IN ('PAPER', 'LIVE')),
    quantity       INTEGER       NOT NULL,
    entry_price    NUMERIC(14,2) NOT NULL,
    entry_date     DATE          NOT NULL,
    stop_price     NUMERIC(14,2) NOT NULL,
    target_price   NUMERIC(14,2),
    gtt_id         VARCHAR(64),
    exit_price     NUMERIC(14,2),
    exit_date      DATE,
    exit_reason    VARCHAR(32),
    status         VARCHAR(8)    NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'CLOSED'))
);

-- Daily Kite login session (access token stored encrypted).
CREATE TABLE broker_sessions (
    id                     BIGSERIAL PRIMARY KEY,
    user_id                VARCHAR(32)  NOT NULL,
    access_token_encrypted TEXT         NOT NULL,
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at             TIMESTAMPTZ  NOT NULL
);

-- Append-only record of every decision and broker call.
CREATE TABLE audit_log (
    id         BIGSERIAL PRIMARY KEY,
    at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    actor      VARCHAR(32)  NOT NULL,
    action     VARCHAR(64)  NOT NULL,
    details    JSONB
);

CREATE INDEX idx_signals_status ON signals (status);
CREATE INDEX idx_positions_status ON positions (status);
CREATE INDEX idx_audit_at ON audit_log (at);
