# Database Design — RecordYourWork

## Core Principles
- **UTC Timestamps**: `created_at`, `updated_at`, `deleted_at`, `completed_at`, `actual_start`, `actual_end`, `start_datetime`, and `end_datetime` are stored as UTC instants (`DATETIME(3)`), while `activity_date`, `start_time`, and `end_time` retain the user's local calendar/time context alongside `user_settings.timezone` (IANA ID, default `Asia/Kolkata`).
- **Dynamic Timetable**: No empty placeholder rows are created for the 24 hourly intervals; `CalendarService` constructs them dynamically.
- **Optimistic Locking & Sync**: `activities` and `notes` carry stable UUIDs (`activity_uuid`, `note_uuid`) and `@Version` counters (`version`). `sync_logs` enforces idempotency per `(user_id, client_operation_id)`.
- **Soft Deletion**: `activities.deleted_at` and `notes.deleted_at` preserve auditability while excluding deleted rows from active planner queries and overlap validation.
- **Flyway Migrations**:
  - `V1__initial_core_schema.sql`: Core Phase 1 tables and default system categories.
  - `V2__phase2_auth_and_settings.sql`: `user_settings`, `refresh_tokens`, `auth_tokens`, `audit_logs` refinements.
  - `V3__phase3_activities_notes_sync.sql`: Phase 3 `activities` columns (`activity_uuid`, `activity_date`, `start_time`, `end_time`, `actual_start`, `actual_end`, `completed_at`, `version`, `updated_by`), `PENDING` -> `NOT_STARTED` migration, indexes, `notes` UUID/version, and `sync_logs` idempotency columns.
