# ALGOFORGE — PHASE 16.4.2.1
## API RESPONSE & CENTRALIZED ERROR CONTRACT

**Advice Bean:** [GlobalExceptionHandler.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/api/GlobalExceptionHandler.java) (`@RestControllerAdvice`)

**Envelopes:** [ApiResponse.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/api/ApiResponse.java), [PagedData.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/api/PagedData.java), [ApiErrorResponse.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/api/ApiErrorResponse.java)

---

## 1. Standard Success & Pagination Envelopes

### 1.1 Single Resource / Scalar Success (`ApiResponse<T>`)
```json
{
  "success": true,
  "data": { ... },
  "meta": {
    "timestampUtc": "2026-12-03T04:50:12Z",
    "correlationId": "req-123"
  }
}
```

### 1.2 Paginated Success (`ApiResponse<PagedData<T>>`)
Supports both `PagedData.fromPage(Page<E>, mapper)` (when UI totals are needed) and `PagedData.fromSlice(Slice<E>, mapper)` (for keyset/cursor feeds; `totalElements` and `totalPages` omitted via `@JsonInclude(NON_NULL)`):
```json
{
  "success": true,
  "data": {
    "items": [ ... ],
    "page": 0,
    "size": 20,
    "hasNext": true,
    "totalElements": 140,
    "totalPages": 7
  },
  "meta": {
    "timestampUtc": "2026-12-03T04:50:12Z"
  }
}
```
Both `ApiResponse` and `PagedData` throw `IllegalArgumentException` if constructed directly with a `@Entity`-annotated object.

---

## 2. Standard Error Envelope (`ApiErrorResponse`)

```json
{
  "success": false,
  "code": "VALIDATION_FAILED",
  "message": "Request validation failed.",
  "status": 400,
  "path": "/api/v1/...",
  "timestampUtc": "2026-12-03T04:50:12Z",
  "correlationId": "req-400",
  "fieldErrors": [
    {
      "field": "amount",
      "code": "PositiveFinancialAmount",
      "message": "must be strictly greater than zero"
    }
  ]
}
```
*(When no field-level validation errors exist, `fieldErrors` is omitted automatically via `@JsonInclude(NON_EMPTY)`.)*

---

## 3. Centralized Exception-to-HTTP Mapping Matrix

| Exception Class / Group | HTTP Status | Standard `code` | Returned `message` Policy |
|---|---:|---|---|
| `ResourceNotFoundException` | `404 Not Found` | `RESOURCE_NOT_FOUND` *(or custom safe code)* | Safe caller-facing domain message |
| `BusinessRuleViolationException` | `422 Unprocessable Content` | `BUSINESS_RULE_VIOLATION` *(or custom safe code)* | Safe caller-facing domain invariant message |
| `DuplicateResourceException` | `409 Conflict` | `DUPLICATE_RESOURCE` *(or custom safe code)* | Safe duplicate identifier / idempotency message |
| `UnauthorizedOperationException` | `403 Forbidden` | `UNAUTHORIZED_OPERATION` *(or custom safe code)* | Safe ownership / role authorization message |
| `ConflictException` | `409 Conflict` | `CONFLICT` *(or custom safe code)* | Safe state-transition / concurrency message |
| `MethodArgumentNotValidException` / `ConstraintViolationException` / `HandlerMethodValidationException` | `400 Bad Request` | `VALIDATION_FAILED` | Generic summary + deterministically sorted `fieldErrors` (`field`, `code`, `message`; rejected sensitive input values omitted) |
| `HttpMessageNotReadableException` / `MethodArgumentTypeMismatchException` / `MissingServletRequestParameterException` | `400 Bad Request` | `MALFORMED_REQUEST` | `"Request body or parameter format is invalid."` |
| `HttpRequestMethodNotSupportedException` | `405 Method Not Allowed` | `METHOD_NOT_ALLOWED` | `"HTTP method is not supported for this endpoint."` |
| `NoResourceFoundException` | `404 Not Found` | `ENDPOINT_NOT_FOUND` | `"Requested endpoint was not found."` |
| `OptimisticLockingFailureException` / `PessimisticLockingFailureException` | `409 Conflict` | `CONCURRENCY_CONFLICT` | `"Resource state changed concurrently or is temporarily locked; please retry."` |
| `DataIntegrityViolationException` | `409 Conflict` | `DATA_INTEGRITY_CONFLICT` | `"Operation violates a persistence uniqueness or integrity rule."` |
| `AccessDeniedException` | `403 Forbidden` | `ACCESS_DENIED` | `"You do not have permission to perform this operation."` |
| `AuthenticationException` | `401 Unauthorized` | `AUTHENTICATION_REQUIRED` | `"Authentication is required to access this resource."` |
| Fallback `Exception` *(500)* | `500 Internal Server Error` | `INTERNAL_ERROR` | `"An unexpected internal error occurred."` |

---

## 4. Security & Anti-Leakage Guarantees

1. **Zero Internal Exception Leakage:** Database exceptions (`OptimisticLockingFailureException`, `PessimisticLockingFailureException`, `DataIntegrityViolationException`), malformed JSON parser exceptions, and unhandled runtime exceptions NEVER echo `ex.getMessage()`, SQL fragments, MySQL table/constraint names, JDBC URLs, file paths, passwords, or stack traces in JSON responses.
2. **Correlation ID Sanitization:** `MDC.get("correlationId")` or HTTP header `X-Correlation-Id` is accepted **only** if it strictly matches `^[A-Za-z0-9._-]{1,64}$`, blocking CRLF log/header injection attempts.
3. **Spring 7 Clean Compilation:** Zero deprecated Spring exception types or methods used (`HttpStatus.UNPROCESSABLE_CONTENT`, `PessimisticLockingFailureException`, `HandlerMethodValidationException.getValueResults()`).
