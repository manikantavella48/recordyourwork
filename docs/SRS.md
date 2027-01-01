# Software Requirements Specification (SRS) — RecordYourWork (Phases 1–3)

## 1. Overview
RecordYourWork is a multi-user, multi-platform productivity application that enables registered users to plan, record, monitor, and review hourly activities across Web, Windows Desktop (Tauri), and Android (Java), backed by a shared Spring Boot REST API and MySQL 8 database with offline-first local storage and synchronization.

## 2. User Roles
- **Registered User (`USER`)**: Manages personal profile, settings (IANA timezone, working hours, theme, language), daily plans, hourly activities, activity notes, and device synchronization. Strict server-side ownership isolation applies to all endpoints.
- **System Administrator (`ADMIN`)**: Assigned only internally/server-side; never assignable via public registration.

## 3. Functional Requirements Implemented (Phases 1–3)
- **FR-01 Registration & Authentication**: Full name (<= 120), canonicalized unique email, password (8–72 chars with uppercase/lowercase/digit policy), confirmation match, BCrypt(12) hashing, JWT access tokens, rotating revocable refresh tokens (`HttpOnly` cookie for web, bearer/body option for native/mobile), email verification flow, forgot/reset password flow, and login/reset rate limiting.
- **FR-02 Real-time Date & Time**: Live clock synced with configured IANA timezone (`Asia/Kolkata` default), automatic current-hour highlight only when viewing today, UTC instant storage in database/API with timezone-aware rendering, DST-aware interval calculation (handling 23-hour and 25-hour local days).
- **FR-03 Daily Timetable**: Dynamic generation of hourly slots for any past, current, or future local calendar date without creating empty placeholder database rows. Supports cross-hour activities as single records and multiple non-overlapping activities inside the same hour.
- **FR-04 Activity Recording & Validation**: Title, description, date, start/end times (`endTime > startTime`, overnight split-at-midnight policy), category, priority (`HIGH`, `MEDIUM`, `LOW`), status (`NOT_STARTED`, `IN_PROGRESS`, `COMPLETED`, `PARTIALLY_COMPLETED`, `SKIPPED`), completion percentage (`0–100`; `COMPLETED` forces `100` + `completedAt`; `PARTIALLY_COMPLETED` requires `1–99`), actual start/end & derived actual duration, remarks, soft deletion, and transactional overlap rejection.
- **FR-05 Notes Management**: Multiple notes per activity (`noteTitle` optional, `noteContent` required), ownership inherited strictly from owning activity, soft deletion.
- **FR-06 Date Navigation, Search & Copy Day**: Previous/Next day, Today shortcut, calendar date picker, paginated full-text/date-range search, and conflict-checked copy-day planning.
- **FR-07 Offline Storage & Cloud Synchronization**: Local persistence (IndexedDB on Web/Tauri, Room/SQLite on Android), durable sync queue (`LOCAL_ONLY`, `PENDING_SYNC`, `SYNCED`, `CONFLICT`, `SYNC_FAILED`), idempotency keys (`clientOperationId`), optimistic concurrency (`version`), exponential backoff retry, and explicit conflict surfacing.

## 4. Non-Functional Requirements
- **Security**: HTTPS-ready, BCrypt(12), short-lived JWT, rotating refresh tokens, server-derived `userId` from `SecurityContext`, parameterized JPA queries, no sensitive token/password logging.
- **Reliability**: Transactional overlap protection, optimistic locking (`409 Conflict`), idempotent retry log (`sync_logs`), Flyway schema versioning.
- **Usability**: Design system (`#2459A6` primary, `#EAF1F8` secondary, `#F7F9FC` background, `#263445` text, Inter typography, `8–12px` radius), keyboard focus, WCAG contrast, responsive desktop/tablet/mobile layouts.
