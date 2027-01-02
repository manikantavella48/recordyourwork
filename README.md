# RecordYourWork

**Smart Daily Planner & Hourly Productivity Tracker (All Phases 1–10)**

RecordYourWork is a multi-user, multi-platform productivity application across **Web**, **Windows Desktop (Tauri)**, and **Android (Java)**, backed by a **Java Spring Boot 3 REST API** and **MySQL 8 / Flyway** (with an `h2` local development profile).

## Implemented Phases & Modules (M01–M13)
- **Phase 1 — Foundation**: Multi-platform repository, MySQL schema & Flyway migrations (`V1`–`V4`), Docker Compose, Nginx, backup scripts.
- **Phase 2 — Authentication & UI/UX**: Multi-user registration, BCrypt(12), JWT access + rotating `HttpOnly` refresh tokens, rate-limiting, email verification, password reset, profile & settings.
- **Phase 3 — Hourly Timetable & Activity Recording**: DST-aware dynamic 24-hour timetable, live timezone clock (`Asia/Kolkata` default), overlap validation, 5 status lifecycles, optimistic locking, copy-day, search.
- **Phase 4 — Hourly Notification Engine**: Scheduled/on-demand end-of-hour & missed-hour reminders, duplicate prevention, delivery state history, registered devices, browser notifications & Android `HourlyReminderWorker`.
- **Phase 5 — Notes & Calendar**: Activity notes, searchable My Notes directory, daily goals/notes, Weekly & Monthly calendar views.
- **Phase 6 — Productivity Reports**: Six report periods (`DAILY`, `WEEKLY`, `MONTHLY`, `QUARTERLY`, `HALF_YEARLY`, `YEARLY`), category & trend visualizations, period comparison, and **PDF / Excel (.xlsx) / CSV** exports.
- **Phase 7 — Android & Windows Clients**: Windows Tauri v2 desktop wrapper (`desktop/`) and Java Android client (`android/`) with Room, Retrofit, WorkManager sync, and Insights tab.
- **Phase 8 — Offline & Cloud Sync**: IndexedDB / Room local storage, durable sync queue, idempotency, backoff retries, and conflict resolution.
- **Phase 9 — Goals & Habits**: Personal target tracking + recurring habits with daily logs and streak calculations.
- **Phase 10 — Administration & Backup**: `ADMIN`-only overview/user management/audit logs (without exposing private user notes) and personal JSON backup export.
- **Phase 11 — Role-Based Faculty Work Hour Management System**: Complete institutional ERP RBAC (`ADMIN`, `PRINCIPAL`, `HOD`, `FACULTY`) with department management, single-HOD/faculty history tracking, faculty transfers preserving historical reporting, non-overlapping actual work-hour calculations, role-specific dashboards, and scoped Excel/PDF/CSV reporting.

## Quick Start
```powershell
# Start both Backend (H2 profile) and Web UI + API Proxy:
powershell -ExecutionPolicy Bypass -File .\start-dev.ps1 -ApiPort 8085 -WebPort 3000
```
Open `http://localhost:3000`.

### Seeded Local Development Accounts (`h2` profile, password: `FacultyPass1!`)
- **ADMIN**: `admin@recordyourwork.edu`
- **PRINCIPAL**: `principal@recordyourwork.edu`
- **HOD (CSE)**: `hod.cse@recordyourwork.edu`
- **HOD (Data Engineering)**: `hod.de@recordyourwork.edu`
- **FACULTY (CSE)**: `faculty.cse@recordyourwork.edu`
- **FACULTY (Data Engineering)**: `faculty.de@recordyourwork.edu`

## Free Cloud Deployment (GitHub + TiDB Cloud + Render)
See [CLOUD_DEPLOY.md](./CLOUD_DEPLOY.md) for zero-cost deployment instructions using `render.yaml`, `Dockerfile`, and a forever-free TiDB Cloud Starter database.

## Running Tests
- **Backend JUnit / MockMvc**: `cd backend && mvn test`
- **Web JS tests**: `cd web && node --test tests\*.test.js`
