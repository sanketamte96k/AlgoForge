package com.algoforge.service.notification;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.entity.NotificationTemplateEntity;
import com.algoforge.enums.NotificationCategory;
import com.algoforge.repository.NotificationTemplateRepository;
import com.algoforge.service.notification.dto.NotificationDtos.RenderedNotificationContent;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolves and renders notification templates from the V13 catalog with active-template
 * validation, canonical fallbacks, and strict whitelist literal parameter substitution
 * (zero dynamic expression evaluation).
 */
@Service
public class NotificationTemplateService {

    public static final int MAX_RENDERED_TITLE_LENGTH = 180;
    public static final int MAX_PARAMETER_VALUE_LENGTH = 256;

    public static final Set<String> ALLOWED_PLACEHOLDERS = Set.of(
        "symbol",
        "side",
        "quantity",
        "price",
        "pnl",
        "orderId",
        "sessionId",
        "strategyName",
        "reason",
        "actor",
        "metric",
        "threshold",
        "limit",
        "summary"
    );

    private static final Pattern SAFE_KEY_PATTERN = Pattern.compile("^[A-Za-z0-9_]{1,32}$");

    private record FallbackSpec(NotificationCategory category, String titlePattern, String bodyPattern) {
    }

    private static final Map<String, FallbackSpec> DEFAULT_V13_FALLBACKS = Map.ofEntries(
        Map.entry("RISK_KILL_SWITCH", new FallbackSpec(
            NotificationCategory.CRITICAL,
            "Emergency Kill Switch Triggered",
            "Trading halted following an emergency kill switch activation. Review active risk events and open positions immediately."
        )),
        Map.entry("RISK_LIMIT_BREACH", new FallbackSpec(
            NotificationCategory.CRITICAL,
            "Risk Limit Breach Detected",
            "A portfolio or strategy risk limit was breached and automated protective risk controls have been enforced."
        )),
        Map.entry("PAPER_ORDER_UNKNOWN", new FallbackSpec(
            NotificationCategory.CRITICAL,
            "Paper Order Requires Recovery",
            "A simulated paper order entered an unknown or interrupted execution state. Run reconciliation before continuing paper trading."
        )),
        Map.entry("PAPER_FILL", new FallbackSpec(
            NotificationCategory.INFORMATIONAL,
            "Paper Order Filled",
            "A simulated paper order fill was executed and posted to the paper portfolio ledger."
        )),
        Map.entry("PAPER_POSITION_CLOSED", new FallbackSpec(
            NotificationCategory.INFORMATIONAL,
            "Paper Position Closed",
            "A simulated paper position has closed with realized P&L and ledger accounting entries finalized."
        )),
        Map.entry("AUTH_SECURITY_ALERT", new FallbackSpec(
            NotificationCategory.WARNING,
            "Account Security Alert",
            "A security-relevant authentication, session revocation, or access control event was recorded for your account."
        )),
        Map.entry("STRATEGY_VALIDATION_FAILED", new FallbackSpec(
            NotificationCategory.WARNING,
            "Strategy Validation Failed",
            "Strategy validation did not pass readiness checks and remains ineligible for deployment."
        )),
        Map.entry("STRATEGY_DEPLOYMENT_FAILED", new FallbackSpec(
            NotificationCategory.CRITICAL,
            "Strategy Deployment Failed",
            "A strategy deployment request failed pre-deployment validation or lifecycle state checks."
        )),
        Map.entry("VALIDATION_QUALIFICATION_STARTED", new FallbackSpec(
            NotificationCategory.INFORMATIONAL,
            "Strategy Qualification Started",
            "Qualification evaluation started for strategy {strategyName}. Review gate results for detailed threshold checks."
        )),
        Map.entry("VALIDATION_BACKTEST_FAILED", new FallbackSpec(
            NotificationCategory.WARNING,
            "Backtest Gate Failed",
            "Historical backtest qualification failed for {strategyName}: {reason}"
        )),
        Map.entry("VALIDATION_OOS_FAILED", new FallbackSpec(
            NotificationCategory.WARNING,
            "Out-of-Sample Gate Failed",
            "Out-of-sample qualification failed for {strategyName}: {reason}"
        )),
        Map.entry("VALIDATION_WALK_FORWARD_FAILED", new FallbackSpec(
            NotificationCategory.WARNING,
            "Walk-Forward Gate Failed",
            "Walk-forward qualification failed for {strategyName}: {reason}"
        )),
        Map.entry("VALIDATION_PAPER_STARTED", new FallbackSpec(
            NotificationCategory.INFORMATIONAL,
            "Paper Qualification Started",
            "Forward paper-trading qualification tracking started for {strategyName}. Requires 60 calendar days and 50 completed trades."
        )),
        Map.entry("VALIDATION_PAPER_COMPLETED", new FallbackSpec(
            NotificationCategory.INFORMATIONAL,
            "Paper Qualification Completed",
            "Forward paper-trading requirements satisfied for {strategyName}."
        )),
        Map.entry("VALIDATION_REVIEW_REQUESTED", new FallbackSpec(
            NotificationCategory.INFORMATIONAL,
            "Independent Review Requested",
            "Strategy {strategyName} passed all automated qualification gates and awaits independent review."
        )),
        Map.entry("VALIDATION_SUSPENDED", new FallbackSpec(
            NotificationCategory.CRITICAL,
            "Qualification Suspended",
            "Strategy qualification suspended for {strategyName}: {reason}"
        )),
        Map.entry("VALIDATION_APPROVED", new FallbackSpec(
            NotificationCategory.INFORMATIONAL,
            "Qualification Approved for Deployment Review",
            "Independent reviewer approved {strategyName} for separate deployment review. Live trading remains disabled."
        )),
        Map.entry("VALIDATION_REJECTED", new FallbackSpec(
            NotificationCategory.WARNING,
            "Qualification Rejected",
            "Independent reviewer rejected qualification for {strategyName}: {reason}"
        ))
    );

