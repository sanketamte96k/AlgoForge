package com.algoforge.common.api;

import com.algoforge.common.api.ApiErrorResponse.ApiFieldError;
import com.algoforge.common.exception.AlgoForgeServiceException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserSessionEntity;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserSessionRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Centralized REST exception advice producing consistent, sanitized {@link ApiErrorResponse}
 * payloads without exposing SQL statements, stack traces, credentials, or internal file paths.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final Pattern SAFE_CORRELATION_ID = Pattern.compile("^[A-Za-z0-9._-]{1,64}$");

    private final SecurityAuditService securityAuditService;
    private final UserRepository userRepository;
    private final UserSessionRepository userSessionRepository;

    public GlobalExceptionHandler() {
        this.securityAuditService = null;
        this.userRepository = null;
        this.userSessionRepository = null;
    }

    @Autowired
    public GlobalExceptionHandler(
        ObjectProvider<SecurityAuditService> securityAuditServiceProvider,
        ObjectProvider<UserRepository> userRepositoryProvider,
        ObjectProvider<UserSessionRepository> userSessionRepositoryProvider
    ) {
        this.securityAuditService = securityAuditServiceProvider.getIfAvailable();
        this.userRepository = userRepositoryProvider.getIfAvailable();
        this.userSessionRepository = userSessionRepositoryProvider.getIfAvailable();
    }

    @ExceptionHandler(AlgoForgeServiceException.class)
    public ResponseEntity<ApiErrorResponse> handleServiceException(
        AlgoForgeServiceException ex,
        HttpServletRequest request
    ) {
        if (ex instanceof UnauthorizedOperationException) {
            recordDeniedOperationAudit("PRIVILEGED_OPERATION_DENIED", ex.getErrorCode(), request);
        }
        return buildError(ex.getStatus(), ex.getErrorCode(), ex.getMessage(), request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleMethodArgumentNotValid(
        MethodArgumentNotValidException ex,
        HttpServletRequest request
    ) {
        List<ApiFieldError> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
            .map(GlobalExceptionHandler::toFieldError)
            .sorted(Comparator.comparing(ApiFieldError::field).thenComparing(ApiFieldError::code))
            .toList();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
            ApiErrorResponse.validationFailed(
                "Request validation failed.",
                HttpStatus.BAD_REQUEST.value(),
                safeRequestPath(request),
                resolveCorrelationId(request),
                fieldErrors
            )
        );
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleConstraintViolation(
        ConstraintViolationException ex,
        HttpServletRequest request
    ) {
        List<ApiFieldError> fieldErrors = ex.getConstraintViolations().stream()
            .map(v -> new ApiFieldError(
                leafProperty(v.getPropertyPath().toString()),
                v.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName(),
                v.getMessage()
            ))
            .sorted(Comparator.comparing(ApiFieldError::field).thenComparing(ApiFieldError::code))
            .toList();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
            ApiErrorResponse.validationFailed(
                "Request constraint validation failed.",
                HttpStatus.BAD_REQUEST.value(),
                safeRequestPath(request),
                resolveCorrelationId(request),
                fieldErrors
            )
        );
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiErrorResponse> handleHandlerMethodValidation(
        HandlerMethodValidationException ex,
        HttpServletRequest request
    ) {
        List<ApiFieldError> fieldErrors = ex.getValueResults().stream()
            .flatMap(result -> result.getResolvableErrors().stream()
                .map(err -> new ApiFieldError(
                    safeParameterName(result.getMethodParameter().getParameterName()),
                    "ValidationError",
                    err.getDefaultMessage() == null ? "Invalid parameter value." : err.getDefaultMessage()
                )))
            .sorted(Comparator.comparing(ApiFieldError::field).thenComparing(ApiFieldError::message))
            .toList();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(
            ApiErrorResponse.validationFailed(
                "Request parameter validation failed.",
                HttpStatus.BAD_REQUEST.value(),
                safeRequestPath(request),
                resolveCorrelationId(request),
                fieldErrors
            )
        );
    }

    @ExceptionHandler({
        HttpMessageNotReadableException.class,
        MethodArgumentTypeMismatchException.class,
        MissingServletRequestParameterException.class
    })
    public ResponseEntity<ApiErrorResponse> handleMalformedRequest(
        Exception ex,
        HttpServletRequest request
    ) {
        return buildError(
            HttpStatus.BAD_REQUEST,
            "MALFORMED_REQUEST",
            "Request body or parameter format is invalid.",
            request
        );
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiErrorResponse> handleMethodNotSupported(
        HttpRequestMethodNotSupportedException ex,
        HttpServletRequest request
    ) {
        return buildError(
            HttpStatus.METHOD_NOT_ALLOWED,
            "METHOD_NOT_ALLOWED",
            "HTTP method is not supported for this endpoint.",
            request
        );
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNoResourceFound(
        NoResourceFoundException ex,
        HttpServletRequest request
    ) {
        return buildError(
            HttpStatus.NOT_FOUND,
            "ENDPOINT_NOT_FOUND",
            "Requested endpoint was not found.",
            request
        );
    }

    @ExceptionHandler({
        OptimisticLockingFailureException.class,
        PessimisticLockingFailureException.class
    })
    public ResponseEntity<ApiErrorResponse> handleConcurrencyConflict(
        Exception ex,
        HttpServletRequest request
    ) {
        log.warn("Persistence locking conflict on {} [correlationId={}]: {}",
            safeRequestPath(request), resolveCorrelationId(request), ex.getClass().getSimpleName());
        return buildError(
            HttpStatus.CONFLICT,
            "CONCURRENCY_CONFLICT",
            "Resource state changed concurrently or is temporarily locked; please retry.",
            request
        );
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleDataIntegrityViolation(
        DataIntegrityViolationException ex,
        HttpServletRequest request
    ) {
        log.warn("Data integrity violation on {} [correlationId={}]: {}",
            safeRequestPath(request), resolveCorrelationId(request), ex.getClass().getSimpleName());
        return buildError(
            HttpStatus.CONFLICT,
            "DATA_INTEGRITY_CONFLICT",
            "Operation violates a persistence uniqueness or integrity rule.",
            request
        );
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleAccessDenied(
        AccessDeniedException ex,
        HttpServletRequest request
    ) {
        recordDeniedOperationAudit("ACCESS_DENIED", "ACCESS_DENIED", request);
        return buildError(
            HttpStatus.FORBIDDEN,
            "ACCESS_DENIED",
            "You do not have permission to perform this operation.",
            request
        );
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiErrorResponse> handleAuthentication(
        AuthenticationException ex,
        HttpServletRequest request
    ) {
        return buildError(
            HttpStatus.UNAUTHORIZED,
            "AUTHENTICATION_REQUIRED",
            "Authentication is required to access this resource.",
            request
        );
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpected(
        Exception ex,
        HttpServletRequest request
    ) {
        String correlationId = resolveCorrelationId(request);
        log.error("Unhandled internal error on {} [correlationId={}]",
            safeRequestPath(request), correlationId, ex);
        return buildError(
            HttpStatus.INTERNAL_SERVER_ERROR,
            "INTERNAL_ERROR",
            "An unexpected internal error occurred.",
            request
        );
    }

    private void recordDeniedOperationAudit(
        String eventType,
        String reasonCode,
        HttpServletRequest request
    ) {
        if (securityAuditService == null || userRepository == null || userSessionRepository == null) {
            return;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof AuthenticatedUserPrincipal principal)) {
            return;
        }
        String path = safeRequestPath(request);
        String method = request != null && request.getMethod() != null ? request.getMethod() : "UNKNOWN";
        String sourceIp = request != null ? request.getRemoteAddr() : "0.0.0.0";
        String correlationId = resolveCorrelationId(request);
        try {
            UserEntity actor = userRepository.findById(principal.userId()).orElse(null);
            UserSessionEntity session = principal.sessionJti() != null
                ? userSessionRepository.findBySessionJti(principal.sessionJti()).orElse(null)
                : null;
            securityAuditService.recordSecurityAndAudit(
                actor,
                AuditActorType.USER,
                session,
                eventType,
                SecurityEventSeverity.WARNING,
                SecurityEventOutcome.BLOCKED,
                "Endpoint",
                path != null ? path : "/",
                "Denied " + method + " " + (path != null ? path : "/") + " (" + reasonCode + ")",
                null,
                Map.of("method", method, "path", path != null ? path : "/", "reasonCode", reasonCode),
                sourceIp,
                correlationId
            );
        } catch (RuntimeException auditEx) {
            log.warn("Unable to persist {} audit record for path {} [correlationId={}]",
                eventType, path, correlationId, auditEx);
        }
    }

    private ResponseEntity<ApiErrorResponse> buildError(
        HttpStatus status,
        String code,
        String message,
        HttpServletRequest request
    ) {
        return ResponseEntity.status(status).body(
            ApiErrorResponse.of(
                code,
                message,
                status.value(),
                safeRequestPath(request),
                resolveCorrelationId(request)
            )
        );
    }

    private static ApiFieldError toFieldError(FieldError err) {
        String code = err.getCode() == null ? "Invalid" : err.getCode();
        String message = err.getDefaultMessage() == null ? "Invalid field value." : err.getDefaultMessage();
        return new ApiFieldError(err.getField(), code, message);
    }

    private static String leafProperty(String propertyPath) {
        if (propertyPath == null || propertyPath.isBlank()) {
            return "value";
        }
        int lastDot = propertyPath.lastIndexOf('.');
        return lastDot >= 0 && lastDot + 1 < propertyPath.length()
            ? propertyPath.substring(lastDot + 1)
            : propertyPath;
    }

    private static String safeParameterName(String parameterName) {
        return (parameterName == null || parameterName.isBlank()) ? "parameter" : parameterName;
    }

    private static String safeRequestPath(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String uri = request.getRequestURI();
        return (uri == null || uri.isBlank()) ? "/" : uri;
    }

    private static String resolveCorrelationId(HttpServletRequest request) {
        String mdc = MDC.get("correlationId");
        if (mdc != null && SAFE_CORRELATION_ID.matcher(mdc).matches()) {
            return mdc;
        }
        if (request != null) {
            String header = request.getHeader("X-Correlation-Id");
            if (header != null && SAFE_CORRELATION_ID.matcher(header).matches()) {
                return header;
            }
        }
        return null;
    }
}
