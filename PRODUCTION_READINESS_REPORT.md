# CareJourney India — Production Readiness Audit Report

**Audit Date:** 2026-12-05  
**Target Stack:** Java 17, Spring Boot 3.4.5, Spring Security 6, Thymeleaf, Bootstrap 5 (LTR/RTL), Leaflet + OpenStreetMap, Geoapify (server-side cached), MySQL 8 (H2 MySQL-mode for automated tests)  
**Build & Test Verification:** `mvn clean test` and `mvn clean package` — **69 tests run, 0 failures, 0 errors, 0 skipped** across 15 test suites; JAR packaged at `target/carejourney-india-0.1.0.jar`.

---

## Executive Summary

| Audit Domain | Verdict | Notes |
|---|---|---|
| 1. Security Audit | **PASS** (after fixes) | Hardcoded admin credential defaults removed; hospital-media magic-byte & traversal checks added; report download headers & rate-limit pruning hardened. |
| 2. Patient Privacy Audit | **PASS** | Enquiries & medical reports stay strictly in CareJourney MySQL + private disk storage; zero hospital forwarding; zero PII to Geoapify; audit logging active. |
| 3. Geoapify Audit | **PASS (Mocked) / NOT VERIFIED (Live HTTP)** | `LocationCache`, `PlacesCache`, `CreditGuard`, timeouts, and key redaction verified via `MockRestServiceServer`; live `api.geoapify.com` HTTP calls require manual verification with a real key. |
| 4. Frontend Audit | **PASS** | Responsive Bootstrap 5 + Leaflet maps, loading/empty/error states, XSS-safe DOM creation, form validation, accessibility labels, and fallback views verified. |
| 5. Multilingual Audit | **PASS** | 229/229 keys present in `en`, `fr`, and `ar` (0 missing); Arabic `dir="rtl"` + `bootstrap.rtl.min.css` verified across public, error, and admin pages. |
| 6. Database & Performance Audit | **PASS (with Medium scalability items)** | `open-in-view=false`, HikariCP bounds, and DB indexes on `hospitals`, `patient_requests`, `visits`, `location_cache`, `places_cache` added. In-memory filtering/non-paginated admin lists noted as Medium for large scale. |
| 7. Production Configuration | **PASS (Code/Config) / NOT VERIFIED (Target Infra)** | `/health` DB probe, error suppression, `HttpOnly`/`SameSite` cookies, graceful shutdown, and backup/HTTPS docs added. Live MySQL 8, TLS termination, and `COOKIE_SECURE=true` require deployment verification. |
| 8. Automated Testing | **PASS** | `mvn clean test` + `mvn clean package` passed 69/69 tests. |

**Overall Production Readiness Verdict:** **CONDITIONAL PASS (Ready for Staging / Pre-Production Verification)** — All identified **Critical** and **High** security risks have been fixed and verified. Before exposing to live patient traffic, complete the remaining **NOT VERIFIED** infrastructure checks (MySQL 8 live startup, TLS/HTTPS with `COOKIE_SECURE=true`, `JPA_DDL_AUTO=validate` migration workflow, and 1 live Geoapify smoke lookup).

---

## Detailed Findings & Audit Matrix

### Issue 1: Hardcoded Default Admin Credentials in Committed Configuration
- **Severity:** **Critical**
- **Status:** **PASS** (Fixed & Verified)
- **Evidence:** `src/main/resources/application.properties` and `DataInitializer` previously defaulted `carejourney.admin.email` and `carejourney.admin.password` to a hardcoded personal email and a weak 6-digit password (`708045`).
- **File & Method:**
  - `src/main/resources/application.properties` (`carejourney.admin.email`, `carejourney.admin.password`)
  - `src/main/java/com/carejourney/config/DataInitializer.java` (`seedAdminUser()`)
