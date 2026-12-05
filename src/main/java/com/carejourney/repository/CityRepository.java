package com.carejourney.repository;

import com.carejourney.entity.City;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for City records, including active cities
 * that currently have at least one published hospital.
 */
public interface CityRepository extends JpaRepository<City, Long> {

    Optional<City> findBySlug(String slug);

    List<City> findByActiveTrueOrderByNameAsc();

    List<City> findAllByOrderByNameAsc();

    @Query("SELECT DISTINCT h.city FROM Hospital h " +
           "WHERE h.status = com.carejourney.entity.HospitalStatus.PUBLISHED " +
           "AND h.city.active = true " +
           "ORDER BY h.city.name ASC")
    List<City> findCitiesWithPublishedHospitals();
}
