package com.carejourney.repository;

import com.carejourney.entity.CityTour;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Spring Data JPA repository for city sightseeing tours and recovery excursions.
 */
public interface CityTourRepository extends JpaRepository<CityTour, Long> {

    List<CityTour> findByCityIdOrderByTypeAscPriceInrAsc(Long cityId);

    @Query("SELECT t FROM CityTour t WHERE t.city.id = :cityId AND (t.active IS NULL OR t.active = true) ORDER BY t.type ASC, t.priceInr ASC")
    List<CityTour> findActiveByCityIdOrderByTypeAscPriceInrAsc(@Param("cityId") Long cityId);

    @Query("SELECT t FROM CityTour t JOIN FETCH t.city c ORDER BY c.name ASC, t.type ASC, t.name ASC")
    List<CityTour> findAllWithCity();

    @Query("SELECT t FROM CityTour t JOIN FETCH t.city c WHERE (t.active IS NULL OR t.active = true) AND c.active = true ORDER BY c.name ASC, t.type ASC, t.priceInr ASC")
    List<CityTour> findAllActiveWithCity();

    @Query("SELECT t FROM CityTour t JOIN FETCH t.city c WHERE c.slug = :citySlug AND (t.active IS NULL OR t.active = true) AND c.active = true ORDER BY t.type ASC, t.priceInr ASC")
    List<CityTour> findActiveWithCityByCitySlug(@Param("citySlug") String citySlug);

    List<CityTour> findAllByOrderByCityNameAscTypeAscNameAsc();

    long countByCityId(Long cityId);
}
