package com.algoforge.repository;

import com.algoforge.entity.PaperOperationReportEntity;
import com.algoforge.enums.PaperReportType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaperOperationReportRepository extends JpaRepository<PaperOperationReportEntity, Long> {

    Optional<PaperOperationReportEntity> findByExternalUuid(UUID externalUuid);

    Page<PaperOperationReportEntity> findByPortfolio_IdOrderByGeneratedAtUtcDescIdDesc(
        Long portfolioId,
        Pageable pageable
    );

    Page<PaperOperationReportEntity> findByPortfolio_IdAndReportTypeOrderByGeneratedAtUtcDescIdDesc(
        Long portfolioId,
        PaperReportType reportType,
        Pageable pageable
    );
}
