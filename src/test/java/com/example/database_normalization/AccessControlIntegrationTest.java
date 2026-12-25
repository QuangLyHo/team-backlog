package com.example.database_normalization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import com.example.database_normalization.entity.Role;
import com.example.database_normalization.entity.User;
import com.example.database_normalization.repository.UserRepository;

import tools.jackson.databind.ObjectMapper;

/**
 * Exercises the access rules end to end: real JWTs, the real security filter
 * chain, and a real MySQL. Alice owns a team with one project, and Bob is a
 * registered user who is not on that team.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class AccessControlIntegrationTest {

    private static final String PASSWORD = "test-password";

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:9.7");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    private User alice;
    private User bob;
    private String aliceToken;
    private String bobToken;
    private long teamId;
    private long projectId;

    @BeforeEach
    void setUp() throws Exception {
        alice = register("alice");
        bob = register("bob");
        aliceToken = login(alice);
        bobToken = login(bob);

        teamId = createAndGetId("/api/teams", "{\"name\":\"Platform\"}", aliceToken);
        projectId = createAndGetId("/api/projects",
                "{\"name\":\"Secret project\",\"budget\":5000,\"teamId\":" + teamId + "}", aliceToken);
    }

    @Test
    void requestWithoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/projects")).andExpect(status().isUnauthorized());
    }

    @Test
    void getAllProjects_returnsOnlyProjectsFromCallersTeams() throws Exception {
        mockMvc.perform(as(aliceToken, get("/api/projects")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(projectId));

        mockMvc.perform(as(bobToken, get("/api/projects")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)));
    }

    @Test
    void getProjectById_isLimitedToTeamMembers() throws Exception {
        mockMvc.perform(as(aliceToken, get("/api/projects/" + projectId))).andExpect(status().isOk());
        mockMvc.perform(as(bobToken, get("/api/projects/" + projectId))).andExpect(status().isForbidden());
    }

    @Test
    void teamEndpoints_areLimitedToMembers_untilUserIsAdded() throws Exception {
        String members = "/api/teams/" + teamId + "/members";
        String projects = "/api/teams/" + teamId + "/projects";
        String addBob = "{\"userId\":" + bob.getId() + "}";

        mockMvc.perform(as(bobToken, get("/api/teams"))).andExpect(jsonPath("$", hasSize(0)));
        mockMvc.perform(as(bobToken, get(members))).andExpect(status().isForbidden());
        mockMvc.perform(as(bobToken, get(projects))).andExpect(status().isForbidden());
        mockMvc.perform(json(bobToken, post(members), addBob)).andExpect(status().isForbidden());

        mockMvc.perform(json(aliceToken, post(members), addBob)).andExpect(status().isCreated());

        mockMvc.perform(as(bobToken, get("/api/teams"))).andExpect(jsonPath("$", hasSize(1)));
        mockMvc.perform(as(bobToken, get(members))).andExpect(jsonPath("$", hasSize(2)));
        mockMvc.perform(as(bobToken, get(projects))).andExpect(status().isOk());
        mockMvc.perform(as(bobToken, get("/api/projects/" + projectId))).andExpect(status().isOk());
    }

    @Test
    void updateUser_byAnotherUser_returns403AndChangesNothing() throws Exception {
        mockMvc.perform(json(bobToken, put("/api/users/" + alice.getId()), userJson("hijacked@example.com")))
                .andExpect(status().isForbidden());

        assertThat(userRepository.findById(alice.getId()).orElseThrow().getEmail()).isEqualTo(alice.getEmail());
    }

    @Test
    void deleteUser_byAnotherUser_returns403AndDeletesNothing() throws Exception {
        mockMvc.perform(as(bobToken, delete("/api/users/" + alice.getId()))).andExpect(status().isForbidden());

        assertThat(userRepository.existsById(alice.getId())).isTrue();
    }

    @Test
    void users_canUpdateAndDeleteTheirOwnAccount() throws Exception {
        mockMvc.perform(json(bobToken, put("/api/users/" + bob.getId()), userJson(bob.getEmail())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Changed"));

        mockMvc.perform(as(bobToken, delete("/api/users/" + bob.getId()))).andExpect(status().isNoContent());
        assertThat(userRepository.existsById(bob.getId())).isFalse();
    }

    @Test
    void admin_canDeleteAnotherUser() throws Exception {
        User admin = register("admin");
        admin.setRole(Role.ADMIN);
        userRepository.save(admin);

        mockMvc.perform(as(login(admin), delete("/api/users/" + bob.getId()))).andExpect(status().isNoContent());
    }

    @Test
    void createUser_byNonAdmin_returns403() throws Exception {
        mockMvc.perform(json(bobToken, post("/api/users"), userJson("new-" + UUID.randomUUID() + "@example.com")))
                .andExpect(status().isForbidden());
    }

    @Test
    void createTask_rejectsAssigneeOutsideTheTeam() throws Exception {
        mockMvc.perform(json(aliceToken, post("/api/tasks"), taskJson(bob)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Assignees must be members of the project's team"));

        mockMvc.perform(json(aliceToken, post("/api/tasks"), taskJson(alice)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.assignees[*].id", hasItem(alice.getId().intValue())))
                .andExpect(jsonPath("$.assignees[*].id", not(hasItem(bob.getId().intValue()))));
    }

    private User register(String name) throws Exception {
        String email = name + "-" + UUID.randomUUID() + "@example.com";
        String body = "{\"email\":\"%s\",\"password\":\"%s\",\"firstName\":\"%s\",\"lastName\":\"Test\"}"
                .formatted(email, PASSWORD, name);

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().is2xxSuccessful());

        return userRepository.findByEmail(email);
    }

    private String login(User user) throws Exception {
        String body = "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(user.getEmail(), PASSWORD);
        String response = mockMvc
                .perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        return objectMapper.readTree(response).get("token").asString();
    }

    private long createAndGetId(String url, String body, String token) throws Exception {
        String response = mockMvc.perform(json(token, post(url), body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        return objectMapper.readTree(response).get("id").asLong();
    }

    private String userJson(String email) {
        return "{\"email\":\"%s\",\"firstName\":\"Changed\",\"lastName\":\"Name\"}".formatted(email);
    }

    private String taskJson(User assignee) {
        return "{\"title\":\"Task\",\"status\":\"todo\",\"projectId\":%d,\"assigneeIds\":[%d]}"
                .formatted(projectId, assignee.getId());
    }

    private MockHttpServletRequestBuilder as(String token, MockHttpServletRequestBuilder request) {
        return request.header("Authorization", "Bearer " + token);
    }

    private MockHttpServletRequestBuilder json(String token, MockHttpServletRequestBuilder request, String body) {
        return as(token, request).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
