# REST API Specification — RecordYourWork (All Phases 1–10)

All endpoints except `/api/auth/**`, `/actuator/health`, `/v3/api-docs/**`, and `/swagger-ui/**` require a valid Bearer JWT. User identity is always derived from `SecurityContextHolder`.

## Authentication & User Profile / Backup (Phases 2 & 10)
| Method | Endpoint | Purpose |
| --- | --- | --- |
| POST | `/api/auth/register` | Register user (`USER` role only) |
| POST | `/api/auth/login` | Authenticate user; returns access token + `HttpOnly` refresh cookie |
| POST | `/api/auth/logout` | Revoke refresh token & clear cookie |
| POST | `/api/auth/refresh` | Rotate refresh token & issue new access token |
| POST | `/api/auth/forgot-password` | Request password reset token (rate-limited) |
| POST | `/api/auth/reset-password` | Reset password & revoke active sessions |
| POST | `/api/auth/verify-email` | Verify email address |
| GET | `/api/users/me` | Retrieve profile and settings |
| PUT | `/api/users/me` | Update full name, timezone, working hours, theme, notifications, language |
| GET | `/api/users/me/export` | Download full JSON backup of personal records |

## Planner, Activities, Notes, Calendar & Sync (Phases 3, 5 & 8)
| Method | Endpoint | Purpose |
| --- | --- | --- |
| GET | `/api/plans/today` | Today's summary, DST-aware hourly slots, and activities |
| GET | `/api/plans/{date}` | Date summary, hourly slots, and activities |
| PUT | `/api/plans/{date}` | Save daily goal & day notes |
| POST | `/api/plans/{date}/copy` | Copy source day's activities to target date (`409` on overlap) |
| POST | `/api/activities` | Create activity (`Idempotency-Key` supported) |
| GET | `/api/activities/date/{date}` | List user's activities for date |
| GET | `/api/activities/{id}` | Get owned activity |
| PUT | `/api/activities/{id}` | Update activity (`version` required) |
| PATCH | `/api/activities/{id}/status` | Update status, completion %, actual times, remarks |
| DELETE | `/api/activities/{id}` | Soft-delete owned activity |
| GET | `/api/activities/search` | Paginated search (`q`, `from`, `to`, `status`, `page`, `size`) |
| GET | `/api/notes` | Paginated search across all user's notes (`q`) |
| POST | `/api/activities/{id}/notes` | Add note to owned activity |
| GET | `/api/activities/{id}/notes` | List notes for owned activity |
| PUT | `/api/notes/{id}` | Update owned note |
| DELETE | `/api/notes/{id}` | Soft-delete owned note |
| GET | `/api/calendar/week` | Weekly (Mon–Sun) calendar density summary |
| GET | `/api/calendar/month` | Monthly calendar grid summary |
| GET / POST | `/api/categories` | List / create activity categories |
| POST | `/api/sync/push` | Idempotent offline batch push with per-item conflict detection |
| GET | `/api/sync/pull` | Incremental delta pull (`since`) |

## Notifications, Devices, Reports, Goals, Habits & Admin (Phases 4, 6, 9 & 10)
| Method | Endpoint | Purpose |
| --- | --- | --- |
| GET | `/api/notifications` | Evaluate pending hour boundary & return notification history |
| POST | `/api/notifications/evaluate` | Run hourly check for user |
| POST | `/api/notifications/test` | Send test reminder |
| PATCH | `/api/notifications/{id}/delivered` | Mark notification delivered |
| PATCH | `/api/notifications/{id}/open` | Mark notification opened with optional action |
| PATCH | `/api/notifications/{id}/dismiss` | Dismiss notification |
| GET / POST / DELETE | `/api/devices` | Register & list client devices (`WEB`, `ANDROID`, `WINDOWS`) |
| GET | `/api/reports/{period}` | Six-period analytics (`DAILY`, `WEEKLY`, `MONTHLY`, `QUARTERLY`, `HALF_YEARLY`, `YEARLY`) |
| GET | `/api/reports/{period}/export` | Download report (`format=pdf\|excel\|csv`) |
| GET / POST / PUT / PATCH / DELETE | `/api/goals` | Goals CRUD & progress tracking |
| GET / POST / PUT / DELETE | `/api/habits` | Habits CRUD + `POST /api/habits/{id}/logs` & streaks |
| GET / PATCH | `/api/admin/**` | `ADMIN`-only aggregate operational metrics, account status control, audit logs |
