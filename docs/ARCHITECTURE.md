# System Architecture — RecordYourWork

## Three-Tier Offline-First Architecture

1. **Presentation Layer**
   - **Web / PWA (`web/`)**: Semantic HTML5, CSS3 design system, modular ES6 JavaScript, IndexedDB local database, and durable sync queue.
   - **Windows Desktop (`desktop/`)**: Tauri v2 desktop shell bundling/serving the shared `web/` UI.
   - **Android (`android/`)**: Native Java application using Activities/Fragments, Room/SQLite local cache, Retrofit HTTP client, and WorkManager background sync.
2. **Application Layer (`backend/`)**
   - **Spring Boot 3 (Java 21)** REST API structured by domain feature: `config`, `security`, `auth`, `user`, `category`, `calendar`, `planner`, `activity`, `notes`, `sync`, and `common`.
   - Controllers remain thin and expose DTOs only; services enforce ownership, validation, overlap checks inside `@Transactional` boundaries, and status transition rules.
3. **Data Layer (`database/` + Flyway)**
   - **MySQL 8** (`recordyourwork`) with Flyway migrations (`V1`–`V3`) and soft deletion / optimistic locking (`version`).

```mermaid
flowchart LR
    Web["Web / PWA (IndexedDB)"] --> API["Spring Boot REST API"]
    Tauri["Windows Tauri Shell"] --> API
    Android["Android Java App (Room + WorkManager)"] --> API
    API --> Security["Spring Security + JWT"]
    API --> Services["Planner / Activity / Notes / Sync Services"]
    Services --> MySQL[("MySQL 8 + Flyway")]
```
