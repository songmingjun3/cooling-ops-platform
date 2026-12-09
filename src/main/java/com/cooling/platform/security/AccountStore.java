package com.cooling.platform.security;

import com.cooling.platform.common.response.PageResult;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;

@Repository
@RequiredArgsConstructor
class AccountStore {
    private static final String COLUMNS = "id, username, display_name, role, enabled, must_change_password, session_version";
    private static final RowMapper<CurrentUser> USER = (rs, index) -> new CurrentUser(
            rs.getLong("id"), rs.getString("username"), rs.getString("display_name"),
            AccountRole.valueOf(rs.getString("role")), rs.getBoolean("enabled"),
            rs.getBoolean("must_change_password"), rs.getLong("session_version"));

    private final JdbcTemplate jdbc;

    CurrentUser byId(long id) {
        return first(jdbc.query("SELECT " + COLUMNS + " FROM app_user WHERE id = ?", USER, id));
    }

    CurrentUser byUsername(String username) {
        return first(jdbc.query("SELECT " + COLUMNS + " FROM app_user WHERE username = ?", USER, username));
    }

    Login login(String username) {
        return first(jdbc.query("SELECT " + COLUMNS + ", password_hash FROM app_user WHERE username = ?",
                (rs, index) -> new Login(USER.mapRow(rs, index), rs.getString("password_hash")), username));
    }

    String passwordHash(long id) {
        return jdbc.queryForObject("SELECT password_hash FROM app_user WHERE id = ?", String.class, id);
    }

    boolean hasAnyUsers() {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM app_user)", Boolean.class));
    }

    boolean hasAnotherEnabledAdmin(long id) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM app_user WHERE role = 'ADMIN' AND enabled = 1 AND id <> ?)",
                Boolean.class, id));
    }

    // The first statement in a mutation both confirms the session and takes SQLite's writer lock.
    // Any other writer must finish before we read the target and check account invariants.
    boolean lockCurrentUser(CurrentUser actor) {
        return jdbc.update("UPDATE app_user SET session_version = session_version "
                        + "WHERE id = ? AND enabled = 1 AND role = ? AND session_version = ?",
                actor.getId(), actor.getRole().name(), actor.getSessionVersion()) == 1;
    }

    boolean insertBootstrap(String username, String passwordHash) {
        return jdbc.update("INSERT INTO app_user(username, display_name, password_hash, role, must_change_password) "
                        + "SELECT ?, ?, ?, 'ADMIN', 0 WHERE NOT EXISTS(SELECT 1 FROM app_user)",
                username, username, passwordHash) == 1;
    }

    void insert(String username, String displayName, AccountRole role, String passwordHash) {
        jdbc.update("INSERT INTO app_user(username, display_name, password_hash, role) VALUES (?, ?, ?, ?)",
                username, displayName, passwordHash, role.name());
    }

    void update(long id, String displayName, AccountRole role, boolean enabled, boolean invalidate) {
        jdbc.update("UPDATE app_user SET display_name = ?, role = ?, enabled = ?, "
                        + "session_version = session_version + ? WHERE id = ?",
                displayName, role.name(), enabled, invalidate ? 1 : 0, id);
    }

    void updatePassword(long id, String passwordHash, boolean mustChange) {
        jdbc.update("UPDATE app_user SET password_hash = ?, must_change_password = ?, "
                + "session_version = session_version + 1 WHERE id = ?", passwordHash, mustChange, id);
    }

    PageResult<UserSummary> page(String username, AccountRole role, Boolean enabled, int pageNum, int pageSize) {
        StringBuilder where = new StringBuilder(" FROM app_user WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (username != null && !username.isEmpty()) {
            where.append(" AND instr(lower(username), lower(?)) > 0");
            args.add(username);
        }
        if (role != null) {
            where.append(" AND role = ?");
            args.add(role.name());
        }
        if (enabled != null) {
            where.append(" AND enabled = ?");
            args.add(enabled);
        }
        long total = jdbc.queryForObject("SELECT count(*)" + where, Long.class, args.toArray());
        args.add(pageSize);
        args.add((long) (pageNum - 1) * pageSize);
        List<UserSummary> users = jdbc.query("SELECT " + COLUMNS + where + " ORDER BY id LIMIT ? OFFSET ?",
                (rs, index) -> new UserSummary(USER.mapRow(rs, index)), args.toArray());
        return PageResult.of(users, total, pageNum, pageSize);
    }

    private static <T> T first(List<T> results) {
        return results.isEmpty() ? null : results.get(0);
    }

    @RequiredArgsConstructor
    static final class Login {
        final CurrentUser user;
        final String passwordHash;
    }
}
