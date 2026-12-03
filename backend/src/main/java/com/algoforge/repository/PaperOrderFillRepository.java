package com.algoforge.repository;

import com.algoforge.entity.PaperOrderFillEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaperOrderFillRepository extends JpaRepository<PaperOrderFillEntity, Long> {

    Optional<PaperOrderFillEntity> findByExternalUuid(UUID externalUuid);

    Optional<PaperOrderFillEntity> findByPaperOrder_IdAndFillSequence(Long paperOrderId, Short fillSequence);

    /**
     * @deprecated Unbounded fill scan; use
     *     {@link #findByPaperOrder_IdOrderByFilledAtUtcAscIdAsc(Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<PaperOrderFillEntity> findByPaperOrder_IdOrderByFilledAtUtcAsc(Long paperOrderId);

    Slice<PaperOrderFillEntity> findByPaperOrder_IdOrderByFilledAtUtcAscIdAsc(Long paperOrderId, Pageable pageable);

    Page<PaperOrderFillEntity> findByPaperOrder_IdOrderByFillSequenceAsc(Long paperOrderId, Pageable pageable);
}
