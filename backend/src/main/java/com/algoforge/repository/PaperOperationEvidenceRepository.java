package com.algoforge.repository;

import com.algoforge.entity.PaperOperationEvidenceEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaperOperationEvidenceRepository extends JpaRepository<PaperOperationEvidenceEntity, Long> {

    Optional<PaperOperationEvidenceEntity> findByExternalUuid(UUID externalUuid);

    Page<PaperOperationEvidenceEntity> findByPortfolio_IdOrderByEventTimeUtcDescIdDesc(
        Long portfolioId,
        Pageable pageable
    );

    Page<PaperOperationEvidenceEntity> findByPaperTradingSession_IdOrderByEventTimeUtcDescIdDesc(
        Long sessionId,
        Pageable pageable
    );

    Page<PaperOperationEvidenceEntity> findByPortfolio_IdAndEvidenceCategoryOrderByEventTimeUtcDescIdDesc(
        Long portfolioId,
        String evidenceCategory,
        Pageable pageable
    );

    long countByPortfolio_Id(Long portfolioId);
}
