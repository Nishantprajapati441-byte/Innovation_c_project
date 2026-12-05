package com.carejourney.service;

import com.carejourney.entity.HospitalStatus;
import com.carejourney.entity.HospitalTreatment;
import com.carejourney.entity.PatientRequest;
import com.carejourney.entity.RequestStatus;
import com.carejourney.repository.HomeCostRepository;
import com.carejourney.repository.HospitalRepository;
import com.carejourney.repository.HospitalTreatmentRepository;
import com.carejourney.repository.PatientRequestRepository;
import com.carejourney.repository.VisitRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Aggregates dashboard summary cards, Chart.js series, and visitor breakdown tables.
 */
@Service
@Transactional(readOnly = true)
public class AdminAnalyticsService {

    private final VisitRepository visitRepository;
    private final PatientRequestRepository patientRequestRepository;
    private final HospitalRepository hospitalRepository;
    private final HospitalTreatmentRepository hospitalTreatmentRepository;
    private final HomeCostRepository homeCostRepository;

    public AdminAnalyticsService(
            VisitRepository visitRepository,
            PatientRequestRepository patientRequestRepository,
            HospitalRepository hospitalRepository,
            HospitalTreatmentRepository hospitalTreatmentRepository,
            HomeCostRepository homeCostRepository) {
        this.visitRepository = visitRepository;
        this.patientRequestRepository = patientRequestRepository;
        this.hospitalRepository = hospitalRepository;
        this.hospitalTreatmentRepository = hospitalTreatmentRepository;
        this.homeCostRepository = homeCostRepository;
    }

    public record CountRow(String label, long count) {}

    public record StalePriceAlert(
            Long hospitalId,
            String hospitalName,
            String treatmentName,
            String lastUpdatedDate
    ) {}

    public record DashboardStats(
            long totalVisits,
            long totalRequests,
            long newRequests,
            long totalHospitals,
            long publishedHospitals,
            long distinctCountries
    ) {}

    public DashboardStats getDashboardStats() {
        return new DashboardStats(
                visitRepository.count(),
                patientRequestRepository.count(),
                patientRequestRepository.countByStatus(RequestStatus.NEW),
                hospitalRepository.count(),
                hospitalRepository.countByStatus(HospitalStatus.PUBLISHED),
                patientRequestRepository.countDistinctCountries()
        );
    }

    public List<CountRow> getVisitorsByRegion() {
        return toCountRows(visitRepository.countByRegion());
    }

    public List<CountRow> getVisitorsByLanguage() {
        return toCountRows(visitRepository.countByLanguage());
    }

    public List<CountRow> getVisitorsByCurrency() {
        return toCountRows(visitRepository.countByCurrency());
    }

    public List<CountRow> getVisitorsByPath() {
        return toCountRows(visitRepository.countByPath());
    }

    public List<CountRow> getRequestsByTreatment() {
        return toCountRows(patientRequestRepository.countRequestsByTreatment());
    }

    public List<CountRow> getRequestsByCountry() {
        return toCountRows(patientRequestRepository.countRequestsByCountry());
    }

    public long countSamplePrices() {
        return hospitalTreatmentRepository.countBySamplePriceTrue();
    }

    public long countSampleHomeCosts() {
        return homeCostRepository.countBySampleDataTrue();
    }

    public List<StalePriceAlert> findStalePrices() {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(90);
        DateTimeFormatter fmt = DateTimeFormatter.ISO_LOCAL_DATE;
        return hospitalTreatmentRepository.findStalePrices(cutoff).stream()
                .map(ht -> new StalePriceAlert(
                        ht.getHospital().getId(),
                        ht.getHospital().getName(),
                        ht.getTreatment().getName(),
                        ht.getLastUpdatedAt() != null ? ht.getLastUpdatedAt().toLocalDate().format(fmt) : ""
                ))
                .toList();
    }

    public List<CountRow> getRequestsOverTime() {
        List<PatientRequest> all = patientRequestRepository.findAllByOrderByCreatedAtDesc();
        Map<String, Long> byDate = new LinkedHashMap<>();
        DateTimeFormatter fmt = DateTimeFormatter.ISO_LOCAL_DATE;
        // Iterate oldest to newest for chronological chart axis
        for (int i = all.size() - 1; i >= 0; i--) {
            PatientRequest pr = all.get(i);
            String day = pr.getCreatedAt() != null ? pr.getCreatedAt().toLocalDate().format(fmt) : "Unknown";
            byDate.merge(day, 1L, Long::sum);
        }
        List<CountRow> rows = new ArrayList<>();
        byDate.forEach((k, v) -> rows.add(new CountRow(k, v)));
        return rows;
    }

    private List<CountRow> toCountRows(List<Object[]> raw) {
        List<CountRow> out = new ArrayList<>();
        for (Object[] row : raw) {
            String key = row[0] == null ? "Unknown" : String.valueOf(row[0]);
            long cnt = row[1] instanceof Number n ? n.longValue() : 0L;
            out.add(new CountRow(key, cnt));
        }
        return out;
    }
}
