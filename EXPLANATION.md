# CareJourney India — Architecture & Engineering Explanation Guide

CareJourney India is a monolithic, layered **Spring Boot 3 (Java 17)** web application that helps international patients compare accredited Indian hospitals by city, review estimated treatment costs in their home currency, explore recovery stays and sightseeing tours, view public hospital locations and nearby accommodations, and submit secure quote requests with optional medical reports.

---

## 1. Overall CareJourney Architecture

The codebase under `src/main/java/com/carejourney` is separated into clear single-responsibility layers:

1. **`filter/` (Servlet Filters)**: Intercept HTTP requests before/after controllers.
   - `RateLimitFilter` limits `POST /quote` to 5 submissions per hour per IP.
   - `VisitTrackingFilter` records anonymous public page views (`region`, `language`, `currency`, `path`, `createdAt` — never raw IPs).
2. **`config/` (Configuration & Startup)**:
   - `SecurityConfig` configures Spring Security, BCrypt password hashing, CSRF protection, security headers (CSP allowing Leaflet CDN & OpenStreetMap tiles, `X-Frame-Options: SAMEORIGIN`, `Referrer-Policy`), `/admin/**` authorization (`ROLE_ADMIN`), and `/api/locations/**` (`ROLE_ADMIN`).
   - `GeoapifyProperties` binds typed `@ConfigurationProperties(prefix = "carejourney.geoapify")` settings for Geocoding, Places, caching TTLs, usage timezone, and `CreditGuard` daily budgets.
   - `LocaleConfig` & `WebConfig` handle `en`/`fr`/`ar` (RTL) cookie localization and serve only public `hospital-media` uploads.
   - `DataInitializer` (`CommandLineRunner`) idempotently seeds cities, all 32 categorized treatments across 11 `TreatmentCategory` groups, facilities, 6 sample hospitals, city tours, stays, sample home-country costs, fallback exchange rates, supported countries, and the initial admin user.
3. **`controller/` (Presentation / MVC + REST)**:
   - Public MVC controllers (`HomeController`, `PublicPagesController`, `QuoteController`, `RegionCurrencyController`) render server-side Thymeleaf HTML views.
   - Admin MVC controllers (`AdminDashboardController`, `AdminHospitalController`, `AdminMapController`, `AdminPatientController`, `AdminTourController`, `AdminCatalogController`, `AdminCountryController`, `AdminVisitorController`, `AdminAuditController`, `AdminSettingsController`) serve `/admin/**`.
   - REST endpoints:
     - Public: `HospitalApiController` (`GET /api/hospitals`, `GET /api/hospitals/options`, `GET /api/comparison`, `GET /api/tourism`, `GET /api/addons`, `GET /api/hospitals/{slug}/nearby-stays`).
     - Admin-only: `LocationSearchController` (`GET /api/locations/search`) and `AdminMapController` (`GET /admin/map/hospitals/{id}/nearby-stays`).
4. **`service/` (Business Logic & Transactions)**:
   - Core domain & pricing: `RegionService`, `CountryRegionMapper`, `CurrencyService`, `PriceProvider` / `DatabasePriceProvider`, `HospitalService`, `QuoteService`, `FileStorageService`.
   - Admin & real-time: `AdminHospitalService`, `AdminPatientService`, `AdminAnalyticsService`, `AdminCatalogService`, `AdminTourService`, `AdminAuditService`, `AdminSseService`, `AdminUserDetailsService`.
   - Geoapify & Caching: `GeoapifyClient`, `GeoapifyGeocodingService`, `GeoapifyPlacesService`, `LocationCacheService`, `CreditGuard`.
5. **`repository/` (Data Access)**:
   - 18 Spring Data JPA interfaces extending `JpaRepository` using database-neutral JPQL queries and lightweight DTO projections (such as `HospitalRepository.findAllForAdminMap()` returning `AdminMapHospitalDto` without loading lazy associations).
6. **`entity/` & `dto/` (Domain Model & Transfer Objects)**:
   - JPA entities mapped with Hibernate ORM to MySQL 8 tables, plus form/API DTOs validated with Jakarta Bean Validation.
