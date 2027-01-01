# Development Plan & Phase Checklist (All Phases 1–10)

- [x] **Phase 1 — Requirements & Foundation**: Repository layout, SQL schema, Flyway migrations, Spring Boot API, Docker/Nginx/backup templates.
- [x] **Phase 2 — UI/UX & Authentication**: Design system (`#2459A6`), responsive sidebar, JWT + rotating `HttpOnly` refresh tokens, BCrypt(12), rate limiting, profile & settings.
- [x] **Phase 3 — Hourly Timetable & Activity Recording**: DST-aware hourly slots, live clock, non-overlapping multi-activity hours, cross-hour spans, 5 statuses, optimistic locking, copy-day, search.
- [x] **Phase 4 — Hourly Notification Engine**: Configurable working-hours end-of-hour & missed-hour reminders, duplicate prevention, delivery lifecycle, device registry, Web Notification API & Android `HourlyReminderWorker`.
- [x] **Phase 5 — Notes & Calendar**: Activity notes CRUD, unified searchable My Notes directory, daily goals/notes, Weekly & Monthly calendar views.
- [x] **Phase 6 — Productivity Analytics & Six Reporting Modules**: Daily, Weekly, Monthly, Quarterly, Half-yearly, Yearly reports, category & trend charts, previous-period comparison, PDF/XLSX/CSV export.
- [x] **Phase 7 — Android & Windows Integration**: Tauri v2 desktop shell (`desktop/`) & Java Android app (`android/`) with Room, Retrofit, WorkManager sync & hourly reminders, Insights tab.
- [x] **Phase 8 — Offline & Cloud Synchronisation**: IndexedDB & Room offline stores, durable sync queue, idempotency keys, exponential backoff, conflict resolution UI.
- [x] **Phase 9 — Goals & Habits**: Personal target tracking with progress percentage, daily/weekly recurring habits, log history & streak tracking.
- [x] **Phase 10 — Security, Administration, Backup & Testing**: `ADMIN`-scoped operational overview (protecting private user notes), account status management, audit log viewer, JSON backup export, and automated integration/unit tests.
