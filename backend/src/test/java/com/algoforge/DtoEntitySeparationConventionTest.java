package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.algoforge.common.api.ApiErrorResponse;
import com.algoforge.common.api.ApiResponse;
import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.OrderEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AccountStatus;
import jakarta.persistence.Entity;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.proxy.LazyInitializer;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * Verifies DTO/entity separation guards, BigDecimal precision/scale preservation, UUIDv7 round-trip,
 * UTC timestamps, enum semantics, and lazy-proxy boundary enforcement.
 */
class DtoEntitySeparationConventionTest {

    record UserSummaryDto(String externalUuid, String username, String status, Instant createdAtUtc) {
    }

    @Test
    void shouldRejectDirectJpaEntityExposureInApiEnvelopes() {
        UserEntity user = new UserEntity();
        OrderEntity order = new OrderEntity();

        assertThrows(IllegalArgumentException.class, () -> ApiResponse.ok(user));
        assertThrows(IllegalArgumentException.class, () -> ApiResponse.ok(List.of(user)));
        assertThrows(
            IllegalArgumentException.class,
            () -> PagedData.fromPage(new PageImpl<>(List.of(order), PageRequest.of(0, 10), 1), e -> e)
        );
    }

    @Test
    void shouldPreserveBigDecimalScaleUuidV7UtcTimestampsAndEnumNames() {
        BigDecimal qty = new BigDecimal("12.345678901234");
        assertEquals(12, qty.scale());
        assertEquals(new BigDecimal("12.345678901234"), MappingSupport.requireScaleAtMost(qty, 12, "qty"));
        assertEquals(new BigDecimal("100.12345679"), MappingSupport.normalizeScale(new BigDecimal("100.123456789"), 8));
        assertThrows(
            BusinessRuleViolationException.class,
            () -> MappingSupport.requireScaleAtMost(new BigDecimal("1.123456789"), 8, "price")
        );

        UUID uuidV7 = UuidV7Generator.generate();
        assertEquals(7, uuidV7.version());
        String text = MappingSupport.toUuidString(uuidV7);
        assertEquals(uuidV7, MappingSupport.parseUuid(text, "externalUuid"));

        Instant now = Instant.parse("2026-12-03T04:39:00Z");
        UserSummaryDto dto = new UserSummaryDto(
            text,
            "trader1",
            MappingSupport.toEnumName(AccountStatus.ACTIVE),
            MappingSupport.preserveUtc(now)
        );
        ApiResponse<UserSummaryDto> wrapped = ApiResponse.ok(dto, "corr-dto-1");
        assertEquals("ACTIVE", wrapped.data().status());
        assertEquals(now, wrapped.data().createdAtUtc());
    }

    @Test
    void shouldRejectUninitializedLazyProxyBeforeDtoMapping() {
        LazyInitializer initializer = mock(LazyInitializer.class);
        when(initializer.isUninitialized()).thenReturn(true);

        HibernateProxy proxy = mock(HibernateProxy.class);
        when(proxy.asHibernateProxy()).thenReturn(proxy);
        when(proxy.getHibernateLazyInitializer()).thenReturn(initializer);

        assertThrows(IllegalStateException.class, () -> MappingSupport.requireInitialized(proxy, "portfolio"));
        assertThrows(
            IllegalStateException.class,
            () -> MappingSupport.mapIfInitialized(proxy, "portfolio", p -> "mapped")
        );
        assertNull(MappingSupport.mapIfInitialized(null, "portfolio", p -> "mapped"));
    }

    @Test
    void shouldHaveZeroJpaEntityTypesInApiResponseDtos() {
        for (Class<?> apiType : List.of(
            ApiResponse.class,
            ApiResponse.ApiMeta.class,
            ApiErrorResponse.class,
            ApiErrorResponse.ApiFieldError.class,
            PagedData.class
        )) {
            if (apiType.isRecord()) {
                for (RecordComponent component : apiType.getRecordComponents()) {
                    assertFalse(component.getType().isAnnotationPresent(Entity.class));
                }
            }
            for (Method method : apiType.getDeclaredMethods()) {
                assertFalse(method.getReturnType().isAnnotationPresent(Entity.class));
            }
        }
    }
}