- **Recommended Fix:** Remove hardcoded credential fallbacks so `ADMIN_EMAIL` and `ADMIN_PASSWORD` must be supplied via environment variables or gitignored `application-local.properties`; skip admin seeding with a warning log if unset.
- **Fixed:** **Yes.** Verified by `Phase10ProductionAuditTests.dataInitializerRequiresExplicitAdminEnvAndNeverUsesWeakDefault()` and `Phase2DataIntegrationTests.adminUserIsSeededWithBcryptPassword()`.
- **Remaining Manual Verification:** Confirm `ADMIN_EMAIL` and a strong `ADMIN_PASSWORD` are set in production environment variables, and rotate the password after first login via `/admin/settings`.

---

### Issue 2: Unvalidated Image Payload Contents & Path Boundary in `storeHospitalMedia`
- **Severity:** **High**
- **Status:** **PASS** (Fixed & Verified)
- **Evidence:** `FileStorageService.storeHospitalMedia` previously relied solely on the client-supplied HTTP `Content-Type` header (`image/jpeg`, `image/png`, `image/webp`) without checking file magic bytes or verifying `target.startsWith(hospitalMediaDir)`.
- **File & Method:**
  - `src/main/java/com/carejourney/service/FileStorageService.java` (`storeHospitalMedia(MultipartFile)`, `validateMediaMagicBytes(MultipartFile, String)`)
- **Recommended Fix:** Enforce magic-byte validation for JPEG (`FF D8 FF`), PNG (`89 50 4E 47`), and WebP (`RIFF....WEBP`) alongside `target.startsWith(hospitalMediaDir)` normalization checks.
- **Fixed:** **Yes.** Verified by `Phase10ProductionAuditTests.hospitalMediaRejectsSpoofedMimeMagicBytesAndReportBlocksPathTraversal()`.
- **Remaining Manual Verification:** None.

---

### Issue 3: Missing HTTP Timeouts on `ExchangeRateJob` External Client
- **Severity:** **Medium**
- **Status:** **PASS** (Fixed & Verified)
- **Evidence:** `ExchangeRateJob` instantiated `RestClient.create()` with default JDK timeouts, risking a stalled Spring `@Scheduled` thread if `open.er-api.com` hung.
- **File & Method:**
  - `src/main/java/com/carejourney/scheduler/ExchangeRateJob.java` (`ExchangeRateJob(...)`, `refreshRates()`)
- **Recommended Fix:** Configure `SimpleClientHttpRequestFactory` with `connectTimeout = 5s` and `readTimeout = 10s`.
- **Fixed:** **Yes.** Verified by `Phase7HardeningTests.priceProviderAndExchangeRateFallbackWorkCleanly()`.
- **Remaining Manual Verification:** Confirm outbound HTTPS access to `EXCHANGE_RATE_API_URL` from the production host (or verify static/cached fallback).

---

### Issue 4: Unbounded Memory Growth in `RateLimitFilter` IP Tracking Map
- **Severity:** **Medium**
- **Status:** **PASS** (Fixed & Verified)
- **Evidence:** `RateLimitFilter.requestLog` (`ConcurrentHashMap<String, Deque<Long>>`) never pruned expired IP keys, allowing unbounded heap growth over long uptime. It is also single-JVM in-memory only.
- **File & Method:**
  - `src/main/java/com/carejourney/filter/RateLimitFilter.java` (`isRateLimited(String)`, `pruneExpiredBuckets(long)`)
- **Recommended Fix:** Add opportunistic pruning of expired buckets when `requestLog.size() > 1024`, and document multi-instance considerations (sticky sessions or Redis-backed rate limiting if scaled horizontally).
- **Fixed:** **Yes** (opportunistic pruning added; single-JVM scope remains documented). Verified by `Phase4QuoteAndVisitTests.honeypotSubmissionIsNotSavedAndRateLimitBlocksSixthRequest()`.
- **Remaining Manual Verification:** If deploying >1 application replica behind a load balancer, verify `X-Forwarded-For` trust (`FORWARD_HEADERS_STRATEGY=framework`) and consider shared Redis rate limiting.

---

