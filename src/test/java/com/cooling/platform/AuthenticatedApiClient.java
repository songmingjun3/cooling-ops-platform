package com.cooling.platform;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.http.impl.client.BasicCookieStore;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;

import java.io.IOException;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Real HTTP, isolated cookie jar and CSRF token per user. */
final class AuthenticatedApiClient implements AutoCloseable {

    private final String origin;
    private final ObjectMapper json;
    private final BasicCookieStore cookies = new BasicCookieStore();
    private final CloseableHttpClient http = HttpClients.custom()
            .setDefaultCookieStore(cookies).disableRedirectHandling().build();
    private final TestRestTemplate rest = new TestRestTemplate();
    private String csrfHeader;
    private String csrfToken;

    AuthenticatedApiClient(int port, ObjectMapper json) {
        this.origin = "http://127.0.0.1:" + port;
        this.json = json;
        rest.getRestTemplate().setRequestFactory(new HttpComponentsClientHttpRequestFactory(http));
    }

    void refreshCsrf() throws IOException {
        JsonNode csrf = ok(HttpMethod.GET, "/api/auth/csrf", null);
        csrfHeader = csrf.path("headerName").asText();
        csrfToken = csrf.path("token").asText();
    }

    JsonNode login(String username, String password) throws IOException {
        refreshCsrf();
        JsonNode user = ok(HttpMethod.POST, "/api/auth/login", body("username", username, "password", password));
        refreshCsrf();
        return user;
    }

    String sessionId() {
        return cookies.getCookies().stream().filter(cookie -> "JSESSIONID".equals(cookie.getName()))
                .map(cookie -> cookie.getValue()).findFirst().orElse(null);
    }

    ResponseEntity<String> request(HttpMethod method, String path, Object value) {
        return request(method, path, value, true);
    }

    ResponseEntity<String> request(HttpMethod method, String path, Object value, boolean withCsrf) {
        HttpHeaders headers = new HttpHeaders();
        if (value != null) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        if (withCsrf && csrfToken != null && method != HttpMethod.GET && method != HttpMethod.HEAD) {
            headers.set(csrfHeader, csrfToken);
        }
        return rest.exchange(URI.create(origin + path), method, new HttpEntity<>(value, headers), String.class);
    }

    ResponseEntity<byte[]> download(String path) {
        return rest.getForEntity(URI.create(origin + path), byte[].class);
    }

    JsonNode ok(HttpMethod method, String path, Object value) throws IOException {
        ResponseEntity<String> response = request(method, path, value);
        assertEquals(200, response.getStatusCodeValue(), method + " " + path);
        JsonNode wrapper = json.readTree(response.getBody());
        assertEquals(0, wrapper.path("code").asInt(), method + " " + path);
        return wrapper.path("data");
    }

    static Map<String, Object> body(Object... values) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < values.length; i += 2) {
            map.put((String) values[i], values[i + 1]);
        }
        return map;
    }

    @Override
    public void close() throws IOException {
        http.close();
    }
}
