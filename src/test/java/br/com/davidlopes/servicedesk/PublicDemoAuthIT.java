package br.com.davidlopes.servicedesk;

import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import tools.jackson.databind.json.JsonMapper;

import static br.com.davidlopes.servicedesk.AuthHttpClient.AUTH;
import static br.com.davidlopes.servicedesk.AuthHttpClient.JSON;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresIntegrationTest.ContainerDatabase.class)
@ActiveProfiles({"local", "public-demo"})
class PublicDemoAuthIT extends PostgresIntegrationTest {

    @LocalServerPort int port;
    @Autowired JsonMapper mapper;

    @Test
    void requiresSecureCookiesEvenIfTheLocalProfileIsAlsoSelected() throws Exception {
        try (var browser = new AuthHttpClient(port, mapper)) {
            var response = browser.get(AUTH + "/csrf");
            assertEquals(200, response.statusCode());
            String cookie = response.headers().firstValue("Set-Cookie").orElseThrow().toLowerCase(Locale.ROOT);
            assertTrue(cookie.contains("secure") && cookie.contains("httponly") && cookie.contains("samesite=lax"));
        }
    }

    @Test
    void registrationIsDisabledEvenWithAValidCsrfToken() throws Exception {
        try (var browser = new AuthHttpClient(port, mapper)) {
            var request = browser.get(AUTH + "/csrf");
            var csrfJson = browser.json(request);
            var token = new AuthHttpClient.Csrf(csrfJson.get("headerName").asText(), csrfJson.get("token").asText());
            // A client on plain HTTP must not send a Secure cookie. Replay it explicitly to exercise the server policy.
            String session = request.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
            try (var http = java.net.http.HttpClient.newHttpClient()) {
                var response = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(
                                "http://127.0.0.1:" + port + AUTH + "/register"))
                        .header("Cookie", session).header(token.header(), token.token()).header("Content-Type", JSON)
                        .POST(java.net.http.HttpRequest.BodyPublishers.ofString(
                                browser.registration("blocked@example.invalid", "Only an example password!")))
                        .build(), java.net.http.HttpResponse.BodyHandlers.ofString());
                assertEquals(403, response.statusCode());
                assertEquals("REGISTRATION_DISABLED", browser.json(response).get("code").asText());
            }
        }
    }

    @Test
    void documentationIsUnavailableEvenWhenLocalIsAlsoSelected() throws Exception {
        try (var browser = new AuthHttpClient(port, mapper)) {
            for (String route : java.util.List.of("/v3/api-docs", "/v3/api-docs.yaml",
                    "/v3/api-docs/swagger-config", "/swagger-ui.html", "/swagger-ui/index.html",
                    "/webjars/swagger-ui/5.36.0/index.html")) {
                assertEquals(404, browser.get(route).statusCode(), route);
            }
        }
    }
}