### Issue 5: Unhandled Exceptions & Error-Page Tracking in `VisitTrackingFilter`
- **Severity:** **Medium**
- **Status:** **PASS** (Fixed & Verified)
- **Evidence:** `VisitTrackingFilter.doFilter` persisted `Visit` rows without `try/catch` (meaning a transient DB error would fail an otherwise valid page render) and recorded HTTP 404/500 responses as visits.
- **File & Method:**
  - `src/main/java/com/carejourney/filter/VisitTrackingFilter.java` (`doFilter(...)`, `shouldIgnore(String)`)
- **Recommended Fix:** Skip `/health` and responses with status `>= 400`, and wrap persistence in `try/catch` with a warning log.
- **Fixed:** **Yes.** Verified by `Phase10ProductionAuditTests.healthEndpointReturnsUpWithoutPollutingVisits()` and `regionAndCurrencyCookiesAreHttpOnlyAnd404DoesNotTrackVisit()`.
- **Remaining Manual Verification:** None.

---

### Issue 6: Defensive Filename Sanitization & Cache Header on Medical Report Download
- **Severity:** **Medium**
- **Status:** **PASS** (Fixed & Verified)
- **Evidence:** `AdminPatientController.downloadMedicalReport` passed `pr.getReportPath()` directly into `Content-Disposition` without stripping non-filename characters or setting `Cache-Control: no-store`.
- **File & Method:**
  - `src/main/java/com/carejourney/controller/AdminPatientController.java` (`downloadMedicalReport(Long)`)
- **Recommended Fix:** Normalize filename via `Paths.get(...).getFileName()`, sanitize characters, and set `CacheControl.noStore()`.
- **Fixed:** **Yes.** Verified by `Phase5AdminSecurityTests.authenticatedAdminCanAccessDashboardManagePatientsDownloadReportAndExportCsv()`.
- **Remaining Manual Verification:** Confirm private medical report files are stored outside web root (`CAREJOURNEY_UPLOAD_DIR=./uploads` or dedicated volume) and backed up with MySQL.

---

### Issue 7: Missing Validation in `AdminSettingsController.updateContact`
- **Severity:** **Medium**
- **Status:** **PASS** (Fixed & Verified)
- **Evidence:** `AdminSettingsController.updateContact` accepted blank `whatsappNumber` or malformed `supportEmail` without server-side validation, and `admin/settings.html` had no `contactError` alert banner.
- **File & Method:**
  - `src/main/java/com/carejourney/controller/AdminSettingsController.java` (`updateContact(...)`)
  - `src/main/resources/templates/admin/settings.html`
- **Recommended Fix:** Validate non-blank `whatsappNumber` (`<= 40` chars) and valid `supportEmail` (`<= 160` chars, `@` check) with `contactError` flash feedback.
- **Fixed:** **Yes.** Verified by `Phase10ProductionAuditTests.adminSettingsRejectsInvalidContactInputs()`.
- **Remaining Manual Verification:** None.

---

### Issue 8: Missing Production Defaults, Cookie Flags, Error RTL, DB Indexes & Health Probe
- **Severity:** **Medium**
- **Status:** **PASS** (Fixed & Verified)
- **Evidence:**
  - `application.properties` lacked explicit error message/stacktrace suppression (`server.error.include-*`), session cookie `HttpOnly`/`SameSite`/`Secure` settings, reverse-proxy forwarding (`server.forward-headers-strategy`), graceful shutdown, and HikariCP bounds.
  - `RegionService.saveCookie` set `httpOnly(false)` on `cj_region` and `cj_currency` even though no client JS reads them.
  - `Hospital`, `PatientRequest`, and `Visit` lacked explicit `@Index` definitions on frequent filter/sort columns.
  - `error/404.html` and `error/500.html` hardcoded `lang="en" dir="ltr"`.
  - No readiness endpoint existed for load balancer health monitoring.
