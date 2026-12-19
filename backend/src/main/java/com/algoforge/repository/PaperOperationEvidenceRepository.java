package com.algoforge.repository;

import com.algoforge.entity.PaperOperationEvidenceEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    Slice<PaperOperationEvidenceEntity> findByPortfolio_IdAndEvidenceCategoryAndIdGreaterThanOrderByIdAsc(
        Long portfolioId,
        String evidenceCategory,
        Long afterId,
        Pageable pageable
    );

    long countByPortfolio_Id(Long portfolioId);

    @Query("SELECT COALESCE(MAX(e.id), 0) FROM PaperOperationEvidenceEntity e WHERE e.portfolio.id = :portfolioId")
    long findMaxIdByPortfolio(@Param("portfolioId") Long portfolioId);
}