    private final NotificationTemplateRepository templateRepository;

    public NotificationTemplateService(NotificationTemplateRepository templateRepository) {
        this.templateRepository = templateRepository;
    }

    @Transactional(readOnly = true)
    public NotificationTemplateEntity getActiveTemplate(String templateCode) {
        String normalizedCode = normalizeTemplateCode(templateCode);
        NotificationTemplateEntity template = templateRepository.findByTemplateCode(normalizedCode)
            .orElseThrow(() -> new ResourceNotFoundException(
                "NOTIFICATION_TEMPLATE_NOT_FOUND",
                "Notification template was not found: " + normalizedCode
            ));
        if (!Boolean.TRUE.equals(template.getIsActive())) {
            throw new BusinessRuleViolationException(
                "NOTIFICATION_TEMPLATE_INACTIVE",
                "Notification template is inactive: " + normalizedCode
            );
        }
        return template;
    }

    @Transactional(readOnly = true)
    public RenderedNotificationContent render(
        String templateCode,
        NotificationCategory categoryOverride,
        String titleOverride,
        String messageOverride,
        Map<String, ?> parameters
    ) {
        ResolvedTemplate resolved = resolveAndRender(
            templateCode,
            categoryOverride,
            titleOverride,
            messageOverride,
            parameters
        );
        return resolved.content();
    }

