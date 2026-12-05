package com.carejourney.repository;

import com.carejourney.entity.PlacesCache;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Spring Data JPA repository for MySQL-backed {@link PlacesCache} entries.
 */
public interface PlacesCacheRepository extends JpaRepository<PlacesCache, Long> {

    Optional<PlacesCache> findByCacheKey(String cacheKey);

    @Modifying
    @Query("DELETE FROM PlacesCache p WHERE p.expiresAt <= :cutoff")
    int deleteExpiredAtOrBefore(@Param("cutoff") LocalDateTime cutoff);
}
