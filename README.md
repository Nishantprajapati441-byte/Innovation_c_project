# CareJourney India

A medical and leisure tourism web platform built with **Java 17, Spring Boot 3, Thymeleaf, Bootstrap 5 (LTR + RTL), Leaflet + OpenStreetMap, Geoapify (server-side cached), and MySQL 8**. International patients can choose their region (`Africa`, `Middle East`, `USA/UK`, `India's neighbours`), view hospital prices converted from INR into their local currency, compare home-country costs, view hospital locations & nearby accommodations, explore recovery-friendly sightseeing and stays, and submit centralized quote requests with private medical report uploads.

---

## 1. Prerequisites

- **JDK 17+** (tested with Java 17 bytecode release)
- **Apache Maven 3.9+**
- **MySQL 8** running locally (or PostgreSQL if you swap the JDBC URL and driver)

---

## 2. Database Setup (MySQL 8)

Create the `carejourney` database in MySQL:

```sql
CREATE DATABASE carejourney
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;
```

Hibernate JPA (`spring.jpa.hibernate.ddl-auto=update`) automatically creates and updates all tables on startup (`hospitals` with `latitude`/`longitude`/`formatted_address`, `location_cache`, `places_cache`, `geoapify_daily_usage`, `supported_countries`, `patient_request_hospitals`, `admin_audit_logs`, etc.). `DataInitializer` idempotently seeds cities, all 32 categorized treatments, facilities, 6 sample hospitals, city tours, recovery stays, home-country costs, fallback exchange rates, supported countries, and the initial admin account.

> **Note on Sample Data**: Seeded hospitals and placeholder tariffs are clearly tagged as `SAMPLE DATA` in the public finder and admin panel so you can replace them with verified hospital profiles.

---

## 3. Environment Variables & Safe Geoapify Configuration

See [`src/main/resources/application-example.properties`](src/main/resources/application-example.properties) for all supported variables. Export them before starting the app or place local overrides in gitignored `application-local.properties` (never commit real passwords or API keys):

```bash
export DB_URL="jdbc:mysql://localhost:3306/carejourney?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
export DB_USERNAME="root"
export DB_PASSWORD="your_mysql_password"

export ADMIN_EMAIL="admin@carejourney.in"
export ADMIN_PASSWORD="Care@Journey#2026"

export CAREJOURNEY_UPLOAD_DIR="./uploads"
export CAREJOURNEY_WHATSAPP_NUMBER="+919800000000"
export CAREJOURNEY_SUPPORT_EMAIL="care@carejourney.in"

# Optional: Geoapify Geocoding & Nearby Accommodation (strictly server-side)
export GEOAPIFY_ENABLED="true"
export GEOAPIFY_API_KEY="your_geoapify_api_key"
export GEOAPIFY_DAILY_CREDIT_BUDGET="2500"
export GEOAPIFY_EMERGENCY_RESERVE_CREDITS="500"
```

> **Important Security Steps**:
> 1. Log in to `/admin/login` with `ADMIN_EMAIL` / `ADMIN_PASSWORD` and **change the default admin password immediately** under **Settings & Password** (`/admin/settings`).
> 2. Never put `GEOAPIFY_API_KEY` in client JavaScript, Thymeleaf templates, or committed `.properties` files. `CreditGuard` enforces a daily budget (`2500` out of `3000` with `500` emergency reserve) alongside MySQL `location_cache` (7-day TTL) and `places_cache` (24-hour TTL).

### Switching to PostgreSQL

The JPA layer uses standard annotations and database-neutral JPQL. To switch to PostgreSQL, add the PostgreSQL JDBC dependency in `pom.xml` and change `DB_URL` to `jdbc:postgresql://localhost:5432/carejourney` with your PostgreSQL credentials.

---

## 4. Running Locally

```bash
mvn spring-boot:run
```

- **Public Site**: `http://localhost:8080`
- **Admin Login**: `http://localhost:8080/admin/login`
- **Admin Map Dashboard**: `http://localhost:8080/admin/map` (requires `ROLE_ADMIN`)

Run the automated test suite (uses in-memory H2 in MySQL compatibility mode and mocked HTTP responses—no real Geoapify credits used):

```bash
mvn test
```

---

## 5. Building for Production (Executable JAR)

```bash
mvn clean package
java -jar target/carejourney-india-0.1.0.jar
```