7. **`scheduler/` (Background Jobs)**:
   - `ExchangeRateJob` refreshes currency conversion rates every 24 hours via `@Scheduled`.

### Request Flow

```
Browser (HTML / Bootstrap 5 / Leaflet / Vanilla JS fetch)
   │
   ▼
Servlet Container (Embedded Tomcat)
   ├── RateLimitFilter (blocks >5 POST /quote per hour per IP)
   ├── Spring Security FilterChain (ROLE_ADMIN on /admin/** & /api/locations/**, CSRF, CSP)
   ├── LocaleChangeInterceptor (?lang=en|fr|ar -> sets cj_lang cookie & RTL flag)
   ├── VisitTrackingFilter (logs public GET visit without raw IP)
   │
   ▼
DispatcherServlet -> Controller
   ├── Public Pages & Finder (/hospitals, /hospitals/{slug}, /api/hospitals, /api/hospitals/{slug}/nearby-stays)
   ├── Quote Submission (/quote -> CareJourney MySQL + private disk storage only)
   └── Admin Portal (/admin/hospitals, /admin/map, /api/locations/search, /admin/map/hospitals/{id}/nearby-stays)
   │
   ▼
Service Layer (@Transactional + Cache & CreditGuard)
   ├── HospitalService / AdminHospitalService (auto-category, coordinate validation)
   ├── GeoapifyGeocodingService -> LocationCacheService (LocationCache) -> CreditGuard -> GeoapifyClient
   └── GeoapifyPlacesService -> LocationCacheService (PlacesCache) -> CreditGuard -> GeoapifyClient
   │
   ▼
Spring Data JPA Repository -> Hibernate ORM -> JDBC -> MySQL 8 (carejourney)
```

---

## 2. Hospital Entity and Geographic Fields

`com.carejourney.entity.Hospital` (`hospitals` table) stores both descriptive and geographic fields:

- `address` (`VARCHAR(500)`, non-null): Primary street address entered by admin.
- `formatted_address` (`VARCHAR(500)`, nullable): Standardized address returned by Geoapify Geocoding (or curated by admin). Public map displays `formattedAddress` when present, falling back to `address`.
- `latitude` (`DECIMAL(10, 7)`, nullable): WGS84 latitude (`-90` to `90`).
- `longitude` (`DECIMAL(10, 7)`, nullable): WGS84 longitude (`-180` to `180`).
- `map_url` (`VARCHAR(500)`, nullable): Optional external map link.
- `status` (`HospitalStatus`: `DRAFT` or `PUBLISHED`).
- `category` (`HospitalCategory`: `PREMIUM`, `STANDARD`, `VALUE`), always auto-computed by `Hospital.computeCategory(jciAccredited, nabhAccredited, rating)` on `@PrePersist`, `@PreUpdate`, setters, and DTO projections:
  - `PREMIUM` if `jciAccredited == true`
  - `STANDARD` if `nabhAccredited == true` and `rating >= 4.5`
  - `VALUE` otherwise

**Coordinate validation**: Both `AdminHospitalService.saveHospitalWizard` and `AdminMapHospitalDto.isValidCoordinatePair` enforce that `latitude` and `longitude` are provided as a complete pair (`null/null` allowed for unmapped hospitals; half-pairs rejected) and fall strictly within `[-90, 90]` and `[-180, 180]`.

---

## 3. Geoapify Geocoding Integration

Geocoding is strictly **admin-only** and server-side:

