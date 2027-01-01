# RecordYourWork Entity-Relationship Diagram (All Phases 1–10)

```mermaid
erDiagram
    USERS ||--|| USER_SETTINGS : "configures"
    USERS ||--o{ REFRESH_TOKENS : "holds"
    USERS ||--o{ AUTH_TOKENS : "requests"
    USERS ||--o{ DEVICES : "registers"
    USERS ||--o{ DAILY_PLANS : "owns"
    USERS ||--o{ CATEGORIES : "customizes"
    USERS ||--o{ ACTIVITIES : "schedules"
    USERS ||--o{ NOTES : "writes"
    USERS ||--o{ NOTIFICATIONS : "receives"
    USERS ||--o{ GOALS : "tracks"
    USERS ||--o{ HABITS : "builds"
    USERS ||--o{ HABIT_LOGS : "records"
    USERS ||--o{ SYNC_LOGS : "synchronizes"

    DAILY_PLANS ||--o{ ACTIVITIES : "contains"
    CATEGORIES ||--o{ ACTIVITIES : "classifies"
    ACTIVITIES ||--o{ NOTES : "has"
    ACTIVITIES ||--o{ NOTIFICATIONS : "triggers"
    HABITS ||--o{ HABIT_LOGS : "logs"
```
