package com.hmg.ipmap.cache.repository;

import com.hmg.ipmap.cache.entity.CacheSyncJobEntity;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;

public interface CacheSyncJobRepository extends JpaRepository<CacheSyncJobEntity, Long> {
    List<CacheSyncJobEntity> findByStatus(String status);

    // id is the tie-breaker: jobs written in one transaction share created_at, and their
    // insert order (id) is the order the operations must be applied in.
    List<CacheSyncJobEntity> findByStatusOrderByCreatedAtAscIdAsc(
            @Param("status") String status, Pageable pageable);
}