- **Files & Methods:**
  - `src/main/resources/application.properties`
  - `src/main/java/com/carejourney/service/RegionService.java` (`saveCookie(...)`)
  - `src/main/java/com/carejourney/entity/Hospital.java`, `PatientRequest.java`, `Visit.java`
  - `src/main/resources/templates/error/404.html`, `src/main/resources/templates/error/500.html`
  - `src/main/java/com/carejourney/controller/HealthController.java` (`health()`)
- **Fixed:** **Yes.** Verified by `Phase10ProductionAuditTests` and `mvn clean package`.
- **Remaining Manual Verification:** Set `COOKIE_SECURE=true` behind HTTPS/TLS in production and probe `GET /health` against live MySQL 8.

---

### Issue 9: In-Memory Filtering / Non-Paginated Admin Lists & Lazy Collections in Public Finder
- **Severity:** **Medium**
- **Status:** **PASS (Documented Architecture Limitation)**
- **Evidence:**
  - `AdminPatientService.findFiltered` and `AdminHospitalService.searchHospitals` load all rows via `findAllByOrderBy...()` and filter in Java without Spring Data `Pageable`.
  - `HospitalService.findHospitalsForCity` loads `Hospital` rows by city (`findByCityIdAndStatusOrderByNameAsc`) and accesses `h.getFacilities()` and `h.getPhotos()` inside the loop (triggers lazy queries per hospital in the selected city). Note: `AdminMapController` (`/admin/map`) already uses a single-query `AdminMapHospitalDto` projection with zero lazy loads.
  - `GlobalViewAttributes` (`@ControllerAdvice`) executes `@ModelAttribute` lookups on JSON REST endpoints too.
- **Files & Methods:**
  - `src/main/java/com/carejourney/service/AdminPatientService.java` (`findFiltered(...)`)
  - `src/main/java/com/carejourney/service/AdminHospitalService.java` (`searchHospitals(...)`)
  - `src/main/java/com/carejourney/service/HospitalService.java` (`findHospitalsForCity(...)`)
  - `src/main/java/com/carejourney/controller/GlobalViewAttributes.java`
- **Recommended Fix:** Introduce Spring Data `Pageable` + JPA `Specification` queries on `/admin/patients` and `/admin/hospitals`, and fetch-join/batch-fetch `facilities` & `photos` in `HospitalService.findHospitalsForCity` when hospital catalog scales beyond a few hundred entries.
- **Fixed:** **No** (intentionally deferred to avoid broad controller/UI pagination refactoring outside scope; `/admin/map` already uses single-query projection).
- **Remaining Manual Verification:** Monitor query latency once catalog/enquiry volume exceeds ~500 hospitals or ~2,000 requests.

---

### Issue 10: Live External Integrations & Target Production Infrastructure
- **Severity:** **Medium** (Operational Verification Gap)
- **Status:** **NOT VERIFIED** (in automated offline/H2 test suite)
- **Evidence:**
  - Automated tests run against H2 in MySQL compatibility mode (`src/test/resources/application.properties`) and use `MockRestServiceServer` with `carejourney.geoapify.base-url=http://127.0.0.1:1/disabled-in-tests` and `carejourney.exchange-rate.api-url=http://127.0.0.1:1/disabled-in-tests` so no real Geoapify credits or external networks are touched.
  - Hibernate `spring.jpa.hibernate.ddl-auto` defaults to `update` for quick setup rather than `validate` + Flyway/Liquibase migrations.
- **Files:** `src/main/resources/application.properties`, `src/test/resources/application.properties`, `README.md`
- **Recommended Fix:** Execute pre-production smoke tests on staging against MySQL 8 with `JPA_DDL_AUTO=validate` (after schema initialization), HTTPS/TLS reverse proxy (`COOKIE_SECURE=true`), and a restricted `GEOAPIFY_API_KEY`.
- **Fixed:** **Documented** in `README.md` and `EXPLANATION.md` (including MySQL + `uploads/` backup/restore commands).
- **Remaining Manual Verification:**
  1. Start against MySQL 8 and verify schema creation + `DataInitializer` idempotency.
  2. Perform 1 live `/api/locations/search` lookup and 1 live `/api/hospitals/{slug}/nearby-stays` lookup with a real `GEOAPIFY_API_KEY`, then verify a second identical request hits `location_cache` / `places_cache` without spending credits.
  3. Verify `GET /health` returns `{"status":"UP","database":"UP"}` behind TLS with `COOKIE_SECURE=true`.

