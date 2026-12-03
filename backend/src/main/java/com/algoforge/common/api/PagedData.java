package com.algoforge.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.Entity;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Slice;

/**
 * Standardized pagination DTO container for Spring Data {@link Page} and {@link Slice} results,
 * forcing explicit entity-to-DTO conversion before serialization.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PagedData<T>(
    List<T> items,
    int page,
    int size,
    boolean hasNext,
    Long totalElements,
    Integer totalPages
) {

    public PagedData {
        items = items == null ? List.of() : List.copyOf(items);
        for (T item : items) {
            if (item != null && item.getClass().isAnnotationPresent(Entity.class)) {
                throw new IllegalArgumentException(
                    "JPA entity must never be exposed directly in PagedData: " + item.getClass().getSimpleName()
                );
            }
        }
    }

    public static <E, D> PagedData<D> fromPage(Page<E> pageData, Function<E, D> mapper) {
        Objects.requireNonNull(pageData, "pageData must not be null");
        Objects.requireNonNull(mapper, "mapper must not be null");
        List<D> mapped = pageData.getContent().stream().map(mapper).toList();
        return new PagedData<>(
            mapped,
            pageData.getNumber(),
            pageData.getSize(),
            pageData.hasNext(),
            pageData.getTotalElements(),
            pageData.getTotalPages()
        );
    }

    public static <E, D> PagedData<D> fromSlice(Slice<E> sliceData, Function<E, D> mapper) {
        Objects.requireNonNull(sliceData, "sliceData must not be null");
        Objects.requireNonNull(mapper, "mapper must not be null");
        List<D> mapped = sliceData.getContent().stream().map(mapper).toList();
        return new PagedData<>(
            mapped,
            sliceData.getNumber(),
            sliceData.getSize(),
            sliceData.hasNext(),
            null,
            null
        );
    }
}
