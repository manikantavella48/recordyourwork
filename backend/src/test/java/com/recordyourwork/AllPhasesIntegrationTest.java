package com.recordyourwork;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.recordyourwork.user.entity.User;
import com.recordyourwork.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.util.Map;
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
class AllPhasesIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    private String registerAndLogin(String name, String email) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", name,
                                "email", email,
                                "password", "AllPhasePass1",
                                "confirmPassword", "AllPhasePass1"
                        ))))
                .andExpect(status().isCreated());

        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "AllPhasePass1"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(login.getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    @Test
    void notificationsCalendarReportsGoalsHabitsAdminAndBackup() throws Exception {
        String userToken = registerAndLogin("Phase User", "allphases.user@example.com");
        String adminEmail = "allphases.admin@example.com";
        registerAndLogin("Admin User", adminEmail);

        // Promote admin user directly in DB and re-login so JWT carries ADMIN role
        User admin = userRepository.findByEmailIgnoreCase(adminEmail).orElseThrow();
        admin.setRole("ADMIN");
        userRepository.saveAndFlush(admin);

        MvcResult adminLogin = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", adminEmail,
                                "password", "AllPhasePass1"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String adminToken = objectMapper.readTree(adminLogin.getResponse().getContentAsString())
                .get("accessToken").asText();

        // Seed activity and note for Phase 5/6
        String actDate = "2027-01-01";
        MvcResult actRes = mockMvc.perform(post("/api/activities")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Release Architecture",
                                "description", "Prepare full roadmap delivery",
                                "activityDate", actDate,
                                "startTime", "09:00",
                                "endTime", "11:00",
                                "priority", "HIGH",
                                "status", "COMPLETED",
                                "completionPercentage", 100
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        long actId = objectMapper.readTree(actRes.getResponse().getContentAsString()).get("activityId").asLong();

        mockMvc.perform(post("/api/activities/" + actId + "/notes")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "noteTitle", "Private Note",
                                "noteContent", "Secret user note content"
                        ))))
                .andExpect(status().isCreated());

        // Phase 4: Devices & Notifications
        mockMvc.perform(post("/api/devices")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "platform", "WEB",
                                "deviceIdentifier", "browser-test-01"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.platform").value("WEB"));

        MvcResult testNotif = mockMvc.perform(post("/api/notifications/test")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveryStatus").value("SCHEDULED"))
                .andReturn();
        long notifId = objectMapper.readTree(testNotif.getResponse().getContentAsString())
                .get("notificationId").asLong();

        mockMvc.perform(patch("/api/notifications/" + notifId + "/open")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("actionTaken", "REVIEWED"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveryStatus").value("OPENED"))
                .andExpect(jsonPath("$.actionTaken").value("REVIEWED"));

        mockMvc.perform(get("/api/notifications")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.history.content", hasSize(greaterThanOrEqualTo(1))));

        // Phase 5: Plan notes, All-Notes Search, Weekly & Monthly Calendar
        mockMvc.perform(put("/api/plans/" + actDate)
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "dailyGoal", "Ship Phases 4-10",
                                "dayNotes", "All modules online"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dailyGoal").value("Ship Phases 4-10"));

        mockMvc.perform(get("/api/notes?q=Secret")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].activityTitle").value("Release Architecture"));

        mockMvc.perform(get("/api/calendar/week?date=" + actDate)
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.days", hasSize(7)));

        mockMvc.perform(get("/api/calendar/month?year=2027&month=1")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.viewType").value("MONTH"));

        // Phase 6: Six Report Periods & CSV / XLSX / PDF Exports
        for (String period : new String[]{"daily", "weekly", "monthly", "quarterly", "half-yearly", "yearly"}) {
            mockMvc.perform(get("/api/reports/" + period + "?date=" + actDate)
                            .header("Authorization", "Bearer " + userToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalActivities").value(1))
                    .andExpect(jsonPath("$.completedHours").value(2.0));
        }

        MvcResult csvRes = mockMvc.perform(get("/api/reports/monthly/export?date=" + actDate + "&format=csv")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andReturn();
        assertTrue(csvRes.getResponse().getContentAsString().contains("Summary"));

        MvcResult xlsxRes = mockMvc.perform(get("/api/reports/monthly/export?date=" + actDate + "&format=excel")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString(".xlsx")))
                .andReturn();
        byte[] xlsxBytes = xlsxRes.getResponse().getContentAsByteArray();
        assertEquals('P', (char) xlsxBytes[0]); // ZIP header PK
        assertEquals('K', (char) xlsxBytes[1]);

        MvcResult pdfRes = mockMvc.perform(get("/api/reports/monthly/export?date=" + actDate + "&format=pdf")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andReturn();
        String pdfStart = new String(pdfRes.getResponse().getContentAsByteArray(), 0, 8, StandardCharsets.US_ASCII);
        assertEquals("%PDF-1.4", pdfStart);

        // Phase 9: Goals & Habits
        MvcResult goalRes = mockMvc.perform(post("/api/goals")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Deep Work Hours",
                                "targetValue", 40,
                                "currentValue", 10,
                                "unit", "hours",
                                "period", "MONTHLY",
                                "startDate", "2027-01-01",
                                "endDate", "2027-01-31"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.progressPercentage").value(25.0))
                .andReturn();
        long goalId = objectMapper.readTree(goalRes.getResponse().getContentAsString()).get("goalId").asLong();

        mockMvc.perform(patch("/api/goals/" + goalId + "/progress")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("currentValue", 40))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        MvcResult habitRes = mockMvc.perform(post("/api/habits")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Evening Review",
                                "recurrenceRule", "DAILY"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        long habitId = objectMapper.readTree(habitRes.getResponse().getContentAsString()).get("habitId").asLong();

        mockMvc.perform(post("/api/habits/" + habitId + "/logs")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "DONE"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.doneToday").value(true))
                .andExpect(jsonPath("$.currentStreakDays").value(1));

        // Phase 10: Backup Export & Admin RBAC Enforcement
        mockMvc.perform(get("/api/users/me/export")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.goals", hasSize(1)))
                .andExpect(jsonPath("$.habits", hasSize(1)))
                .andExpect(jsonPath("$.activities", hasSize(1)));

        mockMvc.perform(get("/api/admin/overview")
                        .header("Authorization", "Bearer " + userToken))
                .andExpect(status().isForbidden());

        MvcResult adminOverview = mockMvc.perform(get("/api/admin/overview")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUsers", greaterThanOrEqualTo(2)))
                .andReturn();
        JsonNode overviewJson = objectMapper.readTree(adminOverview.getResponse().getContentAsString());
        assertTrue(!overviewJson.toString().contains("Secret user note content"));
    }
}
