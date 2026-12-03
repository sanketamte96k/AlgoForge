# ALGOFORGE — PHASE 16.4.2.1
## BACKEND SERVICE FOUNDATION SPECIFICATION

**Phase:** 16.4.2.1 (`Backend Service Foundation`)

**Stack:** Java `21` + Spring Boot `4.1.2` + MySQL `8.0.46` (`algoforge_dev`) + Flyway `V1`–`V11`

**Verdict:** **APPROVED** — Service foundation packages, exceptions, sanitized REST error advice, API DTO envelopes, Bean Validation constraints, explicit mapping utilities, and UTC JVM bootstrap implemented with `0` domain business logic added early and `86 / 86` offline tests passing.

---

## 1. Files Created & Modified

### 1.1 Main Source Files Created (`26` files) & Modified (`1` file)

| Category | File | Purpose |
|---|---|---|
| Service Packages (`10`) | [service/package-info.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/package-info.java) <br> `identity`, `strategy`, `research`, `portfolio`, `ledger`, `risk`, `execution`, `notification`, `audit` (`package-info.java` each) | Defines domain package boundaries under `com.algoforge.service.*`; zero domain business logic implemented in Phase `16.4.2.1`. |
| Exception Model (`6`) | [AlgoForgeServiceException.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/exception/AlgoForgeServiceException.java) <br> [ResourceNotFoundException.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/exception/ResourceNotFoundException.java) <br> [BusinessRuleViolationException.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/exception/BusinessRuleViolationException.java) <br> [DuplicateResourceException.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/exception/DuplicateResourceException.java) <br> [UnauthorizedOperationException.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/exception/UnauthorizedOperationException.java) <br> [ConflictException.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/exception/ConflictException.java) | Centralized domain service exception hierarchy mapping cleanly to HTTP status codes and safe machine-readable error codes. |
| API Response & Advice (`4`) | [ApiResponse.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/api/ApiResponse.java) <br> [PagedData.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/api/PagedData.java) <br> [ApiErrorResponse.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/api/ApiErrorResponse.java) <br> [GlobalExceptionHandler.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/api/GlobalExceptionHandler.java) | Reusable DTO-only API success, pagination, validation, and sanitized error response structures + centralized `@RestControllerAdvice`. |
| Bean Validation (`6`) | [ValidUuid.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/validation/ValidUuid.java) & [UuidConstraintValidator.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/validation/UuidConstraintValidator.java) <br> [ValidEnum.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/validation/ValidEnum.java) & [EnumConstraintValidator.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/validation/EnumConstraintValidator.java) <br> [PositiveFinancialAmount.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/validation/PositiveFinancialAmount.java) & [PositiveFinancialAmountValidator.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/validation/PositiveFinancialAmountValidator.java) | Custom Jakarta Bean Validation constraints for UUIDs, enum constants, and strictly positive `BigDecimal` financial values. |
| Mapping Support (`1`) | [MappingSupport.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/mapping/MappingSupport.java) | Explicit entity/DTO conversion helpers preserving `BigDecimal` scale, UUIDv7, UTC `Instant`, enum names, and lazy-proxy safety. |
| UTC Configuration (`2`) | [UtcTimezoneConfig.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/config/UtcTimezoneConfig.java) *(Created)* <br> [AlgoForgeApplication.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/AlgoForgeApplication.java) *(Modified)* | Resolves `OBS-01`: forces JVM default timezone to `UTC` before persistence startup and exposes a `Clock.systemUTC()` Spring bean. |

### 1.2 Test Files Created (`5` files, `15` automated tests)
- [ApiExceptionAndResponseContractTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/ApiExceptionAndResponseContractTest.java) (`4` tests)
- [BeanValidationConventionsTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/BeanValidationConventionsTest.java) (`3` tests)
- [DtoEntitySeparationConventionTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/DtoEntitySeparationConventionTest.java) (`4` tests)
- [TransactionConventionTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/TransactionConventionTest.java) (`3` tests)
- [UtcTimezoneConfigurationTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/UtcTimezoneConfigurationTest.java) (`1` test)

---

## 2. Service Package Architecture

