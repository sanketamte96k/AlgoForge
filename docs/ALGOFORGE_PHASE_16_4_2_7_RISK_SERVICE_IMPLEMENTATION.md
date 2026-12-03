# AlgoForge — Phase 16.4.2.7: Central Risk Management Service Implementation

- **Phase**: `16.4.2.7` (Domain I — Central Risk Management Services)
- **Status**: Implemented & Verified (`APPROVED WITH CONDITIONS`)
- **Live `algoforge_dev` State**: Unmodified (`11` Flyway rows `V1`–`V11`; `0` risk/portfolio/RBAC/user rows; `algoforge_app` CRUD-only; Delta Exchange disabled).

---

## 1. Architecture & Components Implemented

| Component | Path | Responsibility |
| :--- | :--- | :--- |
| Risk DTOs | [RiskDtos.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/dto/RiskDtos.java) | Immutable `record` request/response contracts using boxed `Boolean` optional request flags (safe for Jackson 3 records), `@ValidUuid`, `@DecimalMin`/`@DecimalMax`, and zero surrogate DB PK exposure. |
| Initial Policy Constants | [DefaultSimulationRiskPolicy.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/DefaultSimulationRiskPolicy.java) | Authoritative simulation defaults (`0.5%`, `2%`, `3%`, `8%`, `30%`, `40%`, `60%`), non-mutating DB discrepancy detection, and `NOT_IMPLEMENTED` correlation capability notice. |
| Calculation & F-05 Helpers | [RiskCalculationSupport.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/RiskCalculationSupport.java) | `Asia/Kolkata` (`00:00:00 IST` / `18:30:00Z`) UTC boundary helpers, `BigDecimal` percentage arithmetic, BTC/ETH symbol classification, and `F-05` `127`-cap outbox retry guard. |
| Execution Control SPI | [EmergencyExecutionControlPort.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/EmergencyExecutionControlPort.java) | Explicit future execution integration contract for pending-entry cancellation requests and emergency position close requests. |
| Disabled Execution Adapter | [DisabledExecutionEmergencyControlAdapter.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/DisabledExecutionEmergencyControlAdapter.java) | Records future execution intent into `outbox_events` (`EMERGENCY_EXECUTION_CONTROL`) and reports exact pending/open counts without calling Delta Exchange or fabricating closures. |
| Metrics Aggregator | [PortfolioRiskMetricsCalculator.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/PortfolioRiskMetricsCalculator.java) | Computes ledger cash, IST `DailyNetPnl`, `portfolio_snapshots` peak-equity drawdown (avoiding realized/unrealized double counting), deduplicated paper/live exposure, and active reservations. |
| Central Risk Manager | [PortfolioRiskManager.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/PortfolioRiskManager.java) | Authoritative central pre-trade entry evaluator, atomic reservation issuer/releaser, IST reset handler, execution bypass gate (`assertDecisionPermitsEntry`), and risk state reader. |
| Configuration Service | [RiskConfigurationService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/RiskConfigurationService.java) | Loads DB configs, initializes paper simulation defaults cleanly, versions updates (`configVersion + 1`), blocks relaxation while emergency locks are active, and logs `ConfigurationChangeLogEntity`. |
| Emergency Stop Service | [EmergencyStopService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/EmergencyStopService.java) | Handles manual triggers (`KILL_SWITCH_TRIGGER`), `KILL_SWITCH_RESET`-only unlock with clearance/reconciliation confirmation, and bounded stop queries. |
| Risk Event Service | [RiskEventService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/RiskEventService.java) | Bounded reads of `risk_events` + `risk_violations` and `RISK_EVENT_ACKNOWLEDGE` workflows. |
| REST Controller & Security | [RiskController.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/web/risk/RiskController.java), [SecurityConfig.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/config/SecurityConfig.java) | Exposes `/api/v1/risk/**` with `RISK_READ` URL rule and per-method `@PreAuthorize` enforcement. |

---

## 2. Repository Extensions (Additive Only)

- [RiskConfigurationRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/RiskConfigurationRepository.java)
- [EmergencyStopEventRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/EmergencyStopEventRepository.java)
- [RiskEventRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/RiskEventRepository.java)
- [PortfolioSnapshotRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PortfolioSnapshotRepository.java)
- [OutboxEventRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/OutboxEventRepository.java)
- [PaperOrderRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PaperOrderRepository.java)
- [OrderRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/OrderRepository.java)
- [PaperPositionRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PaperPositionRepository.java)
- [PositionRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PositionRepository.java)
