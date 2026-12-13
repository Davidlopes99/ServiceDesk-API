package br.com.davidlopes.servicedesk;

import java.io.IOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

final class AuthHttpClient implements AutoCloseable {
    static final String FORM = "application/x-www-form-urlencoded";
    static final String JSON = "application/json";
    static final String AUTH = "/api/v1/auth";

    private final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER);
    private final HttpClient client = HttpClient.newBuilder().cookieHandler(cookies).build();
    private final URI base;
    private final JsonMapper json;

    AuthHttpClient(int port, JsonMapper json) {
        base = URI.create("http://127.0.0.1:" + port);
        this.json = json;
    }

    record Csrf(String header, String token) {
    }

    Csrf csrf() throws IOException, InterruptedException {
        var response = get(AUTH + "/csrf");
        org.junit.jupiter.api.Assertions.assertEquals(200, response.statusCode());
        org.junit.jupiter.api.Assertions.assertEquals("no-store", response.headers().firstValue("Cache-Control").orElse(""));
        var node = json(response);
        return new Csrf(node.get("headerName").asText(), node.get("token").asText());
    }

    HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return client.send(request(path).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> post(String path, String type, String content, Csrf csrf)
            throws IOException, InterruptedException {
        return client.send(postRequest(path, type, content, csrf), HttpResponse.BodyHandlers.ofString());
    }

    CompletableFuture<HttpResponse<String>> registerAsync(String email, String password, Csrf csrf) {
        return client.sendAsync(postRequest(AUTH + "/register", JSON, registration(email, password), csrf),
                HttpResponse.BodyHandlers.ofString());
    }

    String registration(String email, String password) {
        return json.writeValueAsString(Map.of("displayName", "  Pessoa de teste  ", "email", email, "password", password));
    }

    HttpResponse<String> login(String email, String password, Csrf csrf)
            throws IOException, InterruptedException {
        return post(AUTH + "/login", FORM, "email=" + encode(email) + "&password=" + encode(password), csrf);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    String sessionId() {
        return cookies.getCookieStore().getCookies().stream().filter(cookie -> cookie.getName().equals("JSESSIONID"))
                .findFirst().map(HttpCookie::getValue).orElseThrow();
    }

    HttpResponse<String> replaySession(String session) throws IOException, InterruptedException {
        try (HttpClient separate = HttpClient.newHttpClient()) {
            return separate.send(request(AUTH + "/me").header("Cookie", "JSESSIONID=" + session).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
        }
    }

    JsonNode json(HttpResponse<String> response) {
        return json.readTree(response.body());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(15));
    }

    private HttpRequest postRequest(String path, String type, String content, Csrf csrf) {
        HttpRequest.Builder request = request(path);
        if (type != null) {
            request.header("Content-Type", type);
        }
        if (csrf != null) {
            request.header(csrf.header(), csrf.token());
        }
        return request.POST(HttpRequest.BodyPublishers.ofString(content)).build();
    }

    @Override
    public void close() {
        client.close();
    }
}
