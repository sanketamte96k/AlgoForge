package com.algoforge;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.algoforge.common.api.ApiResponse;
import com.algoforge.common.api.GlobalExceptionHandler;
import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ConflictException;
import com.algoforge.common.exception.DuplicateResourceException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.validation.PositiveFinancialAmount;
import com.algoforge.common.validation.ValidEnum;
import com.algoforge.common.validation.ValidUuid;
import com.algoforge.enums.AccountStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;

/**
 * Verifies centralized {@link GlobalExceptionHandler}, sanitized {@code ApiErrorResponse}
 * serialization, {@code ApiResponse}/{@code PagedData} envelopes, and zero leakage of SQL,
 * stack traces, credentials, or internal file paths.
 */
@SpringBootTest(
    classes = ApiExceptionAndResponseContractTest.WebTestConfig.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
class ApiExceptionAndResponseContractTest {

    @Configuration
    @EnableAutoConfiguration(exclude = {
        DataSourceAutoConfiguration.class,
        DataSourceTransactionManagerAutoConfiguration.class,
        JdbcTemplateAutoConfiguration.class,
        HibernateJpaAutoConfiguration.class,
        FlywayAutoConfiguration.class
    })
    @Import({GlobalExceptionHandler.class, TestProbeController.class})
    static class WebTestConfig {
    }

    @Autowired
    private WebApplicationContext webApplicationContext;

    private MockMvc mockMvc;

    @BeforeEach
    void setupMockMvc() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
    }

    @RestController
    @RequestMapping("/__test/foundation")
    static class TestProbeController {

        record SampleDto(String id, BigDecimal amount) {
        }

        record ValidatedRequest(
            @NotBlank @ValidUuid String externalId,
            @NotBlank @Size(min = 3, max = 32) String label,
            @NotBlank @ValidEnum(enumClass = AccountStatus.class) String status,
            @NotNull @PositiveFinancialAmount BigDecimal amount
        ) {
        }

        @GetMapping("/ok")
        ApiResponse<SampleDto> ok() {
            return ApiResponse.ok(new SampleDto("abc", new BigDecimal("12.34000000")), "corr-ok-1");
        }

        @GetMapping("/paged")
        ApiResponse<PagedData<SampleDto>> paged() {
            var page = new PageImpl<>(
                List.of(new SampleDto("p1", new BigDecimal("1.00"))),
                PageRequest.of(0, 10),
                1
            );
            return ApiResponse.ok(PagedData.fromPage(page, item -> item));
        }

        @PostMapping("/validate")
        ApiResponse<String> validate(@Valid @RequestBody ValidatedRequest body) {
            return ApiResponse.ok(body.label());
        }

        @GetMapping("/not-found")
        void notFound() {
            throw new ResourceNotFoundException("Strategy version was not found.");
        }

        @GetMapping("/rule-violation")
        void ruleViolation() {
            throw new BusinessRuleViolationException("Immutable version cannot be modified.");
        }

        @GetMapping("/duplicate")
        void duplicate() {
            throw new DuplicateResourceException("Idempotency key already exists.");
        }

        @GetMapping("/unauthorized")
        void unauthorized() {
            throw new UnauthorizedOperationException("Caller cannot approve own strategy.");
        }

        @GetMapping("/conflict")
        void conflict() {
            throw new ConflictException("State transition conflict detected.");
        }

        @GetMapping("/optimistic-lock")
        void optimisticLock() {
            throw new ObjectOptimisticLockingFailureException("OrderEntity", 42L);
        }

        @GetMapping("/pessimistic-lock")
        void pessimisticLock() {
            throw new CannotAcquireLockException("SELECT * FROM portfolio_balances WHERE id = 1 FOR UPDATE failed");
        }

        @GetMapping("/data-integrity")
        void dataIntegrity() {
            throw new DataIntegrityViolationException("Duplicate entry 'k' for key 'uq_ord_idempotency_key'");
        }

        @GetMapping("/unexpected")
        void unexpected() {
            throw new RuntimeException(
                "jdbc:mysql://127.0.0.1:3306/algoforge_dev SELECT * FROM users C:\\secrets\\.env password=secret"
            );
        }
    }

    @Test
    void shouldWrapSuccessAndPagedDtoResponsesCleanly() throws Exception {
        mockMvc.perform(get("/__test/foundation/ok"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.id").value("abc"))
            .andExpect(jsonPath("$.data.amount").value(12.34))
            .andExpect(jsonPath("$.meta.correlationId").value("corr-ok-1"))
            .andExpect(jsonPath("$.meta.timestampUtc").exists());

        mockMvc.perform(get("/__test/foundation/paged"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.items[0].id").value("p1"))
            .andExpect(jsonPath("$.data.page").value(0))
            .andExpect(jsonPath("$.data.size").value(10))
            .andExpect(jsonPath("$.data.hasNext").value(false))
            .andExpect(jsonPath("$.data.totalElements").value(1))
            .andExpect(jsonPath("$.data.totalPages").value(1));
    }

    @Test
    void shouldMapAllStandardDomainExceptionsDeterministically() throws Exception {
        mockMvc.perform(get("/__test/foundation/not-found").header("X-Correlation-Id", "req-404"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
            .andExpect(jsonPath("$.status").value(404))
            .andExpect(jsonPath("$.correlationId").value("req-404"))
            .andExpect(jsonPath("$.path").value("/__test/foundation/not-found"));

        mockMvc.perform(get("/__test/foundation/rule-violation"))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("BUSINESS_RULE_VIOLATION"))
            .andExpect(jsonPath("$.status").value(422));

        mockMvc.perform(get("/__test/foundation/duplicate"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"))
            .andExpect(jsonPath("$.status").value(409));

        mockMvc.perform(get("/__test/foundation/unauthorized"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("UNAUTHORIZED_OPERATION"))
            .andExpect(jsonPath("$.status").value(403));

        mockMvc.perform(get("/__test/foundation/conflict"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CONFLICT"))
            .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void shouldReturnStructuredValidationAndMalformedRequestErrors() throws Exception {
        String invalidJsonPayload = """
            {
              "externalId": "not-a-uuid",
              "label": "x",
              "status": "INVALID_ENUM",
              "amount": 0
            }
            """;

        mockMvc.perform(post("/__test/foundation/validate")
                .contentType(MediaType.APPLICATION_JSON)
                .content(invalidJsonPayload))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(jsonPath("$.fieldErrors.length()").value(4))
            .andExpect(jsonPath("$.fieldErrors[0].field").exists());

        mockMvc.perform(post("/__test/foundation/validate")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{malformed-json"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
            .andExpect(jsonPath("$.message").value("Request body or parameter format is invalid."));
    }

    @Test
    void shouldSanitizeLockingDataIntegrityAndUnexpectedServerErrors() throws Exception {
        mockMvc.perform(get("/__test/foundation/optimistic-lock"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"))
            .andExpect(jsonPath("$.message", not(containsString("OrderEntity"))));

        mockMvc.perform(get("/__test/foundation/pessimistic-lock"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CONCURRENCY_CONFLICT"))
            .andExpect(jsonPath("$.message", not(containsString("SELECT"))))
            .andExpect(jsonPath("$.message", not(containsString("portfolio_balances"))));

        mockMvc.perform(get("/__test/foundation/data-integrity"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("DATA_INTEGRITY_CONFLICT"))
            .andExpect(jsonPath("$.message", not(containsString("uq_ord_idempotency_key"))));

        mockMvc.perform(get("/__test/foundation/unexpected")
                .header("X-Correlation-Id", "bad\r\ninjection"))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
            .andExpect(jsonPath("$.message").value("An unexpected internal error occurred."))
            .andExpect(jsonPath("$.correlationId").doesNotExist())
            .andExpect(jsonPath("$.message", not(containsString("jdbc:mysql"))))
            .andExpect(jsonPath("$.message", not(containsString("SELECT"))))
            .andExpect(jsonPath("$.message", not(containsString(".env"))))
            .andExpect(jsonPath("$.message", not(containsString("password"))));
    }
}
