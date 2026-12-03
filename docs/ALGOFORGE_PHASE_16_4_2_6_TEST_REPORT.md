# AlgoForge — Phase 16.4.2.6: Verification & Test Report

- **Execution Environment**: Isolated disposable local MySQL `8.0.46` (`mysqld --no-defaults` on ephemeral localhost port, `algoforge_migrator` running Flyway `V1`–`V12`, `algoforge_app` restricted to `SELECT, INSERT, UPDATE, DELETE`, Delta Exchange disabled).
- **Java / Build**: Java `21.0.7`, Spring Boot `4.1.2`, Maven `3.10.1` (`-o` offline mode).

---

## 1. Phase `16.4.2.6` New Test Suites

1. [PortfolioAccountingSupportUnitTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/service/portfolio/PortfolioAccountingSupportUnitTest.java) — `5` unit tests (`0` failures, `0` errors, `0` skipped):
   - Exact `Asia/Kolkata` (`00:00:00 IST` / `18:30:00Z` prior UTC day) window bounds and `86400s` duration.
   - `BigDecimal` scale enforcement (`8` money decimals, `4` allocation weight decimals; rejects over-scale inputs).
   - `counts_toward_trading_pnl` classification for regular entries and `CORRECTION_REVERSAL` entries.
   - Cross-scope reference rejection (`PAPER_POSITION` rejected on `LIVE`; `ORDER` rejected on `PAPER`) and incomplete reference pair rejection.
   - Currency normalization and malformed currency rejection.
2. [PortfolioServiceIntegrationTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/PortfolioServiceIntegrationTest.java) — End-to-end integration test (`1` comprehensive test covering all `25` required Phase `16.4.2.6` scenarios; `0` failures, `0` errors, `0` skipped):
   - `#1`–`#5`: `PAPER` & `LIVE` portfolio creation, `DUPLICATE_PORTFOLIO` (`409`), owned `ExchangeAccountEntity` enforcement (`EXCHANGE_ACCOUNT_REQUIRED_FOR_LIVE`, `EXCHANGE_ACCOUNT_OWNERSHIP_REQUIRED`), UUIDv7 external IDs with numeric surrogate IDs hidden, ownership checks (`PORTFOLIO_ACCESS_DENIED`), bounded pagination (`size <= 100`), metadata edits, `activate`/`disable`, and destructive delete blocks (`PORTFOLIO_DESTRUCTIVE_DELETE_FORBIDDEN` / `IMMUTABLE_FINANCIAL_HISTORY`).
   - `#6`–`#7`: Strict `PAPER`/`LIVE` isolation (`CROSS_SCOPE_MUTATION_FORBIDDEN`, `CROSS_SCOPE_REFERENCE_FORBIDDEN`), default `OPERATOR` and default `ADMIN` blocked on `LIVE` ledger without `LIVE_EXECUTION_CONTROL`, Delta Exchange verified disabled (`false`).
   - `#8`–`#11`: Ledger-derived balances/margin/available/equity/cumulative P&L, `0.00000000` fee acceptance vs zero-deposit rejection, insufficient available balance & negative margin rejection, and allocation weight `<= 100.0000%` + `ALLOCATED_CAPITAL_EXCEEDS_EQUITY` checks.
   - `#12`–`#17`: V11 trigger blocking direct SQL `UPDATE` and `DELETE` on `portfolio_transactions` (`SQLSTATE 45000`), Option A `CORRECTION_REVERSAL` (`ADMIN` allowed, `OPERATOR` `403`, `CHAINED_REVERSAL_FORBIDDEN`, `DUPLICATE_REVERSAL` `409`), `6`-thread concurrent `DEPOSIT` serialization (`PESSIMISTIC_WRITE`), and atomic `F-04` `last_reconciled_tx_id` match after posting and reversal.
   - `#18`–`#20`: Phase `16.2` `DailyNetPnl` exact calculation on `2026-06-10 IST` (`18:30:00Z` boundary filtering `2026-06-09T18:29:59Z` out and `2026-06-09T18:30:00Z` in), deduplicated SOD/EOD `unrealized_pnl_snapshots` delta (`750.00`), posted fee & funding signs (`-15.00` fee, `+5.50` funding -> `940.50`), and `5000.00` deposit excluded into `netCapitalFlowsExcluded`.
   - `#21`–`#25`: Separate `paper_positions` vs `positions` read-side exposure (`SIMULATED_PAPER_EXPOSURE` vs `91500.0` PAPER and `5900.0` / `-5900.0` LIVE), non-mutating reconciliation (`balanced=true` then SQL injection discrepancy `cashDiscrepancy=123.45` with zero silent rewrite), full V12 RBAC matrix verification (`VIEWER`, `OPERATOR`, `RISK_OFFICER`, `ADMIN`), and sanitized audit trail verification with zero secret/token exposure.

---

## 2. Full Offline Maven Regression Suite

Executed after all Phase `16.4.2.6` source and test edits:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21'
mvn.cmd -f backend\pom.xml -o "-Daether.syncContext.named.factory=rwlock-local" test
```

- **Total Suites Executed**: `41` (`backend/target/surefire-reports/*.xml`)
- **Tests Run**: `106`
- **Failures**: `0`
- **Errors**: `0`
- **Skipped**: `0`
- **Build Status**: `BUILD SUCCESS` (`04:53 min`)

---

## 3. Live `algoforge_dev` Non-Mutation Verification

Verified read-only via `mysql --login-path=algoforge_admin` (`root@localhost`):
- `flyway_schema_history`: `11` rows (`V1`–`V11` only; `V12` not applied to live DB).
- Live row counts (`portfolios`, `portfolio_balances`, `portfolio_transactions`, `asset_allocations`, `roles`, `permissions`, `users`): all `0`.
- Runtime grants for `algoforge_app@127.0.0.1` and `algoforge_app@localhost`: strictly `SELECT, INSERT, UPDATE, DELETE` on `algoforge_dev.*`.
- Protected files (`V1`–`V11`, `.env`, `frontend/`, `python/`): untouched; zero lingering `mysqld`/`java` test processes or temporary directories remain.
