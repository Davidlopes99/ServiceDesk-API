package br.com.davidlopes.servicedesk;

import java.net.HttpCookie;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import jakarta.servlet.ServletContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.databind.json.JsonMapper;
import br.com.davidlopes.servicedesk.identity.AccountPrincipal;

import static br.com.davidlopes.servicedesk.AuthHttpClient.AUTH;
import static br.com.davidlopes.servicedesk.AuthHttpClient.FORM;
import static br.com.davidlopes.servicedesk.AuthHttpClient.JSON;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresIntegrationTest.ContainerDatabase.class, AuthIT.FailureFixture.class})
@ActiveProfiles("local")
class AuthIT extends PostgresIntegrationTest {

    private static final String PASSWORD = "Only a test password!";
    private final String domain = "@e2-" + UUID.randomUUID() + ".invalid";

    @LocalServerPort int port;
    @Autowired JsonMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired TransactionTemplate transaction;
    @Autowired ServletContext servlet;
    @Autowired WebApplicationContext webContext;

    @AfterEach
    void removeFixtures() {
        jdbc.update("DELETE FROM users WHERE email_normalized LIKE ?", "%" + domain);
    }

    @Test
    void registrationPersistsNormalizedAccountAndDoesNotAuthenticate() throws Exception {
        try (AuthHttpClient browser = browser()) {
            String email = "person" + domain;
            var response = browser.post(AUTH + "/register", JSON,
                    browser.registration("  " + email.toUpperCase(java.util.Locale.ROOT) + "  ", PASSWORD), browser.csrf());
            assertEquals(201, response.statusCode());
            var body = browser.json(response);
            assertEquals(3, body.size());
            assertEquals("Pessoa de teste", body.get("displayName").asText());
            assertEquals("REQUESTER", body.get("role").asText());
            UUID id = UUID.fromString(body.get("id").asText());
            assertFalse(response.body().contains(email));
            assertFalse(response.body().contains(PASSWORD));
            assertEquals(email, jdbc.queryForObject("SELECT email_normalized FROM users WHERE id = ?", String.class, id));
            String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, id);
            assertTrue(hash.startsWith("{bcrypt}"));
            assertTrue(encoder.matches(PASSWORD, hash));
            assertFalse(response.body().contains(hash));
            problem(browser.get(AUTH + "/me"), 401, "AUTHENTICATION_REQUIRED");
        }
    }

    @Test
    void rejectsInvalidFieldsUnknownPropertiesAndRoleEscalation() throws Exception {
        try (AuthHttpClient browser = browser()) {
            var csrf = browser.csrf();
            var invalid = browser.post(AUTH + "/register", JSON,
                    "{\"displayName\":\"x\",\"email\":\"invalido\",\"password\":\"curta\"}", csrf);
            problem(invalid, 400, "VALIDATION_ERROR");
            assertEquals(3, browser.json(invalid).get("errors").size());
            assertFalse(invalid.body().contains("curta"));
            String email = "extra" + domain;
            String valid = browser.registration(email, PASSWORD);
            for (String extra : List.of(",\"role\":\"ADMIN\"}", ",\"internal\":true}")) {
                problem(browser.post(AUTH + "/register", JSON, valid.substring(0, valid.length() - 1) + extra, csrf),
                        400, "VALIDATION_ERROR");
            }
            problem(browser.post(AUTH + "/register", "text/plain", valid, csrf), 415, "UNSUPPORTED_MEDIA_TYPE");
            assertEquals(0L, count(email));
        }
    }

    @Test
    void bcryptAcceptsExactly72Utf8BytesAndRejectsMoreWithoutTruncating() throws Exception {
        try (AuthHttpClient browser = browser()) {
            var csrf = browser.csrf();
            String email = "limit" + domain;
            String password = "é".repeat(36);
            assertEquals(201, browser.post(AUTH + "/register", JSON,
                    browser.registration(email, password), csrf).statusCode());
            problem(browser.post(AUTH + "/register", JSON,
                    browser.registration("oversize" + domain, password + "a"), csrf), 400, "VALIDATION_ERROR");
            problem(browser.login(email, password + "a", csrf), 400, "VALIDATION_ERROR");
            assertEquals(204, browser.login(email, password, csrf).statusCode());
        }
    }

    @Test
    void rejectsDuplicateEmailAfterNormalization() throws Exception {
        try (AuthHttpClient browser = browser()) {
            var csrf = browser.csrf();
            String email = "duplicate" + domain;
            assertEquals(201, browser.post(AUTH + "/register", JSON, browser.registration(email, PASSWORD), csrf).statusCode());
            problem(browser.post(AUTH + "/register", JSON,
                    browser.registration(" " + email.toUpperCase(java.util.Locale.ROOT), PASSWORD), csrf),
                    409, "EMAIL_UNAVAILABLE");
            assertEquals(1L, count(email));
        }
    }

    @Test
    void concurrentRegistrationsReachPostgresTogetherAndOnlyOneCommits() throws Exception {
        try (AuthHttpClient first = browser(); AuthHttpClient second = browser()) {
            var firstCsrf = first.csrf();
            var secondCsrf = second.csrf();
            String email = "race" + domain;
            var pending = transaction.execute(status -> {
                jdbc.execute("LOCK TABLE users IN SHARE MODE");
                var one = first.registerAsync(email, PASSWORD, firstCsrf);
                var two = second.registerAsync(email, PASSWORD, secondCsrf);
                long deadline = System.nanoTime() + Duration.ofSeconds(8).toNanos();
                while (System.nanoTime() < deadline) {
                    Long blocked = jdbc.queryForObject("""
                            SELECT count(*) FROM pg_locks
                            WHERE relation = 'users'::regclass AND mode = 'RowExclusiveLock' AND NOT granted
                            """, Long.class);
                    if (blocked != null && blocked >= 2) {
                        return List.of(one, two);
                    }
                    LockSupport.parkNanos(Duration.ofMillis(20).toNanos());
                }
                throw new AssertionError("Os dois INSERTs deveriam aguardar a liberação da tabela");
            });
            List<HttpResponse<String>> responses = List.of(
                    pending.get(0).get(10, TimeUnit.SECONDS), pending.get(1).get(10, TimeUnit.SECONDS));
            assertEquals(List.of(201, 409), responses.stream().map(HttpResponse::statusCode).sorted().toList());
            problem(responses.stream().filter(response -> response.statusCode() == 409).findFirst().orElseThrow(),
                    409, "EMAIL_UNAVAILABLE");
            assertEquals(1L, count(email));
        }
    }

    @Test
    void loginAndLogoutRotateSessionAndCsrfAndPreventReuse() throws Exception {
        try (AuthHttpClient browser = browser()) {
            String email = "login" + domain;
            var csrfBefore = browser.csrf();
            assertEquals(201, browser.post(AUTH + "/register", JSON,
                    browser.registration(email, PASSWORD), csrfBefore).statusCode());
            String anonymous = browser.sessionId();
            var login = browser.login(email, PASSWORD, csrfBefore);
            assertEquals(204, login.statusCode());
            assertEquals("", login.body());
            String authenticated = browser.sessionId();
            assertNotEquals(anonymous, authenticated);
            String cookie = login.headers().firstValue("Set-Cookie").orElseThrow().toLowerCase(java.util.Locale.ROOT);
            assertTrue(cookie.contains("httponly") && cookie.contains("samesite=lax") && !cookie.contains("; secure"));
            assertEquals(30, servlet.getSessionTimeout());
            var me = browser.get(AUTH + "/me");
            assertEquals(200, me.statusCode());
            assertEquals(3, browser.json(me).size());
            assertFalse(me.body().contains(email));
            problem(browser.replaySession(anonymous), 401, "AUTHENTICATION_REQUIRED");
            assertNotEquals(204, browser.get(AUTH + "/logout").statusCode());
            problem(browser.post(AUTH + "/logout", null, "", null), 403, "INVALID_CSRF_TOKEN");
            problem(browser.post(AUTH + "/logout", null, "", csrfBefore), 403, "INVALID_CSRF_TOKEN");
            var csrfAfter = browser.csrf();
            var logout = browser.post(AUTH + "/logout", null, "", csrfAfter);
            assertEquals(204, logout.statusCode());
            assertTrue(logout.headers().allValues("Set-Cookie").stream()
                    .flatMap(value -> HttpCookie.parse(value).stream())
                    .anyMatch(cookieToRemove -> cookieToRemove.getName().equals("JSESSIONID")
                            && cookieToRemove.hasExpired()));
            problem(browser.get(AUTH + "/me"), 401, "AUTHENTICATION_REQUIRED");
            problem(browser.replaySession(authenticated), 401, "AUTHENTICATION_REQUIRED");
            browser.csrf();
            problem(browser.login(email, PASSWORD, csrfAfter), 403, "INVALID_CSRF_TOKEN");
            assertEquals(204, browser.login(email, PASSWORD, browser.csrf()).statusCode());
        }
    }

    @Test
    void securityHonorsCsrfAndStatusPrecedence() throws Exception {
        try (AuthHttpClient browser = browser()) {
            var csrf = browser.csrf();
            var invalid = new AuthHttpClient.Csrf(csrf.header(), "wrong-token");
            String email = "csrf" + domain;
            problem(browser.login(email, PASSWORD, invalid), 403, "INVALID_CSRF_TOKEN");
            problem(browser.post(AUTH + "/register", JSON, browser.registration(email, PASSWORD), null),
                    403, "INVALID_CSRF_TOKEN");
            problem(browser.post(AUTH + "/logout", null, "", invalid), 401, "AUTHENTICATION_REQUIRED");
            problem(browser.post(AUTH + "/logout", null, "", csrf), 401, "AUTHENTICATION_REQUIRED");
            problem(browser.post(AUTH + "/login", JSON, "{}", csrf), 415, "UNSUPPORTED_MEDIA_TYPE");
            problem(browser.post(AUTH + "/login", FORM, "email=bad", csrf), 400, "VALIDATION_ERROR");
            assertEquals(0L, count(email));
        }
    }

    @Test
    void loginFailureIsEquivalentForUnknownUserAndWrongPassword() throws Exception {
        try (AuthHttpClient browser = browser()) {
            var csrf = browser.csrf();
            String email = "known" + domain;
            assertEquals(201, browser.post(AUTH + "/register", JSON,
                    browser.registration(email, PASSWORD), csrf).statusCode());
            var wrong = browser.login(email, "different test password", csrf);
            var unknown = browser.login("unknown" + domain, PASSWORD, csrf);
            problem(wrong, 401, "INVALID_CREDENTIALS");
            problem(unknown, 401, "INVALID_CREDENTIALS");
            var first = mapper.readTree(wrong.body()).deepCopy();
            var second = mapper.readTree(unknown.body()).deepCopy();
            ((tools.jackson.databind.node.ObjectNode) first).remove("requestId");
            ((tools.jackson.databind.node.ObjectNode) second).remove("requestId");
            assertEquals(first, second);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"TECHNICIAN", "ADMIN"})
    void privilegedAccountsLoadTheirPersistedRole(String role) throws Exception {
        String email = role.toLowerCase(java.util.Locale.ROOT) + domain;
        jdbc.update("INSERT INTO users(id,email_normalized,display_name,password_hash,role) VALUES (?,?,?,?,?)",
                UUID.randomUUID(), email, "Role fixture", encoder.encode(PASSWORD), role);
        try (AuthHttpClient browser = browser()) {
            assertEquals(204, browser.login(email, PASSWORD, browser.csrf()).statusCode());
            var response = browser.get(AUTH + "/me");
            assertEquals(200, response.statusCode());
            assertEquals(role, browser.json(response).get("role").asText());
        }
    }

    @Test
    void authenticationErasesTheCredentialsBeforeSavingTheSecurityContext() throws Exception {
        String email = "session-context" + domain;
        jdbc.update("INSERT INTO users(id,email_normalized,display_name,password_hash,role) VALUES (?,?,?,?,?)",
                UUID.randomUUID(), email, "Role fixture", encoder.encode(PASSWORD), "TECHNICIAN");
        var mvc = MockMvcBuilders.webAppContextSetup(webContext).apply(springSecurity()).build();
        var result = mvc.perform(post(AUTH + "/login").contentType(FORM)
                .param("email", email).param("password", PASSWORD).with(csrf().asHeader())).andReturn();
        assertEquals(204, result.getResponse().getStatus());
        var session = result.getRequest().getSession(false);
        assertNotNull(session);
        var context = assertInstanceOf(SecurityContext.class, session.getAttribute(SPRING_SECURITY_CONTEXT_KEY));
        var principal = assertInstanceOf(AccountPrincipal.class, context.getAuthentication().getPrincipal());
        assertNull(context.getAuthentication().getCredentials());
        assertNull(principal.getPassword());
        assertEquals("ROLE_TECHNICIAN", principal.getAuthorities().getFirst().getAuthority());
    }

    @Test
    void mvcAndSecurityShareProblemFormatWithoutExposingServerDetails() throws Exception {
        try (AuthHttpClient browser = browser()) {
            problem(browser.get("/no-such-resource"), 404, "NOT_FOUND");
            assertEquals(201, browser.post(AUTH + "/register", JSON,
                    browser.registration("error" + domain, PASSWORD), browser.csrf()).statusCode());
            assertEquals(204, browser.login("error" + domain, PASSWORD, browser.csrf()).statusCode());
            var failure = browser.get("/api/testing/failure");
            problem(failure, 500, "INTERNAL_ERROR");
            assertFalse(failure.body().contains("confidential fixture"));
            assertFalse(failure.body().contains("IllegalStateException"));
        }
    }

    private AuthHttpClient browser() {
        return new AuthHttpClient(port, mapper);
    }

    private long count(String email) {
        return jdbc.queryForObject("SELECT count(*) FROM users WHERE email_normalized = ?", Long.class, email);
    }

    private void problem(HttpResponse<String> response, int status, String code) {
        assertEquals(status, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/problem+json"));
        var body = mapper.readTree(response.body());
        assertEquals(status, body.path("status").asInt());
        assertEquals(code, body.path("code").asText());
        String id = response.headers().firstValue("X-Request-Id").orElseThrow();
        assertEquals(UUID.fromString(id).toString(), body.path("requestId").asText());
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FailureFixture {
        @Bean
        FailureEndpoint failureEndpoint() {
            return new FailureEndpoint();
        }
    }

    @RestController
    static class FailureEndpoint {
        @GetMapping("/api/testing/failure")
        void fail() {
            throw new IllegalStateException("confidential fixture");
        }
    }
}
