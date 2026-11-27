"""Analytics service: fundamentals scoring, indicators, scans and backtests.

This service never talks to the broker. The Java backend calls it over HTTP.
"""

from fastapi import FastAPI

from app.fundamentals import FundamentalSnapshot, QualityResult, score_quality

app = FastAPI(title="Trading Analytics", version="0.1.0")


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "UP"}


@app.post("/fundamentals/quality", response_model=QualityResult)
def quality(snapshot: FundamentalSnapshot) -> QualityResult:
    """Check one stock against the agreed quality filter."""
    return score_quality(snapshot)
