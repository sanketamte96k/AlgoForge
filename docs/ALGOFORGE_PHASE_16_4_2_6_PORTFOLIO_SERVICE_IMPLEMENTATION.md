# AlgoForge — Phase 16.4.2.6: Portfolio & Account Management Service Implementation

- **Phase**: `16.4.2.6` (Domain H — Portfolio & Account Management Services)
- **Status**: Implemented & Verified (`APPROVED WITH CONDITIONS`)
- **Live `algoforge_dev` State**: Strictly unmodified (`11` Flyway rows `V1`–`V11`; zero seed/portfolio rows; `algoforge_app` CRUD-only; Delta Exchange disabled).

---

## 1. Architecture Summary

Phase `16.4.2.6` implements the Domain H portfolio and account-management backend service layer on top of the Phase `16.4.1.x` persistence foundation and Phase `16.4.2.1`–`16.4.2.5` service conventions.

### 1.1 Implemented Production Components

| Component | Path | Responsibility |
| :--- | :--- | :--- |
| DTO Contracts | [PortfolioDtos.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/portfolio/dto/PortfolioDtos.java) | Immutable Java `record` request/response contracts with Jakarta validation (`@ValidUuid`, `@DecimalMin`/`@DecimalMax`, alphanumeric currency validation, no database surrogate IDs exposed). |
| Shared Support | [PortfolioAccountingSupport.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/portfolio/PortfolioAccountingSupport.java) | Strict `PAPER`/`LIVE` scope checks, reference-type scope guards, `BigDecimal` scale enforcement (`8` money / `4` weights), bounded ledger streaming (`Slice` batch `200`), and `Asia/Kolkata` (`00:00:00 IST` / `18:30:00Z`) boundary helpers. |
| Account Service | [PortfolioAccountService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/portfolio/PortfolioAccountService.java) | Portfolio creation (`PAPER` and `LIVE` with owned `ExchangeAccountEntity`), bounded listing, metadata update, `activate`/`disable` (`isActive`), and destructive delete guard (`IMMUTABLE_FINANCIAL_HISTORY` / `PORTFOLIO_DESTRUCTIVE_DELETE_FORBIDDEN`). |
| Ledger Service | [PortfolioLedgerService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/portfolio/PortfolioLedgerService.java) | Append-only ledger posting, idempotency verification, Option A `CORRECTION_REVERSAL` compensating entries (`LEDGER_REVERSAL`), `PESSIMISTIC_WRITE` row locking (`portfolio -> balance -> tx`), and atomic `F-04` `last_reconciled_tx_id` maintenance. |
| Allocation Service | [PortfolioAllocationService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/portfolio/PortfolioAllocationService.java) | Upsert and bounded listing of `asset_allocations` enforcing supported instruments, total weight `<= 100.0000%`, and allocated capital `<= totalEquityCurrency`. |
| Position & Exposure Service | [PortfolioPositionService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/portfolio/PortfolioPositionService.java) | Strict separation between `paper_positions` (`PAPER` scope) and `positions` (`LIVE` scope), bounded paginated read views, and aggregate exposure/advisory summaries. |
| Daily P&L Service | [DailyPnlService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/portfolio/DailyPnlService.java) | Phase `16.2` `00:00:00 Asia/Kolkata` (`18:30:00Z` UTC prior day) daily P&L computation (`RealizedGross + (UE_EOD - UE_SOD) - PostedTradingFees + PostedFundingSigned`), excluding `DEPOSIT`/`WITHDRAWAL`. |
| Reconciliation Service | [PortfolioReconciliationService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/portfolio/PortfolioReconciliationService.java) | Non-mutating comparison of cached `portfolio_balances` and `last_reconciled_tx_id` against streamed `portfolio_transactions`, emitting structured discrepancy reports and audit logs without rewriting balances. |
| REST Controller | [PortfolioController.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/web/portfolio/PortfolioController.java) | Thin HTTP layer under `/api/v1/portfolios` using `ApiResponse`, bounded pagination (`max 100`), `@PreAuthorize`, and `@ValidUuid` path validation. |
| Security Filter | [SecurityConfig.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/config/SecurityConfig.java) | Enforces `.requestMatchers(HttpMethod.GET, "/api/v1/portfolios/**").hasAuthority("PORTFOLIO_READ")` plus per-endpoint `@PreAuthorize`. |

### 1.2 Additive Repository Extensions

Six existing repository interfaces were extended additively without altering existing contracts:
- [PortfolioRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PortfolioRepository.java) (`findByIdForUpdate`, `findByExternalUuidForUpdate`, duplicate check, bounded user/scope queries)
- [PortfolioTransactionRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PortfolioTransactionRepository.java) (`existsByPortfolio_Id`, sequential `Slice` streaming by `id > afterId`, IST window streaming, top prior transaction query)
- [AssetAllocationRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/AssetAllocationRepository.java) (`findByPortfolioIdForUpdateOrderByIdAsc`, bounded pageable query)
- [PositionRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PositionRepository.java) (bounded `findByPortfolio_IdOrderByOpenedAtUtcDescIdDesc`)
- [PaperPositionRepository.java](file:///c:/Study Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PaperPositionRepository.java) (bounded `findByPortfolio_IdOrderByOpenedAtUtcDescIdDesc` & status filter)
- [UnrealizedPnlSnapshotRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/UnrealizedPnlSnapshotRepository.java) (`findByPortfolio_IdAndSettlementCurrencyAndCapturedAtUtcLessThanEqualOrderByCapturedAtUtcDescIdDesc`)

---

## 2. Explicit Schema Boundaries & Design Honesty

1. **Two-State Lifecycle (`is_active`)**: Per [V6__portfolio_accounts_and_risk_config.sql](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/db/migration/V6__portfolio_accounts_and_risk_config.sql), `portfolios` has `is_active BOOLEAN NOT NULL DEFAULT TRUE` (no 3-state `PAUSED` enum column). Pausing/disabling maps cleanly to `isActive = false` via `POST /api/v1/portfolios/{uuid}/disable` and reactivation via `/activate`.
2. **Non-Destructive Account Governance**: `DELETE /api/v1/portfolios/{uuid}` rejects destructive deletion with `422 IMMUTABLE_FINANCIAL_HISTORY` when ledger transactions exist and `422 PORTFOLIO_DESTRUCTIVE_DELETE_FORBIDDEN` even when empty, directing callers to `disable` instead so financial/audit foreign-key lineage stays intact.
3. **Portfolio-Level Margin Transfers (`MARGIN_LOCK` / `MARGIN_RELEASE`)**: Because `V6` `portfolio_transactions` tracks margin transfers at `(portfolio_id, settlement_currency)` granularity rather than a dedicated per-position margin column, API balance/exposure responses expose `marginAccuracyNote` transparently (`"MARGIN_TRANSFERS_ARE_UNKEYED_IN_SCHEMA_BY_DESIGN"`, `"SIMULATED_PAPER_EXPOSURE"`, `"ESTIMATED_LOCAL_NOT_EXCHANGE_VERIFIED"`).
4. **Delta Exchange Remain Disabled**: `algoforge.exchange.delta-india.enabled` remains `false`; `LIVE` portfolio creation/reads execute purely against local MySQL persistence without any exchange network calls.