1. **Endpoint**: `LocationSearchController` exposes `GET /api/locations/search?address=...`, restricted to `ROLE_ADMIN` in `SecurityConfig` so CareJourney never acts as a public geocoding proxy.
2. **Service (`GeoapifyGeocodingService`)**:
   - Normalizes and validates query length (3–300 characters, no control characters).
   - Deduplicates concurrent identical requests in-flight using `ConcurrentHashMap<String, CompletableFuture<SearchOutcome>>`.
   - Checks `LocationCacheService.findValidEntry(cacheKey)` first; on cache hit, increments `CreditGuard.recordCacheHit()` and returns immediately with **0 external credits spent**.
   - On cache miss, verifies `properties.hasApiKey()`, reserves 1 credit atomically via `CreditGuard.tryReserveCredit(GeoapifyOperation.GEOCODE)`, and invokes `GeoapifyClient.geocodeAddress(normalizedAddress)` (`GET /v1/geocode/search?text=...&limit=1&apiKey=...`).
   - Persists only valid, non-empty coordinate results to `location_cache`. Never caches timeouts, HTTP errors, or empty results.
   - `GeoapifyGeocodingService.populateMissingCoordinates(Hospital)` is available for backfilling coordinates only when `latitude`/`longitude`/`formattedAddress` are absent.
3. **Key Protection**: `GeoapifyClient` uses Spring `RestClient` with explicit connect/read timeouts (`3000 ms` / `5000 ms` default) and `redactSecrets(...)` strips `apiKey=...` from any exception messages or logs. The API key never reaches Thymeleaf HTML or static JS.

---

## 4. Geoapify Places Integration

Nearby accommodation discovery reuses one unified server-side integration (`GeoapifyPlacesService` + `GeoapifyClient.searchNearbyAccommodation`):

- **Upstream API**: Queries Geoapify Places API v2 (`GET /v2/places`) with categories `accommodation.hotel,accommodation.guest_house,accommodation.apartment,accommodation`, `filter=circle:<lon>,<lat>,<radiusMeters>`, `bias=proximity:<lon>,<lat>`, and bounded `limit` (up to `20`). Notice Geoapify's `circle:` and `proximity:` parameters require `lon,lat` order.
- **Public & Admin Reuse**:
  - Public: `GET /api/hospitals/{slug}/nearby-stays?radiusKm=...` (published hospitals only; `404` for drafts).
  - Admin: `GET /admin/map/hospitals/{id}/nearby-stays?radiusKm=...` (`ROLE_ADMIN` protected; works for both published and draft hospitals with valid coordinates).
- **Data Hygiene**:
  - Maps only public provider metadata (`name`, `categoryCode` [`HOTEL`, `SERVICED_APARTMENT`, `GUEST_HOUSE`, `ACCOMMODATION`], `address`, `distanceKm`, `latitude`, `longitude`, sanitized `http`/`https` `websiteUrl`).
  - Never invents prices, star ratings, phone numbers, or booking availability, and blocks `javascript:`/`data:` URLs via `sanitizeHttpUrl`.

---

## 5. LocationCache Architecture (`LocationCache` & `PlacesCache`)

`LocationCacheService` manages two MySQL-backed tables to minimize external Geoapify API calls:

1. **`location_cache` (`LocationCache`)**:
   - `cache_key`: SHA-256 hex of lowercase normalized address query (`unique`, `length=64`).
   - Stores `normalized_query`, `formatted_address`, `latitude`, `longitude`, `provider` (`GEOAPIFY`), `hit_count`, `created_at`, `last_accessed_at`, `expires_at`.
   - Default TTL: `168` hours (7 days), configurable via `GEOAPIFY_CACHE_EXPIRATION_HOURS`.
2. **`places_cache` (`PlacesCache`)**:
   - `cache_key`: SHA-256 hex of `places:<lat_4dp>,<lon_4dp>:r=<radiusKm>km:limit=<maxResults>`. Rounding coordinates to 4 decimal places (~11 m precision) avoids cache fragmentation across minor rounding differences.
   - Stores `query_summary`, serialized JSON `payload_json` (`LONGTEXT`), `hit_count`, `created_at`, `last_accessed_at`, `expires_at`.
   - Default TTL: `24` hours, configurable via `GEOAPIFY_PLACES_CACHE_EXPIRATION_HOURS`.
3. **Concurrency & Transaction Safety**:
   - Reads and upserts execute inside `TransactionTemplate` with `PROPAGATION_REQUIRES_NEW` and a `writeLock`, gracefully retrying on `DataIntegrityViolationException` if concurrent writers race.
   - Expired entries (`!expiresAt.isAfter(now)`) are ignored and can be purged via `LocationCacheService.purgeExpiredEntries()`.

