package com.recordyourwork.activity;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ActivityPlannerNotesSyncIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private String registerAndGetToken(String name, String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", name,
                                "email", email,
                                "password", "StrongPass1",
                                "confirmPassword", "StrongPass1"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    @Test
    void timetableActivitiesOverlapStatusLockingNotesOwnershipCopyAndSync() throws Exception {
        String tokenA = registerAndGetToken("User A", "usera.phase3@example.com");
        String tokenB = registerAndGetToken("User B", "userb.phase3@example.com");
        String date = "2026-12-31";

        // 1. Reject invalid end <= start (overnight split policy)
        mockMvc.perform(post("/api/activities")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Late Shift",
                                "activityDate", date,
                                "startTime", "23:00",
                                "endTime", "01:00"
                        ))))
                .andExpect(status().isBadRequest());

        // 2. Create two non-overlapping activities in the same hour (09:00-09:25 & 09:30-09:55)
        String idempKey = UUID.randomUUID().toString();
        MvcResult act1Res = mockMvc.perform(post("/api/activities")
                        .header("Authorization", "Bearer " + tokenA)
                        .header("Idempotency-Key", idempKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Morning Standup",
                                "description", "Daily sync",
                                "activityDate", date,
                                "startTime", "09:00",
                                "endTime", "09:25",
                                "priority", "HIGH"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("NOT_STARTED"))
                .andExpect(jsonPath("$.plannedDurationMinutes").value(25))
                .andReturn();

        JsonNode act1Json = objectMapper.readTree(act1Res.getResponse().getContentAsString());
        long act1Id = act1Json.get("activityId").asLong();
        String act1Uuid = act1Json.get("activityUuid").asText();
        long act1Version = act1Json.get("version").asLong();

        // Retry with same Idempotency-Key does not duplicate
        mockMvc.perform(post("/api/activities")
                        .header("Authorization", "Bearer " + tokenA)
                        .header("Idempotency-Key", idempKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Morning Standup",
                                "activityDate", date,
                                "startTime", "09:00",
                                "endTime", "09:25"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.activityId").value(act1Id));

        mockMvc.perform(post("/api/activities")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Code Review",
                                "activityDate", date,
                                "startTime", "09:30",
                                "endTime", "09:55",
                                "priority", "MEDIUM"
                        ))))
                .andExpect(status().isCreated());

        // 3. Cross-hour activity allowed as a single record
        mockMvc.perform(post("/api/activities")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Deep Architecture Session",
                                "activityDate", date,
                                "startTime", "10:30",
                                "endTime", "12:15",
                                "priority", "HIGH"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.plannedDurationMinutes").value(105));

        // 4. Overlapping activity rejected with 409 Conflict
        mockMvc.perform(post("/api/activities")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Conflicting Call",
                                "activityDate", date,
                                "startTime", "11:00",
                                "endTime", "11:30"
                        ))))
                .andExpect(status().isConflict());

        // 5. Status & completion percentage validation
        mockMvc.perform(patch("/api/activities/" + act1Id + "/status")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "PARTIALLY_COMPLETED",
                                "completionPercentage", 100,
                                "version", act1Version
                        ))))
                .andExpect(status().isBadRequest());

        MvcResult patchRes = mockMvc.perform(patch("/api/activities/" + act1Id + "/status")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "COMPLETED",
                                "actualStart", "2026-12-31T03:30:00Z",
                                "actualEnd", "2026-12-31T03:50:00Z",
                                "remarks", "Finished early",
                                "version", act1Version
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completionPercentage").value(100))
                .andExpect(jsonPath("$.actualDurationMinutes").value(20))
                .andExpect(jsonPath("$.completedAt").isNotEmpty())
                .andReturn();

        long updatedVersion = objectMapper.readTree(patchRes.getResponse().getContentAsString())
                .get("version").asLong();

        // Stale version update returns 409 Conflict
        mockMvc.perform(put("/api/activities/" + act1Id)
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Stale Update",
                                "activityDate", date,
                                "startTime", "09:00",
                                "endTime", "09:25",
                                "version", act1Version
                        ))))
                .andExpect(status().isConflict());

        // 6. Notes CRUD + Ownership isolation (User B blocked from User A's activity & notes)
        MvcResult noteRes = mockMvc.perform(post("/api/activities/" + act1Id + "/notes")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "noteTitle", "Action Items",
                                "noteContent", "Deploy v1 to staging"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();

        long noteId = objectMapper.readTree(noteRes.getResponse().getContentAsString())
                .get("noteId").asLong();

        mockMvc.perform(get("/api/activities/" + act1Id)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/activities/" + act1Id + "/notes")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/notes/" + noteId)
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "noteContent", "Tampered"
                        ))))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/notes/" + noteId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isForbidden());

        // User B search never exposes User A's data
        mockMvc.perform(get("/api/activities/search?q=Standup")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)));

        // 7. Planner & Copy-Day validation
        mockMvc.perform(get("/api/plans/" + date)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hourlySlots", hasSize(24)))
                .andExpect(jsonPath("$.activities", hasSize(3)));

        String targetDate = "2027-01-01";
        mockMvc.perform(post("/api/plans/" + date + "/copy")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetDate", targetDate))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.copiedCount").value(3));

        // Copying again to same target date must fail with 409 rather than overwriting silently
        mockMvc.perform(post("/api/plans/" + date + "/copy")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("targetDate", targetDate))))
                .andExpect(status().isConflict());

        // 8. Sync Push (offline create + stale conflict detection + idempotent retry) & Pull
        String offlineActUuid = UUID.randomUUID().toString();
        String offlineNoteUuid = UUID.randomUUID().toString();
        String opCreateAct = UUID.randomUUID().toString();
        String opCreateNote = UUID.randomUUID().toString();
        String opStaleUpdate = UUID.randomUUID().toString();

        mockMvc.perform(post("/api/sync/push")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "operations", List.of(
                                        Map.of(
                                                "clientOperationId", opCreateAct,
                                                "entityType", "ACTIVITY",
                                                "operation", "CREATE",
                                                "recordUuid", offlineActUuid,
                                                "activity", Map.of(
                                                        "activityUuid", offlineActUuid,
                                                        "title", "Offline Synced Task",
                                                        "activityDate", date,
                                                        "startTime", "14:00",
                                                        "endTime", "15:00"
                                                )
                                        ),
                                        Map.of(
                                                "clientOperationId", opCreateNote,
                                                "entityType", "NOTE",
                                                "operation", "CREATE",
                                                "recordUuid", offlineNoteUuid,
                                                "activityUuid", offlineActUuid,
                                                "note", Map.of(
                                                        "noteUuid", offlineNoteUuid,
                                                        "noteTitle", "Offline Note",
                                                        "noteContent", "Captured without internet"
                                                )
                                        ),
                                        Map.of(
                                                "clientOperationId", opStaleUpdate,
                                                "entityType", "ACTIVITY",
                                                "operation", "UPDATE",
                                                "recordUuid", act1Uuid,
                                                "baseVersion", 0,
                                                "activity", Map.of(
                                                        "title", "Conflicting Offline Edit",
                                                        "activityDate", date,
                                                        "startTime", "09:00",
                                                        "endTime", "09:25",
                                                        "version", 0
                                                )
                                        )
                                )
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[0].syncStatus").value("SYNCED"))
                .andExpect(jsonPath("$.results[1].syncStatus").value("SYNCED"))
                .andExpect(jsonPath("$.results[2].syncStatus").value("CONFLICT"))
                .andExpect(jsonPath("$.results[2].serverVersion").value(updatedVersion));

        mockMvc.perform(get("/api/sync/pull")
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activities").isArray())
                .andExpect(jsonPath("$.notes").isArray());
    }
}
