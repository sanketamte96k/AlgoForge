package com.algoforge.repository;

import com.algoforge.entity.PaperOrderFillEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaperOrderFillRepository extends JpaRepository<PaperOrderFillEntity, Long> {

    Optional<PaperOrderFillEntity> findByExternalUuid(UUID externalUuid);

    Optional<PaperOrderFillEntity> findByPaperOrder_IdAndFillSequence(Long paperOrderId, Short fillSequence);

    List<PaperOrderFillEntity> findByPaperOrder_IdOrderByFilledAtUtcAsc(Long paperOrderId);
}
