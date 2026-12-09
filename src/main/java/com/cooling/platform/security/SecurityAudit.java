package com.cooling.platform.security;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Successful mutation audits participate in the caller's database transaction. */
@Service
@RequiredArgsConstructor
@Slf4j
public class SecurityAudit {
    private final JdbcTemplate jdbc;

    public void success(String action, String target) {
        success(CurrentUser.require().getId(), action, target);
    }

    void success(Long actorId, String action, String target) {
        record(actorId, action, target, "SUCCESS");
    }

    void denied(CurrentUser actor, String action, String target) {
        if (actor == null) {
            return;
        }
        try {
            record(actor.getId(), action, target, "DENIED");
        } catch (DataAccessException ex) {
            // A failure to log must never turn a denied request into an authorized one.
            log.warn("无法记录安全拒绝事件: actorId={}, action={}", actor.getId(), action);
        }
    }

    private void record(Long actorId, String action, String target, String result) {
        jdbc.update("INSERT INTO security_audit(actor_user_id, action, target, result) VALUES (?, ?, ?, ?)",
                actorId, action, target, result);
    }
}
