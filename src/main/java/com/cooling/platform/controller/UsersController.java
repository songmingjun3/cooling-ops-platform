package com.cooling.platform.controller;

import com.cooling.platform.common.response.PageResult;
import com.cooling.platform.common.response.Result;
import com.cooling.platform.dto.AccountRequests;
import com.cooling.platform.security.AccountRole;
import com.cooling.platform.security.Accounts;
import com.cooling.platform.security.UserSummary;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UsersController {
    private final Accounts accounts;

    @GetMapping
    public Result<PageResult<UserSummary>> list(@RequestParam(required = false) String username,
                                               @RequestParam(required = false) AccountRole role,
                                               @RequestParam(required = false) Boolean enabled,
                                               @RequestParam(defaultValue = "1") int pageNum,
                                               @RequestParam(defaultValue = "10") int pageSize) {
        return Result.ok(accounts.list(username, role, enabled, pageNum, pageSize));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public Result<UserSummary> create(@RequestBody AccountRequests.Create body) {
        return Result.ok(accounts.create(body.getUsername(), body.getDisplayName(), body.getRole(), body.getTemporaryPassword()));
    }

    @PatchMapping(value = "/{userId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Result<UserSummary> edit(@PathVariable long userId, @RequestBody AccountRequests.Edit body) {
        return Result.ok(accounts.edit(userId, body.getDisplayName(), body.getRole(), body.getEnabled()));
    }

    @PostMapping(value = "/{userId}/reset-password", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Result<Void> resetPassword(@PathVariable long userId, @RequestBody AccountRequests.Reset body) {
        accounts.resetPassword(userId, body.getTemporaryPassword());
        return Result.ok();
    }
}
