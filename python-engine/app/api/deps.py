"""FastAPI dependency wiring for settings, clients, validators, and evaluators."""

from __future__ import annotations

from functools import lru_cache

from fastapi import Request

from app.config import Settings, get_settings
from app.services.backtest_simulator import BacktestSimulatorService
from app.services.backtest_vectorized import VectorizedResearchPreparer
from app.services.backtest_walk_forward import WalkForwardSimulatorService
from app.services.indicator_service import IndicatorService
from app.services.market_data_client import JavaMarketDataClient
from app.services.market_data_validator import MarketDataQualityValidator
from app.services.signal_engine import SignalEngine
from app.services.strategy_evaluator import StrategyEvaluator


@lru_cache(maxsize=1)
def get_market_data_client() -> JavaMarketDataClient:
    return JavaMarketDataClient(get_settings())


@lru_cache(maxsize=1)
def get_validator() -> MarketDataQualityValidator:
    return MarketDataQualityValidator(get_settings())


@lru_cache(maxsize=1)
def get_indicator_service() -> IndicatorService:
    return IndicatorService()


@lru_cache(maxsize=1)
def get_strategy_evaluator() -> StrategyEvaluator:
    return StrategyEvaluator(get_settings(), get_indicator_service())


@lru_cache(maxsize=1)
def get_signal_engine() -> SignalEngine:
    settings: Settings = get_settings()
    return SignalEngine(
        settings=settings,
        market_data_client=get_market_data_client(),
        validator=get_validator(),
        indicator_service=get_indicator_service(),
        strategy_evaluator=get_strategy_evaluator(),
    )


@lru_cache(maxsize=1)
def get_backtest_simulator() -> BacktestSimulatorService:
    settings: Settings = get_settings()
    return BacktestSimulatorService(
        settings=settings,
        validator=get_validator(),
        strategy_evaluator=get_strategy_evaluator(),
        vectorized_preparer=VectorizedResearchPreparer(get_indicator_service(), get_strategy_evaluator()),
    )


@lru_cache(maxsize=1)
def get_walk_forward_simulator() -> WalkForwardSimulatorService:
    return WalkForwardSimulatorService(get_settings(), get_backtest_simulator())


def extract_bearer_token(request: Request) -> str | None:
    """Forwards optional Authorization bearer token without persisting or logging it."""
    header = request.headers.get("Authorization")
    if header and header.strip():
        return header.strip()
    alt = request.headers.get("X-Backend-Authorization")
    if alt and alt.strip():
        return alt.strip()
    return None


def extract_correlation_id(request: Request) -> str:
    return getattr(request.state, "correlation_id", "")
