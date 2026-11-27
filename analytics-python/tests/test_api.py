from fastapi.testclient import TestClient

from app.main import app

client = TestClient(app)

STRONG = {
    "symbol": "GOODCO",
    "market_cap_cr": 20000,
    "roe_pct": 22,
    "roce_pct": 25,
    "debt_to_equity": 0.1,
    "sales_growth_3y": 15,
    "profit_growth_3y": 18,
    "promoter_holding": 55,
    "pledged_pct": 0,
    "operating_cf_cr": 900,
}


def test_health():
    assert client.get("/health").json() == {"status": "UP"}


def test_strong_company_passes():
    r = client.post("/fundamentals/quality", json=STRONG).json()
    assert r["passed"] is True
    assert r["score"] == r["total"]


def test_high_debt_and_missing_data_fail():
    weak = {**STRONG, "debt_to_equity": 1.2, "roce_pct": None}
    r = client.post("/fundamentals/quality", json=weak).json()
    assert r["passed"] is False
    assert set(r["failed_rules"]) == {"Debt/Equity < 0.5", "ROCE > 15%"}
