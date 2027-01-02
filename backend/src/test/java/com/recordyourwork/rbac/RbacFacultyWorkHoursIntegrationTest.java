package com.recordyourwork.rbac;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.recordyourwork.user.entity.User;
import com.recordyourwork.user.entity.UserSettings;
import com.recordyourwork.user.repository.UserRepository;
import com.recordyourwork.user.repository.UserSettingsRepository;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RbacFacultyWorkHoursIntegrationTest {

    private static final String TEST_PASS = "ErpPass1!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserSettingsRepository userSettingsRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private String login(String email, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", password
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString())
                .get("accessToken").asText();
    }

    private User seedAdminUser(String email, String employeeId) {
        User u = new User();
        u.setEmployeeId(employeeId);
        u.setFullName("System Admin RBAC");
        u.setEmail(email.toLowerCase());
        u.setPasswordHash(passwordEncoder.encode(TEST_PASS));
        u.setRole("ADMIN");
        u.setDesignation("System Administrator");
        u.setStatus("ACTIVE");
        u.setEmailVerified(true);
        u = userRepository.saveAndFlush(u);

        UserSettings settings = new UserSettings();
        settings.setUserId(u.getUserId());
        settings.setTimezone("Asia/Kolkata");
        userSettingsRepository.saveAndFlush(settings);
        return u;
    }

    private Long findDepartmentId(JsonNode departments, String code) {
        for (JsonNode dept : departments) {
            if (code.equalsIgnoreCase(dept.get("departmentCode").asText())) {
                return dept.get("departmentId").asLong();
            }
        }
        throw new IllegalStateException("Seeded department missing: " + code);
    }

    private JsonNode createManagedUser(String token, Map<String, Object> payload) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    @Test
    void fullRbacDepartmentHierarchyWorkHoursAndTransferHistoryFlow() throws Exception {
        // 1. Bootstrap initial Admin account & login
        User admin = seedAdminUser("admin.rbac@recordyourwork.edu", "ADM-RBAC-01");
        String adminToken = login("admin.rbac@recordyourwork.edu", TEST_PASS);

        // Admin creates the core academic departments via /api/departments
        String[][] coreDepts = {
                {"CSE", "Computer Science & Engineering"},
                {"CSE-AIML", "CSE (AI & ML)"},
                {"CSE-DS", "CSE (Data Science)"},
                {"DE", "Data Engineering"},
                {"ECE", "Electronics & Communication Engineering"},
                {"EEE", "Electrical & Electronics Engineering"},
                {"MECH", "Mechanical Engineering"},
                {"CIVIL", "Civil Engineering"}
        };
        for (String[] row : coreDepts) {
            mockMvc.perform(post("/api/departments")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "departmentCode", row[0],
                                    "departmentName", row[1]
                            ))))
                    .andExpect(status().isCreated());
        }

        // Verify all academic departments exist (CSE, CSE-AIML, CSE-DS, DE, ECE, EEE, MECH, CIVIL)
        MvcResult deptsRes = mockMvc.perform(get("/api/departments")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].departmentCode", hasItems("CSE", "CSE-AIML", "CSE-DS", "DE", "ECE", "EEE", "MECH", "CIVIL")))
                .andReturn();
        JsonNode deptsJson = objectMapper.readTree(deptsRes.getResponse().getContentAsString());
        long cseId = findDepartmentId(deptsJson, "CSE");
        long deId = findDepartmentId(deptsJson, "DE");

        // 2. Admin creates Principal + two HODs + two Faculty across CSE and Data Engineering
        JsonNode principal = createManagedUser(adminToken, Map.of(
                "employeeId", "PRI-RBAC-01",
                "fullName", "Dr. Principal RBAC",
                "email", "principal.rbac@recordyourwork.edu",
                "password", TEST_PASS,
                "role", "PRINCIPAL",
                "designation", "Principal"
        ));
        long principalId = principal.get("userId").asLong();

        JsonNode hodCse = createManagedUser(adminToken, Map.of(
                "employeeId", "HOD-CSE-RBAC",
                "fullName", "Dr. HOD CSE",
                "email", "hod.cse.rbac@recordyourwork.edu",
                "password", TEST_PASS,
                "role", "HOD",
                "departmentId", cseId,
                "designation", "Professor & HOD (CSE)"
        ));
        long hodCseId = hodCse.get("userId").asLong();

        JsonNode hodDe = createManagedUser(adminToken, Map.of(
                "employeeId", "HOD-DE-RBAC",
                "fullName", "Dr. HOD DE",
                "email", "hod.de.rbac@recordyourwork.edu",
                "password", TEST_PASS,
                "role", "HOD",
                "departmentId", deId,
                "designation", "Professor & HOD (DE)"
        ));
        long hodDeId = hodDe.get("userId").asLong();

        // Assign HODs to CSE & DE departments
        mockMvc.perform(put("/api/departments/" + cseId + "/assign-hod")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("hodUserId", hodCseId, "remarks", "Initial CSE HOD"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hodUserId").value(hodCseId));

        mockMvc.perform(put("/api/departments/" + deId + "/assign-hod")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("hodUserId", hodDeId, "remarks", "Initial DE HOD"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hodUserId").value(hodDeId));

        // Login Principal & verify Principal can manage HOD/Faculty and create departments,
        // create CSE/DE faculty via Principal and HOD respectively
        String principalToken = login("principal.rbac@recordyourwork.edu", TEST_PASS);
        String hodCseToken = login("hod.cse.rbac@recordyourwork.edu", TEST_PASS);
        String hodDeToken = login("hod.de.rbac@recordyourwork.edu", TEST_PASS);

        JsonNode facCse = createManagedUser(principalToken, Map.of(
                "employeeId", "FAC-CSE-RBAC",
                "fullName", "Prof. Faculty CSE",
                "email", "faculty.cse.rbac@recordyourwork.edu",
                "password", TEST_PASS,
                "role", "FACULTY",
                "departmentId", cseId,
                "designation", "Assistant Professor"
        ));
        long facCseId = facCse.get("userId").asLong();

        JsonNode facDe = createManagedUser(hodDeToken, Map.of(
                "employeeId", "FAC-DE-RBAC",
                "fullName", "Prof. Faculty DE",
                "email", "faculty.de.rbac@recordyourwork.edu",
                "password", TEST_PASS,
                "role", "FACULTY",
                "departmentId", deId,
                "designation", "Assistant Professor"
        ));
        long facDeId = facDe.get("userId").asLong();

        String facCseToken = login("faculty.cse.rbac@recordyourwork.edu", TEST_PASS);
        String facDeToken = login("faculty.de.rbac@recordyourwork.edu", TEST_PASS);

        // 3. Principal privileges vs Admin restrictions
        // Principal can view institution reports, departments, faculty, and HODs
        mockMvc.perform(get("/api/reports/institution")
                        .header("Authorization", "Bearer " + principalToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalDepartments", greaterThanOrEqualTo(8)));

        // Principal CANNOT access /api/admin/** or view/modify Admin user or create Admin
        mockMvc.perform(get("/api/admin/overview")
                        .header("Authorization", "Bearer " + principalToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/users")
                        .header("Authorization", "Bearer " + principalToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/users/" + admin.getUserId())
                        .header("Authorization", "Bearer " + principalToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + principalToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Illegal Admin",
                                "email", "illegal.admin@recordyourwork.edu",
                                "password", TEST_PASS,
                                "role", "ADMIN"
                        ))))
                .andExpect(status().isForbidden());

        // 4. HOD – CSE strict scoping & self-department faculty CRUD
        mockMvc.perform(get("/api/departments")
                        .header("Authorization", "Bearer " + hodCseToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].departmentCode", hasItem("CSE")))
                .andExpect(jsonPath("$[*].departmentCode", not(hasItem("DE"))));

        mockMvc.perform(get("/api/departments/" + deId)
                        .header("Authorization", "Bearer " + hodCseToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/departments")
                        .header("Authorization", "Bearer " + hodCseToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "departmentCode", "NEWDEPT",
                                "departmentName", "Unauthorized Dept"
                        ))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/reports/institution")
                        .header("Authorization", "Bearer " + hodCseToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/reports/department/" + deId)
                        .header("Authorization", "Bearer " + hodCseToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/reports/faculty/" + facDeId)
                        .header("Authorization", "Bearer " + hodCseToken))
                .andExpect(status().isForbidden());

        // HOD - CSE can add, edit, and delete faculty inside CSE, but NOT create in DE or transfer faculty
        JsonNode tempCseFaculty = createManagedUser(hodCseToken, Map.of(
                "employeeId", "FAC-CSE-TMP",
                "fullName", "Temp CSE Faculty",
                "email", "temp.cse.rbac@recordyourwork.edu",
                "password", TEST_PASS,
                "role", "FACULTY",
                "departmentId", cseId,
                "designation", "Lecturer"
        ));
        long tempCseId = tempCseFaculty.get("userId").asLong();

        mockMvc.perform(put("/api/users/" + tempCseId)
                        .header("Authorization", "Bearer " + hodCseToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "designation", "Senior Lecturer"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.designation").value("Senior Lecturer"));

        mockMvc.perform(put("/api/users/" + facCseId + "/department")
                        .header("Authorization", "Bearer " + hodCseToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "departmentId", deId,
                                "transferReason", "HOD cannot transfer"
                        ))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + hodCseToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Cross Dept Attempt",
                                "email", "cross.dept@recordyourwork.edu",
                                "password", TEST_PASS,
                                "role", "FACULTY",
                                "departmentId", deId
                        ))))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/users/" + tempCseId)
                        .header("Authorization", "Bearer " + hodCseToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted").value(true));

        // 5. HOD - Data Engineering isolation
        mockMvc.perform(get("/api/departments")
                        .header("Authorization", "Bearer " + hodDeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].departmentCode", hasItem("DE")))
                .andExpect(jsonPath("$[*].departmentCode", not(hasItem("CSE"))));
        mockMvc.perform(get("/api/reports/department/" + cseId)
                        .header("Authorization", "Bearer " + hodDeToken))
                .andExpect(status().isForbidden());

        // 6. Faculty – CSE restrictions & self work-hour isolation
        mockMvc.perform(get("/api/reports/my-work-hours")
                        .header("Authorization", "Bearer " + facCseToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/reports/faculty/" + facDeId)
                        .header("Authorization", "Bearer " + facCseToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/reports/department/" + cseId)
                        .header("Authorization", "Bearer " + facCseToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/reports/institution")
                        .header("Authorization", "Bearer " + facCseToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/departments")
                        .header("Authorization", "Bearer " + facCseToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/users")
                        .header("Authorization", "Bearer " + facCseToken))
                .andExpect(status().isForbidden());

        // 7. Non-overlapping actual work-hour computation
        String workDate = "2027-02-10";
        // Planned 09:00-11:00 (2h) COMPLETED with actual 09:00-11:00 IST (03:30-05:30 UTC)
        mockMvc.perform(post("/api/activities")
                        .header("Authorization", "Bearer " + facCseToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "OS Lecture & Lab",
                                "activityDate", workDate,
                                "startTime", "09:00",
                                "endTime", "11:00",
                                "priority", "HIGH",
                                "status", "COMPLETED",
                                "completionPercentage", 100,
                                "actualStart", "2027-02-10T03:30:00Z",
                                "actualEnd", "2027-02-10T05:30:00Z"
                        ))))
                .andExpect(status().isCreated());

        // Planned 11:00-13:00 (2h) COMPLETED with overlapping actual 10:00-12:00 IST (04:30-06:30 UTC)
        mockMvc.perform(post("/api/activities")
                        .header("Authorization", "Bearer " + facCseToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Parallel Capstone Review",
                                "activityDate", workDate,
                                "startTime", "11:00",
                                "endTime", "13:00",
                                "priority", "HIGH",
                                "status", "COMPLETED",
                                "completionPercentage", 100,
                                "actualStart", "2027-02-10T04:30:00Z",
                                "actualEnd", "2027-02-10T06:30:00Z"
                        ))))
                .andExpect(status().isCreated());

        // Planned 14:00-16:00 (2h) PARTIALLY_COMPLETED (50% = 1h actual 08:30-09:30 UTC)
        mockMvc.perform(post("/api/activities")
                        .header("Authorization", "Bearer " + facCseToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Paper Grading",
                                "activityDate", workDate,
                                "startTime", "14:00",
                                "endTime", "16:00",
                                "priority", "MEDIUM",
                                "status", "PARTIALLY_COMPLETED",
                                "completionPercentage", 50,
                                "actualStart", "2027-02-10T08:30:00Z",
                                "actualEnd", "2027-02-10T09:30:00Z"
                        ))))
                .andExpect(status().isCreated());

        // Planned 16:00-17:00 (1h) SKIPPED (0h actual)
        mockMvc.perform(post("/api/activities")
                        .header("Authorization", "Bearer " + facCseToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Committee Meeting",
                                "activityDate", workDate,
                                "startTime", "16:00",
                                "endTime", "17:00",
                                "priority", "LOW",
                                "status", "SKIPPED",
                                "completionPercentage", 0
                        ))))
                .andExpect(status().isCreated());

        // Also seed a DE faculty activity on same day so institution & DE reports have distinct totals
        mockMvc.perform(post("/api/activities")
                        .header("Authorization", "Bearer " + facDeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "ETL Pipeline Workshop",
                                "activityDate", workDate,
                                "startTime", "10:00",
                                "endTime", "13:00",
                                "priority", "HIGH",
                                "status", "COMPLETED",
                                "completionPercentage", 100
                        ))))
                .andExpect(status().isCreated());

        // Check Faculty CSE non-overlapping work hours: planned = 7.0, actual = 3.0 + 1.0 = 4.0 (NOT 5.0!)
        mockMvc.perform(get("/api/reports/my-work-hours?period=DAILY&date=" + workDate)
                        .header("Authorization", "Bearer " + facCseToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPlannedHours").value(7.0))
                .andExpect(jsonPath("$.totalActualHours").value(4.0))
                .andExpect(jsonPath("$.completedHours").value(4.0))
                .andExpect(jsonPath("$.partiallyCompletedHours").value(1.0))
                .andExpect(jsonPath("$.skippedHours").value(1.0));

        for (String period : new String[]{"WEEKLY", "MONTHLY", "QUARTERLY", "HALF_YEARLY", "YEARLY"}) {
            mockMvc.perform(get("/api/reports/my-work-hours?period=" + period + "&date=" + workDate)
                            .header("Authorization", "Bearer " + facCseToken))
                    .andExpect(status().isOk());
        }

        // HOD CSE sees CSE 4.0h, NOT DE's 3.0h
        mockMvc.perform(get("/api/reports/department/" + cseId + "?period=DAILY&date=" + workDate)
                        .header("Authorization", "Bearer " + hodCseToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalActualHours").value(4.0));

        // HOD DE sees DE 3.0h, NOT CSE's 4.0h
        mockMvc.perform(get("/api/reports/department/" + deId + "?period=DAILY&date=" + workDate)
                        .header("Authorization", "Bearer " + hodDeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalActualHours").value(3.0));

        // 8. Transfer Faculty – CSE -> Data Engineering & verify historical reporting preservation
        mockMvc.perform(put("/api/users/" + facCseId + "/department")
                        .header("Authorization", "Bearer " + principalToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "departmentId", deId,
                                "transferReason", "Inter-departmental AI/DE research rotation"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.departmentId").value(deId))
                .andExpect(jsonPath("$.departmentCode").value("DE"));

        mockMvc.perform(get("/api/users/" + facCseId + "/department-history")
                        .header("Authorization", "Bearer " + principalToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        // Post-transfer activity on 2027-02-11 belongs to DE (recorded internally on Activity.departmentId & DE reports)
        String postTransferDate = "2027-02-11";
        mockMvc.perform(post("/api/activities")
                        .header("Authorization", "Bearer " + facCseToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Lakehouse Architecture Lab",
                                "activityDate", postTransferDate,
                                "startTime", "09:00",
                                "endTime", "11:00",
                                "priority", "HIGH",
                                "status", "COMPLETED",
                                "completionPercentage", 100
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Lakehouse Architecture Lab"));

        // Pre-transfer 2027-02-10 CSE report STILL shows CSE's 4.0h!
        mockMvc.perform(get("/api/reports/department/" + cseId + "?period=DAILY&date=" + workDate)
                        .header("Authorization", "Bearer " + hodCseToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalActualHours").value(4.0));

        // Post-transfer 2027-02-11 DE report includes facCse's new 2.0h in DE, while 2027-02-10 DE stays 3.0h!
        mockMvc.perform(get("/api/reports/department/" + deId + "?period=DAILY&date=" + workDate)
                        .header("Authorization", "Bearer " + hodDeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalActualHours").value(3.0));
        mockMvc.perform(get("/api/reports/department/" + deId + "?period=DAILY&date=" + postTransferDate)
                        .header("Authorization", "Bearer " + hodDeToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalActualHours").value(2.0));

        // 9. Department creation, duplicate check, and safe delete/reassignment dialog enforcement
        mockMvc.perform(post("/api/departments")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "departmentCode", "CSE",
                                "departmentName", "Duplicate CSE"
                        ))))
                .andExpect(status().isConflict());

        MvcResult tempDeptRes = mockMvc.perform(post("/api/departments")
                        .header("Authorization", "Bearer " + principalToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "departmentCode", "BIOTECH",
                                "departmentName", "Biotechnology"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        long biotechId = objectMapper.readTree(tempDeptRes.getResponse().getContentAsString())
                .get("departmentId").asLong();

        JsonNode bioFaculty = createManagedUser(principalToken, Map.of(
                "employeeId", "FAC-BIO-01",
                "fullName", "Prof. Biotech",
                "email", "fac.bio@recordyourwork.edu",
                "password", TEST_PASS,
                "role", "FACULTY",
                "departmentId", biotechId
        ));
        long bioFacId = bioFaculty.get("userId").asLong();

        // Attempting permanent delete without reassignment when faculty exists must fail with 409
        mockMvc.perform(delete("/api/departments/" + biotechId)
                        .header("Authorization", "Bearer " + principalToken))
                .andExpect(status().isConflict());

        // Archiving with reassignment to CSE succeeds and moves faculty safely
        mockMvc.perform(delete("/api/departments/" + biotechId + "?reassignToDepartmentId=" + cseId + "&mode=ARCHIVE")
                        .header("Authorization", "Bearer " + principalToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/users/" + bioFacId)
                        .header("Authorization", "Bearer " + principalToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.departmentCode").value("CSE"));

        // 10. Report Exports (CSV, Excel, PDF) & Audit Logs + Overview verification
        MvcResult csvRes = mockMvc.perform(get("/api/reports/institution/export?period=MONTHLY&date=" + workDate + "&format=csv")
                        .header("Authorization", "Bearer " + principalToken))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andReturn();
        assertTrue(csvRes.getResponse().getContentAsByteArray().length > 20);

        MvcResult xlsxRes = mockMvc.perform(get("/api/reports/department/" + deId + "/export?period=MONTHLY&date=" + workDate + "&format=excel")
                        .header("Authorization", "Bearer " + hodDeToken))
                .andExpect(status().isOk())
                .andReturn();
        assertTrue(xlsxRes.getResponse().getContentAsByteArray().length > 100);

        MvcResult pdfRes = mockMvc.perform(get("/api/reports/my-work-hours/export?period=MONTHLY&date=" + workDate + "&format=pdf")
                        .header("Authorization", "Bearer " + facCseToken))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PDF))
                .andReturn();
        String pdfSig = new String(pdfRes.getResponse().getContentAsByteArray(), 0, 4);
        assertEquals("%PDF", pdfSig);

        mockMvc.perform(get("/api/admin/overview")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalDepartments", greaterThanOrEqualTo(8)))
                .andExpect(jsonPath("$.totalHods", greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.totalFaculty", greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.totalActualHours", greaterThanOrEqualTo(7.0)));

        mockMvc.perform(get("/api/admin/audit-logs?size=30")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("DEPARTMENT_CREATED")))
                .andExpect(content().string(containsString("DEPARTMENT_HOD_ASSIGNED")))
                .andExpect(content().string(containsString("DEPARTMENT_ARCHIVED")))
                .andExpect(content().string(containsString("USER_DEPARTMENT_TRANSFERRED")));
    }
}
