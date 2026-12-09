package com.cooling.platform;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static com.cooling.platform.AuthenticatedApiClient.body;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.http.HttpMethod.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "cooling.security.bootstrap.username=security-admin",
        "cooling.security.bootstrap.password=Security-Admin-Password-2026"
})
@ActiveProfiles("test")
@DirtiesContext
class UserAccessFlowTest {

    private static final String ADMIN = "security-admin";
    private static final String ADMIN_PASSWORD = "Security-Admin-Password-2026";
    private static final String TEMP = "Temporary-Password-2026";
    private static final String CHANGED = "User-Changed-Password-2026";

    @LocalServerPort
    private int port;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry props) throws IOException {
        Path dir = Files.createTempDirectory("cooling-rbac-test-");
        Path db = dir.resolve("rbac.db");
        dir.toFile().deleteOnExit();
        db.toFile().deleteOnExit();
        props.add("spring.datasource.url", () -> "jdbc:sqlite:" + db.toAbsolutePath());
    }

    @Test
    void anonymousCsrfSessionRotationAndLogout() throws IOException {
        try (AuthenticatedApiClient user = client()) {
            status(user, 401, GET, "/api/devices", null);
            status(user, 401, POST, "/api/devices", body());
            status(user, 403, POST, "/api/auth/login", body("username", ADMIN, "password", ADMIN_PASSWORD));
            user.refreshCsrf();
            String before = user.sessionId();
            assertNotNull(before);
            status(user, 401, POST, "/api/auth/login", body("username", ADMIN, "password", "Incorrect-Password"));
            assertEquals("ADMIN", user.login(ADMIN, ADMIN_PASSWORD).path("role").asText());
            assertNotEquals(before, user.sessionId());
            assertEquals(403, user.request(POST, "/api/monitor/collect", null, false).getStatusCodeValue());
            status(user, 403, GET, "/api/not-on-allowlist", null);
            user.ok(POST, "/api/auth/logout", null);
            status(user, 401, GET, "/api/auth/me", null);
        }
    }

    @Test
    void operatorsCanWriteOwnDevicesWhileOtherObjectsAreReadOnly() throws IOException {
        try (AuthenticatedApiClient admin = admin(); AuthenticatedApiClient owner = client();
             AuthenticatedApiClient peer = client(); AuthenticatedApiClient viewer = client()) {
            enroll(admin, owner, "device-owner", "OPERATOR");
            enroll(admin, peer, "device-peer", "OPERATOR");
            enroll(admin, viewer, "device-viewer", "VIEWER");
            JsonNode initial = owner.ok(GET, "/api/devices/CH-001", null);
            assertFalse(initial.path("canManage").asBoolean(true), "历史/样例设备无个人归属");
            status(owner, 403, DELETE, "/api/devices/CH-001", null);
            status(viewer, 403, POST, "/api/devices", body("deviceType", "CHILLER", "deviceName", "Forbidden", "zone", "Test"));

            Long viewerId = viewer.ok(GET, "/api/auth/me", null).path("id").asLong();
            String deviceId = owner.ok(POST, "/api/devices", body("deviceType", "CHILLER", "deviceName", "Owner device", "zone", "Test",
                    "createdByUserId", viewerId)).asText();
            String device = "/api/devices/" + deviceId;
            String monitor = "/api/monitor/devices/" + deviceId;
            assertTrue(owner.ok(GET, device, null).path("canManage").asBoolean());
            assertFalse(peer.ok(GET, monitor, null).path("canManage").asBoolean(true));
            assertFalse(viewer.ok(GET, device, null).path("canManage").asBoolean(true));
            assertTrue(admin.ok(GET, monitor, null).path("canManage").asBoolean());
            Map<String, Object> update = body("deviceName", "Owner-renamed", "zone", "Test");
            status(peer, 403, PUT, device, update);
            status(peer, 403, POST, monitor + "/start", null);
            status(peer, 403, POST, monitor + "/stop", null);
            status(peer, 403, DELETE, device, null);
            status(viewer, 403, POST, monitor + "/start", null);
            owner.ok(PUT, device, update);
            owner.ok(POST, monitor + "/start", null);
            assertEquals("RUNNING", peer.ok(GET, monitor, null).path("status").asText());
            owner.ok(POST, monitor + "/stop", null);
            admin.ok(PUT, device, body("deviceName", "Admin edit", "zone", "Test"));
            assertTrue(owner.ok(GET, device, null).path("canManage").asBoolean());
            owner.ok(DELETE, device, null);
            status(owner, 404, GET, device, null);
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM security_audit WHERE action='DEVICE_DELETE' AND target=?", Integer.class, deviceId));
            String next = createDevice(owner, "CHILLER", "Never reuse device id");
            assertNotEquals(deviceId, next);
            admin.ok(DELETE, "/api/devices/" + next, null);
        }
    }

    @Test
    void thresholdCollectionExportAndAccountManagementAreAdministratorOnly() throws IOException {
        try (AuthenticatedApiClient admin = admin(); AuthenticatedApiClient operator = client(); AuthenticatedApiClient viewer = client()) {
            enroll(admin, operator, "admin-route-operator", "OPERATOR");
            enroll(admin, viewer, "admin-route-viewer", "VIEWER");
            for (AuthenticatedApiClient other : new AuthenticatedApiClient[] {operator, viewer}) {
                other.ok(GET, "/api/alarm-thresholds", null);
                other.ok(GET, "/api/logs/run", null);
                other.ok(GET, "/api/logs/alarm", null);
                status(other, 403, GET, "/api/users", null);
                status(other, 403, POST, "/api/users", body("username", "escalate", "displayName", "Test", "role", "ADMIN", "temporaryPassword", TEMP));
                status(other, 403, POST, "/api/monitor/collect", null);
                status(other, 403, GET, "/api/devices/export.csv", null);
                assertNotEquals(200, other.request(GET, "/api/devices/export.csv/", null).getStatusCodeValue());
                status(other, 403, POST, "/api/alarm-thresholds", body());
                status(other, 403, PUT, "/api/alarm-thresholds/1", body());
                status(other, 403, DELETE, "/api/alarm-thresholds/1", null);
                status(other, 403, PATCH, "/api/alarm-thresholds/1/enabled?enabled=false", null);
            }
            assertEquals(200, admin.request(GET, "/api/devices/export.csv", null).getStatusCodeValue());
            assertEquals(2, admin.ok(GET, "/api/users?username=admin-route-&pageNum=1&pageSize=20", null).path("total").asInt());
        }
    }

    @Test
    void alertsUseTrustedDeviceOwnershipAndAuthenticatedHandler() throws IOException {
        try (AuthenticatedApiClient admin = admin(); AuthenticatedApiClient owner = client();
             AuthenticatedApiClient peer = client(); AuthenticatedApiClient viewer = client()) {
            enroll(admin, owner, "alarm-owner", "OPERATOR");
            enroll(admin, peer, "alarm-peer", "OPERATOR");
            enroll(admin, viewer, "alarm-viewer", "VIEWER");
            String ownDevice = createDevice(owner, "CHILLER", "Alarm owner device");
            String peerDevice = createDevice(peer, "CHILLER", "Alarm peer device");
            owner.ok(POST, "/api/monitor/devices/" + ownDevice + "/start", null);
            peer.ok(POST, "/api/monitor/devices/" + peerDevice + "/start", null);
            JsonNode thresholds = admin.ok(GET, "/api/alarm-thresholds?deviceType=CHILLER", null);
            JsonNode supply = null;
            for (JsonNode threshold : thresholds) {
                if ("chilledWaterSupplyTemp".equals(threshold.path("paramKey").asText())) {
                    supply = threshold;
                    break;
                }
            }
            assertNotNull(supply);
            String thresholdPath = "/api/alarm-thresholds/" + supply.path("id").asLong();
            Map<String, Object> threshold = body("deviceType", "CHILLER", "paramKey", "chilledWaterSupplyTemp", "compareOp", "GT",
                    "thresholdValue", 1.0, "alarmLevel", "CRITICAL", "enabled", true);
            admin.ok(PUT, thresholdPath, threshold);
            try {
                admin.ok(POST, "/api/monitor/collect", null);
                JsonNode own = alarmFor(owner, ownDevice);
                JsonNode other = alarmFor(owner, peerDevice);
                assertTrue(own.path("canHandle").asBoolean());
                assertFalse(other.path("canHandle").asBoolean(true));
                assertFalse(alarmFor(viewer, ownDevice).path("canHandle").asBoolean(true));
                assertFalse(alarmFor(owner, "CH-001").path("canHandle").asBoolean(true));
                String ownHandle = "/api/alarms/" + own.path("id").asLong() + "/handle";
                String otherHandle = "/api/alarms/" + other.path("id").asLong() + "/handle";
                Map<String, Object> measure = body("measure", "Adjusted temperature", "handler", "someone-else");
                status(peer, 403, PATCH, ownHandle, measure);
                status(owner, 403, PATCH, otherHandle, measure);
                status(viewer, 403, PATCH, ownHandle, measure);
                owner.ok(DELETE, "/api/devices/" + ownDevice, null);
                assertTrue(alarmFor(owner, ownDevice).path("canHandle").asBoolean(), "Immutable alert owner snapshot survives device deletion");
                owner.ok(PATCH, ownHandle, measure);
                JsonNode handled = owner.ok(GET, "/api/alarms?deviceId=" + ownDevice + "&status=HANDLED", null).path("list").get(0);
                assertEquals("alarm-owner", handled.path("handler").asText());
                assertFalse(handled.path("canHandle").asBoolean(true));
                status(owner, 400, PATCH, ownHandle, measure);
                admin.ok(PATCH, otherHandle, body("measure", "Checked"));
            } finally {
                threshold.put("thresholdValue", supply.path("thresholdValue").asDouble());
                admin.ok(PUT, thresholdPath, threshold);
                admin.ok(DELETE, "/api/devices/" + peerDevice, null);
            }
        }
    }

    @Test
    void accountLifecycleRevokesOldSessionsAndForcesTemporaryPasswordChange() throws IOException {
        try (AuthenticatedApiClient admin = admin(); AuthenticatedApiClient operator = client(); AuthenticatedApiClient concurrent = client()) {
            long adminId = admin.ok(GET, "/api/auth/me", null).path("id").asLong();
            status(admin, 403, PATCH, "/api/users/" + adminId, body("enabled", false));
            long id = enroll(admin, operator, "account-lifecycle", "OPERATOR");
            String path = "/api/users/" + id;
            concurrent.login("account-lifecycle", CHANGED);
            admin.ok(PATCH, path, body("role", "VIEWER"));
            status(operator, 401, GET, "/api/auth/me", null);
            status(concurrent, 401, GET, "/api/devices", null);
            assertEquals("VIEWER", operator.login("account-lifecycle", CHANGED).path("role").asText());
            admin.ok(PATCH, path, body("enabled", false));
            status(operator, 401, GET, "/api/auth/me", null);
            operator.refreshCsrf();
            status(operator, 401, POST, "/api/auth/login", body("username", "account-lifecycle", "password", CHANGED));
            admin.ok(PATCH, path, body("enabled", true));
            operator.login("account-lifecycle", CHANGED);
            admin.ok(POST, path + "/reset-password", body("temporaryPassword", TEMP));
            status(operator, 401, GET, "/api/auth/me", null);
            assertTrue(operator.login("account-lifecycle", TEMP).path("mustChangePassword").asBoolean());
            status(operator, 403, GET, "/api/devices", null);
            status(admin, 409, POST, "/api/users", body("username", "ACCOUNT-LIFECYCLE", "displayName", "Duplicate", "role", "VIEWER", "temporaryPassword", TEMP));
            assertFalse(admin.ok(GET, "/api/users?username=account-lifecycle", null).path("list").get(0).has("passwordHash"));
        }
    }

    private AuthenticatedApiClient client() {
        return new AuthenticatedApiClient(port, json);
    }

    private AuthenticatedApiClient admin() throws IOException {
        AuthenticatedApiClient admin = client();
        admin.login(ADMIN, ADMIN_PASSWORD);
        return admin;
    }

    private long enroll(AuthenticatedApiClient admin, AuthenticatedApiClient actor, String name, String role) throws IOException {
        JsonNode account = admin.ok(POST, "/api/users", body("username", name, "displayName", name, "role", role, "temporaryPassword", TEMP));
        assertTrue(actor.login(name, TEMP).path("mustChangePassword").asBoolean());
        status(actor, 403, GET, "/api/devices", null);
        actor.ok(POST, "/api/auth/change-password", body("currentPassword", TEMP, "newPassword", CHANGED));
        status(actor, 401, GET, "/api/auth/me", null);
        assertFalse(actor.login(name, CHANGED).path("mustChangePassword").asBoolean(true));
        return account.path("id").asLong();
    }

    private static String createDevice(AuthenticatedApiClient actor, String type, String name) throws IOException {
        return actor.ok(POST, "/api/devices", body("deviceType", type, "deviceName", name, "zone", "Test")).asText();
    }

    private static JsonNode alarmFor(AuthenticatedApiClient actor, String deviceId) throws IOException {
        JsonNode alarm = actor.ok(GET, "/api/alarms?deviceId=" + deviceId + "&status=UNHANDLED", null).path("list").get(0);
        assertNotNull(alarm, "No alert for " + deviceId);
        return alarm;
    }

    private void status(AuthenticatedApiClient client, int expected, HttpMethod method, String path, Object value) throws IOException {
        ResponseEntity<String> response = client.request(method, path, value);
        assertEquals(expected, response.getStatusCodeValue(), method + " " + path);
        assertEquals(expected, json.readTree(response.getBody()).path("code").asInt(), method + " " + path);
    }
}