---

## 6. CreditGuard and Daily Budget Calculation

`CreditGuard` (`geoapify_daily_usage` table) enforces an internal conservative ceiling so the application never exhausts the Geoapify daily quota unexpectedly:

- **Timezone Alignment**: Daily counters are bucketed by `LocalDate` in `carejourney.geoapify.usage-timezone` (default `Asia/Kolkata`).
- **Effective Daily Budget Formula** (`GeoapifyProperties.effectiveDailyBudget()`):
  $$\text{effectiveDailyBudget} = \max\Big(0,\; \min\big(\text{dailyCreditBudget},\; \text{providerDailyLimit} - \text{emergencyReserveCredits}\big)\Big)$$
  With defaults (`providerDailyLimit = 3000`, `dailyCreditBudget = 2500`, `emergencyReserveCredits = 500`):
  $$\min(2500, 3000 - 500) = 2500\text{ credits/day}$$
  leaving **500 credits** untouched as an emergency reserve.
- **Operation-Specific Credit Costing** (`GeoapifyProperties.getCreditCost(GeoapifyOperation)`):
  - `GEOCODE`: `creditsPerGeocode` (default `1` credit per request).
  - `PLACES`: $\max(\text{creditsPerPlaces},\; \lceil \text{maxResults} / 20.0 \rceil \times \text{creditsPer20Results})$ — e.g. `maxResults = 10` costs `1` credit; `maxResults = 25` costs `2` credits.
- **Atomic Reservation**: `tryReserveCredit(operation)` runs in a synchronized `PROPAGATION_REQUIRES_NEW` transaction. If `estimatedCreditsUsed + cost > effectiveDailyBudget`, it increments `blockedRequests` and returns `allowed = false` **before** any outbound HTTP call occurs.
- **Usage Telemetry**: Tracks `totalRequests`, `cacheHits`, `successfulExternalRequests`, `failedRequests`, `blockedRequests`, `estimatedCreditsUsed`, `geocodeCreditsUsed`, and `placesCreditsUsed`, alongside an explicit disclaimer that these are application-side estimates.

---

## 7. Admin Hospital Location Picker

Embedded in Step 1 of the 9-step Hospital Wizard (`templates/fragments/admin-location-picker.html` + `static/js/admin-location-picker.js`):

- **Address Search**: Typing or clicking **"Use Full Address"** / **"Search Location"** calls `GET /api/locations/search?address=...` (server-side proxy through `LocationCache` + `CreditGuard`).
- **Apply Suggestion**: Clicking **"Select"** populates `formattedAddress`, `latitude`, and `longitude` hidden/visible fields and moves the draggable Leaflet marker.
- **Manual Fine-Tuning**: Admins can click anywhere on the Leaflet map, drag the pin (`dragend`), or edit `latitude`/`longitude` inputs directly (range-checked to `[-90, 90]` and `[-180, 180]`), and CareJourney preserves those manual coordinates on save without overwriting them.
- **Visibility Reflow**: Fires `carejourney:stepShown` when Step 1 is displayed so `map.invalidateSize()` renders tiles properly.

---

## 8. Public Hospital Maps

- **Hospital Detail Map (`/hospitals/{slug}`)** (`templates/public/hospital-detail.html` + `static/js/hospital-detail-map.js`):
  - When valid `latitude` and `longitude` exist, initializes a Leaflet map centered on the hospital with OpenStreetMap tiles, a hospital marker + popup (`name` and `publicAddress` only), and a direct OpenStreetMap external link.
  - When coordinates are missing (`null`), renders `#hospital-map-fallback` cleanly without mounting an empty Leaflet map or throwing JS errors.
- **Hospital Listing Map (`/hospitals`)** (`templates/public/hospitals.html` + `static/js/hospital-finder.js`):
  - Provides an optional **"Show Map View"** toggle (`#finder-map-toggle`) that displays Leaflet markers for all filtered `PUBLISHED` hospitals having coordinates, fits bounds, refreshes on filter changes / 20s polling, and shows a localized empty message when no matching hospitals have coordinates.