    @Transactional(readOnly = true)
    public ResolvedTemplate resolveAndRender(
        String templateCode,
        NotificationCategory categoryOverride,
        String titleOverride,
        String messageOverride,
        Map<String, ?> parameters
    ) {
        Map<String, ?> safeParams = parameters == null ? Map.of() : parameters;
        validateParameterKeys(safeParams);

        if (templateCode == null || templateCode.isBlank()) {
            String title = requireNonBlankText(titleOverride, "INVALID_NOTIFICATION_CONTENT", "Notification title is required.");
            String message = requireNonBlankText(messageOverride, "INVALID_NOTIFICATION_CONTENT", "Notification message is required.");
            NotificationCategory category = categoryOverride != null ? categoryOverride : NotificationCategory.INFORMATIONAL;
            RenderedNotificationContent rendered = new RenderedNotificationContent(
                null,
                category,
                truncateTitle(substituteWhitelistedPlaceholders(title, safeParams)),
                substituteWhitelistedPlaceholders(message, safeParams)
            );
            return new ResolvedTemplate(null, rendered);
        }

        String normalizedCode = normalizeTemplateCode(templateCode);
        Optional<NotificationTemplateEntity> persistedOpt = templateRepository.findByTemplateCode(normalizedCode);

        NotificationTemplateEntity persistedEntity = null;
        NotificationCategory resolvedCategory;
        String titlePattern;
        String bodyPattern;

        if (persistedOpt.isPresent()) {
            NotificationTemplateEntity entity = persistedOpt.get();
            if (!Boolean.TRUE.equals(entity.getIsActive())) {
                throw new BusinessRuleViolationException(
                    "NOTIFICATION_TEMPLATE_INACTIVE",
                    "Notification template is inactive: " + normalizedCode
                );
            }
            persistedEntity = entity;
            resolvedCategory = entity.getCategory();
            titlePattern = entity.getTitlePattern();
            bodyPattern = entity.getBodyPattern();
        } else {
            FallbackSpec fallback = DEFAULT_V13_FALLBACKS.get(normalizedCode);
            if (fallback != null) {
                resolvedCategory = fallback.category();
                titlePattern = fallback.titlePattern();
                bodyPattern = fallback.bodyPattern();
            } else if (hasText(titleOverride) && hasText(messageOverride)) {
                resolvedCategory = NotificationCategory.INFORMATIONAL;
                titlePattern = titleOverride.trim();
                bodyPattern = messageOverride.trim();
            } else {
                throw new ResourceNotFoundException(
                    "NOTIFICATION_TEMPLATE_NOT_FOUND",
                    "Notification template was not found: " + normalizedCode
                );
            }
        }

        NotificationCategory finalCategory = categoryOverride != null ? categoryOverride : resolvedCategory;
        String effectiveTitleSource = hasText(titleOverride) ? titleOverride.trim() : titlePattern;
        String effectiveBodySource = hasText(messageOverride) ? messageOverride.trim() : bodyPattern;

        String renderedTitle = truncateTitle(substituteWhitelistedPlaceholders(effectiveTitleSource, safeParams));
        String renderedBody = substituteWhitelistedPlaceholders(effectiveBodySource, safeParams);

        return new ResolvedTemplate(
            persistedEntity,
            new RenderedNotificationContent(normalizedCode, finalCategory, renderedTitle, renderedBody)
        );
    }

    private static void validateParameterKeys(Map<String, ?> params) {
        for (String key : params.keySet()) {
            if (key == null || !SAFE_KEY_PATTERN.matcher(key).matches() || !ALLOWED_PLACEHOLDERS.contains(key)) {
                throw new BusinessRuleViolationException(
                    "UNSUPPORTED_TEMPLATE_PLACEHOLDER",
                    "Unsupported notification template parameter: " + key
                );
            }
        }
    }

    private static String substituteWhitelistedPlaceholders(String pattern, Map<String, ?> params) {
        if (pattern == null || pattern.isEmpty() || params.isEmpty()) {
            return pattern;
        }
        StringBuilder out = new StringBuilder(pattern.length());
        int index = 0;
        while (index < pattern.length()) {
            char current = pattern.charAt(index);
            if (current == '{') {
                int closeIndex = pattern.indexOf('}', index + 1);
                if (closeIndex > index + 1) {
                    String candidateKey = pattern.substring(index + 1, closeIndex);
                    if (ALLOWED_PLACEHOLDERS.contains(candidateKey) && params.containsKey(candidateKey)) {
                        out.append(formatParameterValue(params.get(candidateKey)));
                        index = closeIndex + 1;
                        continue;
                    }
                }
            }
            out.append(current);
            index++;
        }
        return out.toString();
    }

    private static String formatParameterValue(Object value) {
        if (value == null) {
            return "";
        }
        String text = value instanceof BigDecimal bd ? bd.toPlainString() : value.toString();
        return text.length() <= MAX_PARAMETER_VALUE_LENGTH
            ? text
            : text.substring(0, MAX_PARAMETER_VALUE_LENGTH);
    }

    private static String normalizeTemplateCode(String templateCode) {
        if (templateCode == null || templateCode.isBlank()) {
            throw new BusinessRuleViolationException(
                "INVALID_TEMPLATE_CODE",
                "Notification template code must not be blank."
            );
        }
        return templateCode.trim().toUpperCase(Locale.ROOT);
    }

    private static String requireNonBlankText(String value, String errorCode, String message) {
        if (!hasText(value)) {
            throw new BusinessRuleViolationException(errorCode, message);
        }
        return value.trim();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String truncateTitle(String title) {
        return title.length() <= MAX_RENDERED_TITLE_LENGTH
            ? title
            : title.substring(0, MAX_RENDERED_TITLE_LENGTH);
    }

    public record ResolvedTemplate(
        NotificationTemplateEntity templateEntity,
        RenderedNotificationContent content
    ) {
    }
}