```
com.algoforge.service
├── identity      (auth, users, RBAC roles/permissions, 2FA, sessions, refresh tokens)
├── strategy      (strategies, immutable strategy_versions, parameters, deployments)
├── research      (historical candles/jobs, experiments, backtests, walk-forward validation)
├── portfolio     (portfolios, balances, allocations, snapshots, daily/monthly P&L)
├── ledger        (append-only portfolio_transactions, trade_transactions, paper_transactions)
├── risk          (risk profiles/configs, pre-trade limits, exposure/margin, emergency stop)
├── execution     (signals, paper orders/positions, live execution/reconciliation in 17+)
├── notification  (templates, preferences, notifications, delivery attempts)
└── audit         (append-only audit_logs, security/system events, outbox publisher prep)
```

---

## 3. Validation, Mapping & UTC Conventions

### 3.1 Bean Validation Conventions
- **Required fields:** Standard Jakarta `@NotNull` / `@NotBlank` / `@NotEmpty`.
- **String limits & numeric bounds:** Standard `@Size(min, max)`, `@Min`, `@Max`, `@DecimalMin`, `@DecimalMax`, `@Digits(integer, fraction)`. No arbitrary domain caps are hardcoded in the foundation layer.
- **UUID validation:** `@ValidUuid` enforces canonical 36-character RFC 4122/9562 UUID formatting on non-null `String` inputs.
- **Enum validation:** `@ValidEnum(enumClass = ..., ignoreCase = ...)` validates string inputs against canonical enum constant names without fragile ordinal coupling.
- **Positive financial amounts:** `@PositiveFinancialAmount` checks `value.signum() > 0` on `BigDecimal` values while leaving `@NotNull` to govern nullability cleanly.

### 3.2 Explicit Mapping & DTO/Entity Separation Conventions
- **No external reflection mapping framework** (`MapStruct`/`ModelMapper` omitted by design). All future service/API mappers must perform explicit constructor/record mapping using [MappingSupport.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/mapping/MappingSupport.java).
- **Entity Isolation Guards:** Both [ApiResponse.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/api/ApiResponse.java) and [PagedData.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/api/PagedData.java) inspect payloads at runtime and throw `IllegalArgumentException` if a JPA `@Entity` object is passed directly without DTO mapping.
- **Lazy Proxy Boundaries:** `MappingSupport.requireInitialized` and `MappingSupport.mapIfInitialized` invoke `Hibernate.isInitialized(...)` to fail loudly instead of accidentally firing N+1 lazy queries or `LazyInitializationException` across `spring.jpa.open-in-view=false`.
- **Precision, Identifiers, Time & Enums:** `BigDecimal` scale enforcement (`requireScaleAtMost` / `normalizeScale` without `double`/`float`), RFC 9562 `UUID` conversion (`UuidV7Generator`), `Instant` UTC timestamps, and `Enum.name()`.

### 3.3 UTC Configuration (`OBS-01` Resolved)
- [AlgoForgeApplication.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/AlgoForgeApplication.java) executes `TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.UTC))` in a static initializer and before `SpringApplication.run(...)`.
- [UtcTimezoneConfig.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/config/UtcTimezoneConfig.java) enforces UTC in `@PostConstruct` for all Spring test/boot contexts and exposes `@Bean Clock utcClock()` (`Clock.systemUTC()`).
- **Preserved IST Accounting Boundary:** `RiskConfigurationEntity.tradingDayTimezone = "Asia/Kolkata"` and `dailyCutoffLocalTime = LocalTime.MIDNIGHT` (`00:00:00`), `daily_pnl` / `paper_daily_pnl` schema, and `V6` constraint `chk_rc_ist_cutoff` remain completely unchanged.

---

## 4. Invariant Verification

- `V1`–`V11` Flyway SQL scripts: **Unchanged** (`0` edits).
- Live `algoforge_dev` schema & triggers: **Unchanged** (`94` app tables, `24` `algoforge_migrator`-owned triggers, `0` user/strategy/ledger/order/audit/outbox rows).
- Credentials & privileges: `.env`, `application.yml`, `.env.example`, and MySQL grants **Unchanged**.
- Exchange integration: `algoforge.exchange.delta-india.enabled=false` **Verified** (`ConfigBindingTest`).
- Frontend & Python codebases: **Untouched**.