---

## 9. Nearby Stays Feature

On `/hospitals/{slug}`, `#nearby-stays-card` pairs with `hospital-detail-map.js`:

- Fetches `GET /api/hospitals/{slug}/nearby-stays?radiusKm=<2|5|10|25>` asynchronously after page load.
- Renders sorted closest-first cards (name, category badge, distance km, public address, coordinates, sanitized official website link if available, and **"Show on map"** button that pans and opens the stay's gold Leaflet circle marker).
- Displays clear provider attribution (`Geoapify` + `OpenStreetMap contributors`) and explicitly notes that CareJourney does not handle hotel bookings, room availability, or unverified pricing.

---

## 10. Admin Map Dashboard (`/admin/map`)

Implemented in `AdminMapController`, `AdminHospitalService.findHospitalsForAdminMap`, `templates/admin/map.html`, and `static/js/admin-map.js`:

- **Security**: Protected by `SecurityConfig` (`/admin/**` -> `ROLE_ADMIN`), linked from `fragments/admin-sidebar.html` (`Hospital Map`) and `admin/hospitals.html`.
- **Single-Query Projection**: `HospitalRepository.findAllForAdminMap()` selects `AdminMapHospitalDto` directly via `JOIN h.city`, loading **zero lazy associations** and **excluding private hospital desk contacts**.
- **Interactive Leaflet Map & Distinct Markers**:
  - `PUBLISHED` hospitals render as solid royal-blue markers (`#2563EB` fill, `#172554` border).
  - `DRAFT` hospitals render as dashed slate markers (`#94A3B8` fill, `#334155` border).
  - Nearby accommodations (on inspect) render as gold markers (`#C5A46D` fill, `#172554` border).
  - Marker popups display only hospital name, city, status, coordinates, an **Edit Hospital** link (`/admin/hospitals/{id}/edit`), and an **Inspect Stays** button.
- **Filters & Directory Table**:
  - Supports filtering by **City**, **Status** (`PUBLISHED` / `DRAFT`), **Coordinates** (`All`, `With Coordinates`, `Without Coordinates`), and live **Search** (`name`, `city`, `address`).
  - Displays live marker count, total matching count, published/draft/missing-coordinate counts, an empty state when 0 markers match, a responsive hospital table alongside/below the map, and `ResizeObserver` + `invalidateSize()` container resize handling.
- **Admin Nearby Stays Inspection**:
  - Clicking **Inspect Stays** calls `GET /admin/map/hospitals/{id}/nearby-stays?radiusKm=...`, reusing `GeoapifyPlacesService`, `PlacesCache`, and `CreditGuard` without triggering automatic bulk Geoapify requests on page load.

---

## 11. Security and Centralized Patient Enquiry Ownership

**Permanent Business Requirement** (strictly enforced across every layer):

1. **Centralized Ownership**: Patients submit all enquiries, personal details, treatment preferences, and medical reports exclusively to CareJourney (`POST /quote`). All records remain in CareJourney's MySQL database (`patient_requests`, `patient_request_hospitals`) and private filesystem (`CAREJOURNEY_UPLOAD_DIR`, outside `src/main/resources/static`).
2. **Hospitals Are Preferences Only**: `patient_request_hospitals` records up to 3 preferred hospitals (`preference_order`) for CareJourney coordinators. CareJourney never forwards enquiries, medical reports, or patient PII to hospitals via email, WhatsApp, webhooks, or APIs.
3. **No Private Desk Exposure**: Public hospital pages (`/hospitals`, `/hospitals/{slug}`, `/api/hospitals/**`) and admin map popups/JSON (`/admin/map`) never expose `deskContactName`, `deskEmail`, or `deskWhatsapp`.
4. **Zero PII to Geoapify**: Only hospital street addresses (from admins via `ROLE_ADMIN`) or hospital public coordinates + radius + limit are sent to Geoapify. Patient names, contacts, countries, notes, and medical files are never sent to Geoapify.
5. **Admin Access & Auditability**:
   - `/admin/**` and `/api/locations/**` require `ROLE_ADMIN` with BCrypt passwords, CSRF protection, and 5-attempt / 15-minute lockout (`AdminAuthEventListener`).
   - Medical report downloads go through `AdminPatientController` (`ROLE_ADMIN` + `Content-Disposition: attachment`).
   - `AdminAuditLog` records tour and patient edit/delete actions without logging deleted patient PII.
   - Any future sharing of patient data with a hospital would require explicit manual action by an authorized admin, explicit patient consent, and audit logging.

---

## 12. Database Schema Summary & Changes

All schema updates use Hibernate JPA (`spring.jpa.hibernate.ddl-auto=update`) with database-neutral types (`VARCHAR` enums):

- **`hospitals` additions**: `formatted_address VARCHAR(500)`, `latitude DECIMAL(10,7)`, `longitude DECIMAL(10,7)`.
- **`location_cache`**: `id`, `cache_key` (unique 64-char SHA-256), `normalized_query`, `formatted_address`, `latitude`, `longitude`, `provider`, `hit_count`, `created_at`, `last_accessed_at`, `expires_at` (indexed).
- **`places_cache`**: `id`, `cache_key` (unique 64-char SHA-256), `query_summary`, `payload_json` (`LONGTEXT`), `provider`, `hit_count`, `created_at`, `last_accessed_at`, `expires_at` (indexed).
- **`geoapify_daily_usage`**: `usage_date` (PK), `total_requests`, `cache_hits`, `successful_external_requests`, `failed_requests`, `blocked_requests`, `estimated_credits_used`, `geocode_credits_used`, `places_credits_used`, `updated_at`.
- **`patient_request_hospitals`**, **`supported_countries`**, **`admin_audit_logs`**: Centralized multi-hospital patient preferences, ISO country enablement/region mapping, and immutable admin audit trail.

---

## 13. Configuration and Environment Variables

All defaults live in `src/main/resources/application.properties` and are documented in `src/main/resources/application-example.properties`. Local overrides can be placed in gitignored `application-local.properties` or exported as OS environment variables:

| Variable | Purpose | Default |
|---|---|---|
| `SERVER_PORT` | HTTP server port | `8080` |
| `DB_URL` | JDBC connection URL (MySQL 8 / PostgreSQL) | `jdbc:mysql://localhost:3306/carejourney?...` |
| `DB_USERNAME` / `DB_PASSWORD` | Database credentials | `root` / empty |
| `ADMIN_EMAIL` / `ADMIN_PASSWORD` | Initial seeded `ROLE_ADMIN` account | Configured via env |
| `CAREJOURNEY_UPLOAD_DIR` | Private disk directory for medical reports | `./uploads` |
| `EXCHANGE_RATE_API_URL` | 24h INR currency exchange rate feed | `https://open.er-api.com/v6/latest/INR` |
| `GEOAPIFY_ENABLED` | Master switch for Geoapify integration | `true` |
| `GEOAPIFY_API_KEY` | Server-side Geoapify API key (never in client/git) | Empty (disabled until set) |
| `GEOAPIFY_CACHE_ENABLED` | Enable MySQL `location_cache` & `places_cache` | `true` |
| `GEOAPIFY_CACHE_EXPIRATION_HOURS` | Geocoding cache TTL (hours) | `168` |
| `GEOAPIFY_PROVIDER_DAILY_LIMIT` | Provider daily credit ceiling | `3000` |
| `GEOAPIFY_DAILY_CREDIT_BUDGET` | Target internal daily budget | `2500` |
| `GEOAPIFY_EMERGENCY_RESERVE_CREDITS` | Credits reserved for emergencies | `500` |
| `GEOAPIFY_USAGE_TIMEZONE` | Daily budget reset timezone | `Asia/Kolkata` |
| `GEOAPIFY_NEARBY_STAYS_ENABLED` | Enable nearby accommodation Places lookups | `true` |
| `GEOAPIFY_NEARBY_STAYS_RADIUS_KM` | Default search radius (km) | `5` |
| `GEOAPIFY_NEARBY_STAYS_MAX_RESULTS` | Max Places returned per search (<= 20) | `10` |
| `GEOAPIFY_PLACES_CACHE_EXPIRATION_HOURS` | Places cache TTL (hours) | `24` |

---

## 14. How to Run the Project Locally

1. **Create MySQL 8 database**:
   ```sql
   CREATE DATABASE carejourney CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
   ```
2. **Set environment variables** (or copy `src/main/resources/application-example.properties` into gitignored `application-local.properties`):
   ```bash
   export DB_URL="jdbc:mysql://localhost:3306/carejourney?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
   export DB_USERNAME="root"
   export DB_PASSWORD="your_mysql_password"
   export ADMIN_EMAIL="admin@carejourney.in"
   export ADMIN_PASSWORD="YourStrongPassword#2026"
   ```
3. **Run the application**:
   ```bash
   mvn spring-boot:run
   ```
4. Open `http://localhost:8080` (public site) and `http://localhost:8080/admin/login` (admin portal; `/admin/map` for the Admin Map Dashboard).

---

## 15. How to Configure Geoapify Safely

1. Obtain a Geoapify API key from the Geoapify dashboard and **restrict it** in Geoapify's console if possible.
2. Put the key ONLY in an environment variable (`export GEOAPIFY_API_KEY=...`) or in gitignored `application-local.properties` (`carejourney.geoapify.api-key=...`). **Never commit keys to `application.properties`, templates, or JS files.**
3. Keep `carejourney.geoapify.cache-enabled=true` and `emergency-reserve-credits=500` (with `daily-credit-budget=2500` against `provider-daily-limit=3000`) so repeated lookups hit MySQL `location_cache` / `places_cache` at zero credit cost.
4. Keep `carejourney.geoapify.places.max-results <= 20` so each Places cache miss costs only 1 credit.
5. In CI or offline development, leave `GEOAPIFY_API_KEY` unset (or `GEOAPIFY_ENABLED=false`); the app degrades gracefully with manual coordinates and fallback UI states.

---

## 16. How to Test the Project

1. **Automated Test Suite (`mvn test`)**:
   - Uses in-memory H2 in MySQL compatibility mode (`src/test/resources/application.properties`) and Spring `MockRestServiceServer` so **zero real Geoapify credits or external networks** are consumed during tests.
   - Covers: schema/seed data (`Phase2DataIntegrationTests`), public site/RTL/comparison (`Phase3PublicSiteTests`), quote validation/uploads/rate-limiting (`Phase4QuoteAndVisitTests`), admin auth/lockout/CSV (`Phase5AdminSecurityTests`), 9-step wizard/CSV import (`Phase6AdminHospitalTests`), security headers/sanitization (`Phase7HardeningTests`), tours/patients/audit (`Phase8Part1ToursTests`, `Phase8Part2PatientsAndAuditTests`), South Asia/country enablement (`Phase9CR4Part1SouthAsiaTests`), Geoapify Geocoding + `LocationCache` + `CreditGuard` (`GeoapifyGeocodingTests`), Admin Location Picker (`Phase9Part3CAdminLocationPickerTests`), Public Maps & Nearby Stays (`Phase9Part4PublicMapsAndNearbyStaysTests`), and Admin Map Dashboard (`Phase9Part5AdminMapDashboardTests`).
2. **Production Package Smoke Test**:
   ```bash
   mvn clean package
   java -jar target/carejourney-india-0.1.0.jar
   ```
3. **Manual Verification**:
   - Log in at `/admin/login`, create/edit a hospital with the Step 1 Location Picker, visit `/admin/map` to test city/status/coordinate filters and **Inspect Stays**, and inspect `/hospitals` + `/hospitals/{slug}` across EN, FR, and AR (RTL) to confirm map markers, nearby stays, and zero exposure of API keys, private desk contacts, or patient PII.
