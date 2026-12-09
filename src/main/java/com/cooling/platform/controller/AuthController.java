package com.cooling.platform.controller;

import com.cooling.platform.common.response.Result;
import com.cooling.platform.dto.AccountRequests;
import com.cooling.platform.security.Accounts;
import com.cooling.platform.security.CurrentUser;
import com.cooling.platform.security.SecurityAudit;
import com.cooling.platform.security.ServletSessions;
import com.cooling.platform.security.UserSummary;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    private final Accounts accounts;
    private final ServletSessions sessions;
    private final SecurityAudit audit;

    @GetMapping("/csrf")
    public Result<Map<String, String>> csrf(HttpServletRequest request) {
        CsrfToken csrf = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        Map<String, String> data = new LinkedHashMap<>();
        data.put("headerName", csrf.getHeaderName());
        data.put("token", csrf.getToken());
        return Result.ok(data);
    }

    @PostMapping(value = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Result<UserSummary> login(@RequestBody AccountRequests.Login body, HttpServletRequest request,
                                     HttpServletResponse response) {
        CurrentUser user = accounts.login(body.getUsername(), body.getPassword());
        sessions.start(user, request, response);
        return Result.ok(new UserSummary(user));
    }

    @GetMapping("/me")
    public Result<UserSummary> me() {
        return Result.ok(new UserSummary(CurrentUser.require()));
    }

    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        try {
            audit.success("LOGOUT", "user:" + CurrentUser.require().getId());
        } finally {
            sessions.end(request, response);
        }
        return Result.ok();
    }

    @PostMapping(value = "/change-password", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Result<Void> changePassword(@RequestBody AccountRequests.ChangePassword body, HttpServletRequest request,
                                       HttpServletResponse response) {
        accounts.changePassword(body.getCurrentPassword(), body.getNewPassword());
        sessions.end(request, response);
        return Result.ok();
    }
}