Make sure `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `CAREJOURNEY_UPLOAD_DIR`, and (optionally) `GEOAPIFY_API_KEY` are set in the production environment.

### Production Hardening, HTTPS, Health Check & Backups

- **TLS / HTTPS & Reverse Proxy**: Terminate TLS at Nginx/ALB/Cloudflare and forward `X-Forwarded-Proto: https` (`FORWARD_HEADERS_STRATEGY=framework` is enabled). Set `COOKIE_SECURE=true` so session cookies carry the `Secure` flag over HTTPS.
- **Health Monitoring**: `GET /health` verifies JDBC database connectivity (`{"status":"UP","database":"UP"}` with HTTP `200`, or HTTP `503` if the database is unreachable) without polluting visitor analytics.
- **Database Migration Strategy**: After initial schema creation, set `JPA_DDL_AUTO=validate` in production and apply schema changes through reviewed SQL migrations (e.g., Flyway/Liquibase or DBA-reviewed DDL).
- **Backup & Restore**:
  - **MySQL**: Schedule daily `mysqldump --single-transaction --routines --triggers carejourney > carejourney-$(date +%F).sql` encrypted off-host; test restore with `mysql carejourney < backup.sql`.
  - **Private Uploads (`CAREJOURNEY_UPLOAD_DIR`)**: Back up `./uploads/medical-reports` and `./uploads/hospital-media` alongside database backups so patient report links stay consistent across restores.

---

## 6. Verification Checklist

1. **Regions, Language & RTL**:
   - Open `http://localhost:8080` and switch Region to **Middle East** -> page switches to Arabic (`dir="rtl"`), loads `bootstrap.rtl.min.css`, sets currency to `AED`, and highlights Halal Food / Prayer Room / Interpreters / Female Doctors.
   - Switch Region to **Africa** -> English (with French option in the language menu) and currencies `NGN`, `KES`, `ZAR`, `USD`.
2. **City-First Hospital Finder & Listing Map (`/hospitals`)**:
   - Confirm `"Select a city to see hospitals, prices and categories."` is shown until a city is selected.
   - Select **Delhi** -> comparison table renders converted prices + INR in small text, highlights the selected treatment column, sorts low-to-high, displays `"You save X%"` comparison bars, lists In-City / Out-of-City tours, and toggles **"Show Map View"** with Leaflet markers for mapped hospitals.
3. **Public Hospital Detail Map & Nearby Stays (`/hospitals/{slug}`)**:
   - Mapped hospitals display an interactive Leaflet map and nearby accommodation cards (`GET /api/hospitals/{slug}/nearby-stays`) with radius selector (`2/5/10/25 km`) and zero exposure of private hospital desk contacts or Geoapify API keys.
   - Hospitals without coordinates render a clean fallback message without broken map containers.
4. **Centralized Quote Request & Private Upload (`/quote`)**:
   - Submit an empty form -> Bean Validation errors appear.
   - Submit with valid details, up to 3 preferred hospitals, and a PDF/JPG/PNG (`<= 10 MB`) -> saved exclusively in CareJourney MySQL + private disk storage (`uploads/medical-reports`); uploading `.exe` is rejected; 6th submission within an hour returns HTTP `429`. Never forwarded to hospitals.
5. **Admin Auth, Dashboard, Patients & Audit (`/admin/**`)**:
   - Visiting `/admin/dashboard` or `/admin/map` or `/api/locations/search` unauthenticated redirects to `/admin/login` (and returns `403` for non-admin roles).
   - 5 wrong password attempts lock the account for 15 minutes.
   - Sign in -> inspect Chart.js dashboard, patient details, private medical report downloads, CSV export, and `/admin/audit`.
6. **9-Step Hospital Wizard & Location Picker (`/admin/hospitals`)**:
   - In Step 1, search an address via `/api/locations/search` (`LocationCache` + `CreditGuard`), click **Select**, or click/drag on the Leaflet map to fine-tune coordinates, and save. Verify coordinates persist and appear in edit mode.
7. **Admin Map Dashboard (`/admin/map`)**:
   - Verify Leaflet map displays all hospitals with valid coordinates, styled distinctly by `PUBLISHED` vs `DRAFT`.
   - Test filters: **City**, **Status**, **With Coordinates / Without Coordinates**, and **Search**; confirm marker count, table rows, and empty state update cleanly.
   - Click **Inspect Stays** on a mapped hospital -> reuses `GeoapifyPlacesService`, `PlacesCache`, and `CreditGuard` to show nearby accommodations without patient PII, private desk contacts, or booking/payment controls.
8. **Live Updates**:
   - Keep `/hospitals?city=delhi` open while toggling a Delhi hospital's status in `/admin/hospitals` -> public table updates within 20 seconds without a manual reload.
   - Keep `/admin/dashboard` open while submitting `/quote` in another tab -> live badge and toast appear automatically.
