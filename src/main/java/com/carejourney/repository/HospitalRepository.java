package com.carejourney.repository;

import com.carejourney.dto.AdminMapHospitalDto;
import com.carejourney.entity.Hospital;
import com.carejourney.entity.HospitalStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for Hospital entities and status-scoped lookups.
 */
public interface HospitalRepository extends JpaRepository<Hospital, Long> {

    Optional<Hospital> findBySlug(String slug);

    Optional<Hospital> findBySlugAndStatus(String slug, HospitalStatus status);

    List<Hospital> findByStatusOrderByNameAsc(HospitalStatus status);

    @Query("SELECT h FROM Hospital h JOIN FETCH h.city WHERE h.status = com.carejourney.entity.HospitalStatus.PUBLISHED ORDER BY h.name ASC")
    List<Hospital> findPublishedWithCityOrderByNameAsc();

    @Query("""
            SELECT new com.carejourney.dto.AdminMapHospitalDto(
                h.id, h.name, h.slug, c.id, c.name, h.status,
                h.jciAccredited, h.nabhAccredited, h.rating,
                h.latitude, h.longitude, h.formattedAddress, h.address, h.sampleData
            )
            FROM Hospital h
            JOIN h.city c
            ORDER BY h.name ASC
            """)
    List<AdminMapHospitalDto> findAllForAdminMap();

    List<Hospital> findByCityIdAndStatusOrderByNameAsc(Long cityId, HospitalStatus status);

    List<Hospital> findAllByOrderByNameAsc();

    long countByStatus(HospitalStatus status);

    long countByCityIdAndStatus(Long cityId, HospitalStatus status);

    long countByCityId(Long cityId);

    long countByDataSource(String dataSource);

    long countByCityIdAndDataSource(Long cityId, String dataSource);

    Optional<Hospital> findByCityIdAndNameIgnoreCase(Long cityId, String name);
}
