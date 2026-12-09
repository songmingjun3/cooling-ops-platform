package com.cooling.platform.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.servlet.DispatcherType;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

final class CoarseAuthorizationFilter extends OncePerRequestFilter {
    private static final Set<String> STATIC = new HashSet<>(Arrays.asList(
            "/", "/index.html", "/css/app.css", "/js/common.js", "/js/dashboard.js", "/js/device.js",
            "/js/monitor.js", "/js/alarm.js", "/js/analysis.js", "/js/auth.js", "/js/users.js"));
    private static final Set<String> READS = new HashSet<>(Arrays.asList(
            "/api/devices", "/api/monitor/devices", "/api/alarms", "/api/alarm-thresholds",
            "/api/statistics/overview", "/api/statistics/trend", "/api/logs/run", "/api/logs/alarm"));
    private static final String DEVICE_ID = "[A-Za-z0-9_-]{1,128}";
    private static final String ROW_ID = "[0-9]{1,19}";
    private static final Pattern DEVICE = Pattern.compile("/api/devices/" + DEVICE_ID);
    private static final Pattern MONITOR_DEVICE = Pattern.compile("/api/monitor/devices/" + DEVICE_ID);
    private static final Pattern MONITOR_STATE = Pattern.compile("/api/monitor/devices/" + DEVICE_ID + "/(?:start|stop)");
    private static final Pattern ALARM_HANDLE = Pattern.compile("/api/alarms/" + ROW_ID + "/handle");
    private static final Pattern THRESHOLD = Pattern.compile("/api/alarm-thresholds/" + ROW_ID);
    private static final Pattern THRESHOLD_ENABLED = Pattern.compile("/api/alarm-thresholds/" + ROW_ID + "/enabled");
    private static final Pattern USER = Pattern.compile("/api/users/" + ROW_ID);
    private static final Pattern USER_RESET = Pattern.compile("/api/users/" + ROW_ID + "/reset-password");

    private final AccountStore store;
    private final ServletSessions sessions;
    private final SecurityAudit audit;
    private final ObjectMapper json;

    CoarseAuthorizationFilter(AccountStore store, ServletSessions sessions, SecurityAudit audit, ObjectMapper json) {
        this.store = store;
        this.sessions = sessions;
        this.audit = audit;
        this.json = json;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // Match the external path without normalizing it. The strict firewall also rejects encoded separators,
        // path parameters and unnormalized paths before reaching this filter. Avoid servlet/MVC alias matches.
        String path = request.getRequestURI().substring(request.getContextPath().length());
        String method = request.getMethod();
        if ((("GET".equals(method) || "HEAD".equals(method)) && STATIC.contains(path))
                || (request.getDispatcherType() == DispatcherType.ERROR && "/error".equals(path))) {
            CsrfFilter.skipRequest(request); // Static reads do not need to allocate anonymous sessions.
            chain.doFilter(request, response);
            return;
        }

        Permission permission = permission(method, path);
        CurrentUser user = authenticatedUser(request, response);
        if (user == null && permission != Permission.CSRF && permission != Permission.LOGIN) {
            SecurityConfiguration.writeError(json, response, 401, "请先登录");
            return;
        }
        if (permission == null) {
            SecurityConfiguration.writeError(json, response, 403, "请求的接口未开放");
            return;
        }
        String target = method + " " + path;
        if (user != null && user.isMustChangePassword() && permission != Permission.CSRF
                && permission != Permission.SELF_SERVICE) {
            audit.denied(user, "HTTP_PASSWORD_CHANGE_REQUIRED", target);
            SecurityConfiguration.writeError(json, response, 403, "请先修改临时密码");
            return;
        }
        if ((permission == Permission.ADMIN && !user.isAdmin())
                || (permission == Permission.OPERATE && !user.isAdmin() && !user.isOperator())) {
            audit.denied(user, "HTTP_ROLE_DENIED", target);
            SecurityConfiguration.writeError(json, response, 403, "没有权限执行此操作");
            return;
        }
        chain.doFilter(request, response);
        if (response.getStatus() == 403) {
            // Covers CSRF failures and controller/ownership denials after their transaction rolled back.
            audit.denied(user, "HTTP_REQUEST_DENIED", target);
        }
    }

    private CurrentUser authenticatedUser(HttpServletRequest request, HttpServletResponse response) {
        CurrentUser saved = CurrentUser.optional();
        if (saved == null) {
            return null;
        }
        CurrentUser active = store.byId(saved.getId());
        if (active == null || !active.isEnabled() || active.getSessionVersion() != saved.getSessionVersion()
                || active.getRole() != saved.getRole() || active.isMustChangePassword() != saved.isMustChangePassword()) {
            sessions.end(request, response);
            return null;
        }
        if (!Objects.equals(active.getDisplayName(), saved.getDisplayName())) {
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(active.authentication());
            SecurityContextHolder.setContext(context);
        }
        return active;
    }

    private static Permission permission(String method, String path) {
        switch (method) {
            case "GET":
                switch (path) {
                    case "/api/auth/csrf": return Permission.CSRF;
                    case "/api/auth/me": return Permission.SELF_SERVICE;
                    case "/api/monitor/acquisition": return Permission.READ;
                    case "/api/users":
                    case "/api/devices/export.csv": return Permission.ADMIN;
                    case "/api/devices/group-by-zone": return Permission.READ;
                    default:
                        return READS.contains(path) || DEVICE.matcher(path).matches() || MONITOR_DEVICE.matcher(path).matches()
                                ? Permission.READ : null;
                }
            case "POST":
                switch (path) {
                    case "/api/auth/login": return Permission.LOGIN;
                    case "/api/auth/change-password":
                    case "/api/auth/logout": return Permission.SELF_SERVICE;
                    case "/api/alarms/batch-handle": return Permission.OPERATE;
                    case "/api/users":
                    case "/api/alarm-thresholds":
                    case "/api/monitor/collect": return Permission.ADMIN;
                    case "/api/devices": return Permission.OPERATE;
                    default:
                        if (USER_RESET.matcher(path).matches()) {
                            return Permission.ADMIN;
                        }
                        return MONITOR_STATE.matcher(path).matches() ? Permission.OPERATE : null;
                }
            case "PUT":
            case "DELETE":
                // 采集周期属于全局运行参数，只有管理员能改
                if ("/api/monitor/acquisition".equals(path)) {
                    return Permission.ADMIN;
                }
                if (THRESHOLD.matcher(path).matches()) {
                    return Permission.ADMIN;
                }
                return !"/api/devices/group-by-zone".equals(path) && DEVICE.matcher(path).matches()
                        ? Permission.OPERATE : null;
            case "PATCH":
                if (USER.matcher(path).matches() || THRESHOLD_ENABLED.matcher(path).matches()) {
                    return Permission.ADMIN;
                }
                return ALARM_HANDLE.matcher(path).matches() ? Permission.OPERATE : null;
            default:
                return null;
        }
    }

    private enum Permission {
        CSRF, LOGIN, SELF_SERVICE, READ, OPERATE, ADMIN
    }
}
