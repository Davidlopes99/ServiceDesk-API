package br.com.davidlopes.servicedesk;

import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static br.com.davidlopes.servicedesk.AuthHttpClient.AUTH;
import static br.com.davidlopes.servicedesk.AuthHttpClient.JSON;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresIntegrationTest.ContainerDatabase.class)
@ActiveProfiles("local")
@ExtendWith(OutputCaptureExtension.class)
class DiagnosticsIT extends TicketHttpTest {
    @Test
    void logsOnlyRouteTemplateStatusDurationAndCorrelation(CapturedOutput output) throws Exception {
        try (var owner = browser(); var technician = browser()) {
            login(owner, account("REQUESTER"));
            var opened = open(owner, request());
            assertEquals(201, opened.statusCode());
            String ticket = owner.json(opened).path("id").asText();
            login(technician, account("TECHNICIAN"));
            var token = technician.csrf();
            var denied = technician.post(TICKETS + "/" + ticket + "/comments?q=private-query-marker",
                    JSON, "{\"body\":\"private-comment-marker\"}", token);
            problem(denied, 403, "ACCESS_DENIED");
            var failedLogin = technician.login("private-email@example.invalid", "private-password-marker", technician.csrf());
            assertEquals(401, failedLogin.statusCode());
            String id = denied.headers().firstValue("X-Request-Id").orElseThrow();
            String expected = "requestId=" + id
                    + " method=POST route=/api/v1/tickets/{ticketId}/comments status=403 durationMs=";
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            while (!output.getAll().contains(expected) && System.nanoTime() < deadline) {
                Thread.sleep(10);
            }
            String captured = output.getAll();
            assertTrue(captured.contains(expected));
            for (String privateValue : java.util.List.of(ticket, token.token(), "private-query-marker",
                    "private-comment-marker", "private-email@example.invalid", "private-password-marker")) {
                assertFalse(captured.contains(privateValue), "private input reached application logs");
            }
        }
    }

    @Test
    void rejectsDuplicateJsonFieldsAndSecondDocuments() throws Exception {
        try (var browser = browser()) {
            var csrf = browser.csrf();
            String registration = browser.registration("duplicate@example.invalid", "A synthetic test password");
            String duplicate = registration.substring(0, registration.length() - 1)
                    + ",\"email\":\"another@example.invalid\"}";
            for (String invalid : java.util.List.of(duplicate, registration + " {}")) {
                problem(browser.post(AUTH + "/register", JSON, invalid, csrf), 400, "VALIDATION_ERROR");
            }
        }
    }
}