---

## Audit Verification Checklist by Area

| Area | Check | Result | Evidence / Notes |
|---|---|---|---|
| **Security** | `/admin/**` & `/api/locations/**` restricted to `ROLE_ADMIN` | **PASS** | `SecurityConfig.securityFilterChain`; verified by `Phase5AdminSecurityTests`, `Phase9Part3CAdminLocationPickerTests`, `Phase9Part5AdminMapDashboardTests`. |
| **Security** | CSRF enabled on forms & admin POSTs | **PASS** | Default Spring Security CSRF enabled; verified across `Phase4`/`Phase5`/`Phase8Part2` tests. |
| **Security** | Brute-force lockout (5 attempts -> 15 min) | **PASS** | `AdminAuthEventListener` + `AdminUserDetailsService`; verified by `Phase5AdminSecurityTests.fiveFailedLoginsLockAccountForFifteenMinutes()`. |
| **Security** | Quote rate limit (5/hour/IP) + honeypot | **PASS** | `RateLimitFilter` + `QuoteController`; verified by `Phase4QuoteAndVisitTests`. |
| **Security** | Security headers (CSP, X-Frame-Options, nosniff, Referrer-Policy) | **PASS** | `SecurityConfig`; verified by `Phase7HardeningTests.securityHeadersAndNoStoreAreApplied()`. |
| **Security** | Medical report extension/MIME/magic-byte & traversal protection | **PASS** | `FileStorageService.storeMedicalReport`, `storeHospitalMedia`, `loadMedicalReportAsResource`; verified by `Phase4` & `Phase10ProductionAuditTests`. |
| **Security** | No API keys or secrets in templates, JS, or logs | **PASS** | `GeoapifyClient.redactSecrets`; verified across `Phase9Part3C`, `Phase9Part4`, `Phase9Part5` tests. |
| **Privacy** | Enquiries & reports remain exclusively in CareJourney | **PASS** | `QuoteService` saves to `patient_requests` / `patient_request_hospitals` & private `CAREJOURNEY_UPLOAD_DIR` only. Zero hospital email/WhatsApp/webhook/API forwarding code exists. |
| **Privacy** | Public pages & `/admin/map` never expose private desk contacts or patient PII | **PASS** | Verified in `PublicPagesController`, `HospitalApiController`, `AdminMapHospitalDto`, `Phase9Part4` & `Phase9Part5` tests. |
| **Geoapify** | Geocoding & Places pipelines, SHA-256 `LocationCache`/`PlacesCache`, `CreditGuard` daily budget & reserve, concurrency | **PASS (Mocked)** / **NOT VERIFIED (Live HTTP)** | Verified with `MockRestServiceServer` in `GeoapifyGeocodingTests` (10 tests) & `Phase9Part4PublicMapsAndNearbyStaysTests` (6 tests). Live API key verification remains manual. |
| **Frontend** | All public & admin pages, maps, nearby stays, error pages, SVG assets | **PASS** | All templates and static SVGs/JS verified; `error/404.html` & `error/500.html` updated for RTL. |
| **Multilingual** | EN / FR / AR parity & RTL layout | **PASS** | Python key audit confirmed 229/229 keys in `en`, `fr`, `ar` with 0 missing keys; RTL verified in `CareJourneyApplicationTests`, `Phase8Part2`, `Phase9Part4`. |
| **Testing** | Full clean build & test execution | **PASS** | `mvn clean test && mvn clean package` passed **69 / 69** tests (`0` failures, `0` errors, `0` skipped). |
