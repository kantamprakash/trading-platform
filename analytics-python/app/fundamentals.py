"""Quality filter for fundamentally strong stocks (Step A of the strategy)."""

from pydantic import BaseModel


class FundamentalSnapshot(BaseModel):
    symbol: str
    market_cap_cr: float | None = None
    roe_pct: float | None = None
    roce_pct: float | None = None
    debt_to_equity: float | None = None
    sales_growth_3y: float | None = None
    profit_growth_3y: float | None = None
    promoter_holding: float | None = None
    pledged_pct: float | None = None
    operating_cf_cr: float | None = None


class QualityResult(BaseModel):
    symbol: str
    passed: bool
    score: int          # number of rules passed
    total: int
    failed_rules: list[str]


# (rule name, field, test). Missing data counts as a failed rule.
RULES = [
    ("Market cap > ₹5,000 cr", "market_cap_cr", lambda v: v > 5000),
    ("ROE > 15%", "roe_pct", lambda v: v > 15),
    ("ROCE > 15%", "roce_pct", lambda v: v > 15),
    ("Debt/Equity < 0.5", "debt_to_equity", lambda v: v < 0.5),
    ("3y sales growth > 10%", "sales_growth_3y", lambda v: v > 10),
    ("3y profit growth > 10%", "profit_growth_3y", lambda v: v > 10),
    ("Promoter holding > 40%", "promoter_holding", lambda v: v > 40),
    ("Pledged < 5%", "pledged_pct", lambda v: v < 5),
    ("Positive operating cash flow", "operating_cf_cr", lambda v: v > 0),
]


def score_quality(s: FundamentalSnapshot) -> QualityResult:
    failed = []
    for name, field, test in RULES:
        value = getattr(s, field)
        if value is None or not test(value):
            failed.append(name)
    passed_count = len(RULES) - len(failed)
    return QualityResult(
        symbol=s.symbol,
        passed=not failed,
        score=passed_count,
        total=len(RULES),
        failed_rules=failed,
    )
