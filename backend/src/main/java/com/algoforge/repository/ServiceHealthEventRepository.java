package com.algoforge.repository;

import com.algoforge.entity.ServiceHealthEventEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ServiceHealthEventRepository extends JpaRepository<ServiceHealthEventEntity, Long> {

    List<ServiceHealthEventEntity> findByComponentNameOrderByCheckedAtUtcDesc(String componentName);
}
