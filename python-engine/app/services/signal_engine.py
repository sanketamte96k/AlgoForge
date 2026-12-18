"""Top-level orchestration service for indicator calculation and strategy signal evaluation."""

from __future__ import annotations

import uuid
from datetime import datetime, timezone
from typing import Literal

from app.config import Settings
from app.schemas.market_data import (
    ApprovedInstrument,
    RawCandleInput,
    TickerSnapshot,
    resolve_approved_instrument,
    to_canonical_symbol,
)
from app.schemas.signals import (
    EvaluateSignalRequest,
    IndicatorCalculationResponse,
    IndicatorSeriesRequest,
    SignalEvaluationResponse,
)
from app.services.exceptions import InvalidRequestDataError
from app.services.indicator_service import IndicatorService
from app.services.market_data_client import JavaMarketDataClient
from app.services.market_data_validator import MarketDataQualityValidator
from app.services.strategy_evaluator import StrategyEvaluator


class SignalEngine:
    """Coordinates market-data acquisition (inline or Java API), validation, and evaluation."""

    def __init__(
        self,
        settings: Settings,
        market_data_client: JavaMarketDataClient,
        validator: MarketDataQualityValidator,
        indicator_service: IndicatorService,
        strategy_evaluator: StrategyEvaluator,
    ) -> None:
        self._settings = settings
        self._market_data_client = market_data_client
        self._validator = validator
        self._indicator_service = indicator_service
        self._strategy_evaluator = strategy_evaluator

    async def compute_indicators(
        self,
        request: IndicatorSeriesRequest,
        *,
        bearer_token: str | None = None,
        request_correlation_id: str | None = None,
    ) -> IndicatorCalculationResponse:
        correlation_id = request.correlationId or request_correlation_id or str(uuid.uuid4())
        instrument = self._resolve_instrument(request.instrument)
        eval_utc = (request.evaluationTimestampUtc or datetime.now(timezone.utc)).astimezone(timezone.utc)

        data_source, raw_candles, ticker = await self._load_market_data(
            mode=request.dataSourceMode,
            inline_candles=request.candles,
            inline_ticker=request.ticker,
            instrument=instrument,
            timeframe=request.timeframe,
            from_utc=request.fromUtc,
            to_utc=request.toUtc,
            limit=request.limit,
            correlation_id=correlation_id,
            bearer_token=bearer_token,
        )

        validation = self._validator.validate(
            instrument=instrument,
            timeframe=request.timeframe,
            raw_candles=raw_candles,
            data_source=data_source,
            ticker=ticker,
            allow_incomplete_candles=request.allowIncompleteLatest,
            enforce_freshness=request.enforceFreshness,
            evaluation_timestamp_utc=eval_utc,
            max_staleness_seconds=request.maxStalenessSeconds,
        )

        if not validation.is_valid_for_evaluation:
            raise InvalidRequestDataError(
                code=f"MARKET_DATA_{validation.quality.status.value}",
                message="; ".join(validation.quality.issues) or "Market data failed validation.",
                status_code=422,
            )

        bundle = self._indicator_service.calculate(validation.candles, request.indicators)
        latest = validation.candles[-1]
        return IndicatorCalculationResponse(
            correlationId=correlation_id,
            instrument=instrument,
            canonicalSymbol=to_canonical_symbol(instrument),
            timeframe=request.timeframe,
            evaluatedAtUtc=eval_utc,
            sourceCandleOpenTimeUtc=latest.openTimeUtc,
            sourceCandleCloseTimeUtc=latest.closeTimeUtc,
            values=bundle.latest_values,
            warmUpSatisfied=bundle.warm_up_satisfied,
            dataQuality=validation.quality,
            engineVersion=self._settings.engine_version,
        )

    async def evaluate_signal(
        self,
        request: EvaluateSignalRequest,
        *,
        bearer_token: str | None = None,
        request_correlation_id: str | None = None,
    ) -> SignalEvaluationResponse:
        correlation_id = request.correlationId or request_correlation_id or str(uuid.uuid4())
        instrument = self._resolve_instrument(request.instrument)
        eval_utc = (request.evaluationTimestampUtc or datetime.now(timezone.utc)).astimezone(timezone.utc)

        data_source, raw_candles, ticker = await self._load_market_data(
            mode=request.dataSourceMode,
            inline_candles=request.candles,
            inline_ticker=request.ticker,
            instrument=instrument,
            timeframe=request.timeframe,
            from_utc=request.fromUtc,
            to_utc=request.toUtc,
            limit=request.limit,
            correlation_id=correlation_id,
            bearer_token=bearer_token,
        )

        validation = self._validator.validate(
            instrument=instrument,
            timeframe=request.timeframe,
            raw_candles=raw_candles,
            data_source=data_source,
            ticker=ticker,
            allow_incomplete_candles=request.strategy.allowIncompleteCandles,
            enforce_freshness=request.enforceFreshness,
            evaluation_timestamp_utc=eval_utc,
            max_staleness_seconds=request.maxStalenessSeconds,
        )

        return self._strategy_evaluator.evaluate(
            correlation_id=correlation_id,
            instrument=instrument,
            timeframe=request.timeframe,
            strategy=request.strategy,
            candles=validation.candles,
            quality=validation.quality,
            evaluated_at_utc=eval_utc,
        )

    async def _load_market_data(
        self,
        *,
        mode: Literal["INLINE", "JAVA_API"] | None,
        inline_candles: list[RawCandleInput] | None,
        inline_ticker: TickerSnapshot | None,
        instrument: ApprovedInstrument,
        timeframe,
        from_utc: datetime | None,
        to_utc: datetime | None,
        limit: int,
        correlation_id: str,
        bearer_token: str | None,
    ) -> tuple[Literal["INLINE", "JAVA_API"], list[RawCandleInput], TickerSnapshot | None]:
        resolved_mode: Literal["INLINE", "JAVA_API"]
        if mode is not None:
            resolved_mode = mode
        else:
            resolved_mode = "INLINE" if inline_candles is not None else "JAVA_API"

        if resolved_mode == "INLINE":
            if inline_candles is None:
                raise InvalidRequestDataError(
                    "INLINE_CANDLES_MISSING",
                    "candles array is required when dataSourceMode='INLINE'.",
                    status_code=422,
                )
            return "INLINE", inline_candles, inline_ticker

        if from_utc is not None and to_utc is not None and from_utc >= to_utc:
            raise InvalidRequestDataError(
                "INVALID_TIME_RANGE",
                "fromUtc must be strictly before toUtc.",
                status_code=422,
            )

        candles = await self._market_data_client.fetch_historical_candles(
            instrument,
            timeframe,
            from_utc=from_utc,
            to_utc=to_utc,
            limit=limit,
            correlation_id=correlation_id,
            bearer_token=bearer_token,
        )
        ticker = inline_ticker
        if ticker is None:
            ticker = await self._market_data_client.fetch_ticker(
                instrument,
                correlation_id=correlation_id,
                bearer_token=bearer_token,
            )
        return "JAVA_API", candles, ticker

    @staticmethod
    def _resolve_instrument(raw_symbol: str) -> ApprovedInstrument:
        try:
            return resolve_approved_instrument(raw_symbol)
        except ValueError as exc:
            raise InvalidRequestDataError("UNSUPPORTED_INSTRUMENT", str(exc), status_code=422) from exc
