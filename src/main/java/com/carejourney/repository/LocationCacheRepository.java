package com.carejourney.repository;

import com.carejourney.entity.LocationCache;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Spring Data JPA repository for MySQL-backed {@link LocationCache} entries.
 */
public interface LocationCacheRepository extends JpaRepository<LocationCache, Long> {

    Optional<LocationCache> findByCacheKey(String cacheKey);

    @Modifying
    @Query("DELETE FROM LocationCache c WHERE c.expiresAt <= :cutoff")
    int deleteExpiredAtOrBefore(@Param("cutoff") LocalDateTime cutoff);
}
