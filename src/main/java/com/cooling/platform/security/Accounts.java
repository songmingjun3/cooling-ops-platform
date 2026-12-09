package com.cooling.platform.security;

import com.cooling.platform.common.exception.BusinessException;
import com.cooling.platform.common.response.PageResult;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class Accounts {
    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9_.-]{1,64}");

    private final AccountStore store;
    private final SecurityAudit audit;
    private final PasswordEncoder encoder = new BCryptPasswordEncoder();
    private final String unknownUserHash = encoder.encode(UUID.randomUUID().toString());

    Accounts(AccountStore store, SecurityAudit audit) {
        this.store = store;
        this.audit = audit;
    }

    public CurrentUser login(String username, String password) {
        String candidate = username == null ? "" : username.trim();
        if (!validBcryptInput(password)) {
            throw invalidCredentials();
        }
        AccountStore.Login login = USERNAME.matcher(candidate).matches() ? store.login(candidate) : null;
        boolean matches = encoder.matches(password, login == null ? unknownUserHash : login.passwordHash);
        if (login == null || !matches || !login.user.isEnabled()) {
            throw invalidCredentials();
        }
        audit.success(login.user.getId(), "LOGIN", userTarget(login.user.getId()));
        return login.user;
    }

    @Transactional
    public void bootstrap(String username, String password) {
        String name = checkedUsername(username);
        checkNewPassword(password);
        if (store.insertBootstrap(name, encoder.encode(password))) {
            audit.success(null, "BOOTSTRAP_ADMIN", userTarget(store.byUsername(name).getId()));
        }
    }

    @Transactional
    public void changePassword(String currentPassword, String newPassword) {
        CurrentUser actor = CurrentUser.require();
        checkNewPassword(newPassword);
        lockActor(actor);
        if (!validBcryptInput(currentPassword) || !encoder.matches(currentPassword, store.passwordHash(actor.getId()))) {
            throw new BusinessException(400, "当前密码不正确");
        }
        if (newPassword.equals(currentPassword)) {
            throw new BusinessException(400, "新密码不能与当前密码相同");
        }
        store.updatePassword(actor.getId(), encoder.encode(newPassword), false);
        audit.success("PASSWORD_CHANGE", userTarget(actor.getId()));
    }

    @Transactional(readOnly = true)
    public PageResult<UserSummary> list(String username, AccountRole role, Boolean enabled, int pageNum, int pageSize) {
        requireAdmin();
        if (pageNum < 1 || pageSize < 1 || pageSize > 100 || (username != null && username.length() > 64)) {
            throw new BusinessException(400, "用户名筛选或分页参数不合法");
        }
        return store.page(username == null ? null : username.trim(), role, enabled, pageNum, pageSize);
    }

    @Transactional
    public UserSummary create(String username, String displayName, AccountRole role, String temporaryPassword) {
        CurrentUser actor = requireAdmin();
        String name = checkedUsername(username);
        String label = checkedDisplayName(displayName);
        if (role == null) {
            throw new BusinessException(400, "角色不能为空");
        }
        checkNewPassword(temporaryPassword);
        lockActor(actor);
        if (store.byUsername(name) != null) {
            throw new BusinessException(409, "用户名已存在");
        }
        store.insert(name, label, role, encoder.encode(temporaryPassword));
        CurrentUser created = store.byUsername(name);
        audit.success("USER_CREATE", userTarget(created.getId()));
        return new UserSummary(created);
    }

    @Transactional
    public UserSummary edit(long id, String displayName, AccountRole role, Boolean enabled) {
        CurrentUser actor = requireAdmin();
        forbidSelf(actor, id);
        if (displayName == null && role == null && enabled == null) {
            throw new BusinessException(400, "请提供要修改的账号字段");
        }
        String label = displayName == null ? null : checkedDisplayName(displayName);
        lockActor(actor);
        CurrentUser target = requireTarget(id);
        AccountRole nextRole = role == null ? target.getRole() : role;
        boolean nextEnabled = enabled == null ? target.isEnabled() : enabled;
        if (target.isAdmin() && target.isEnabled() && (nextRole != AccountRole.ADMIN || !nextEnabled)
                && !store.hasAnotherEnabledAdmin(id)) {
            throw new BusinessException(409, "必须保留至少一个启用的管理员");
        }
        boolean invalidate = target.getRole() != nextRole || target.isEnabled() != nextEnabled;
        store.update(id, label == null ? target.getDisplayName() : label, nextRole, nextEnabled, invalidate);
        audit.success("USER_UPDATE", userTarget(id));
        return new UserSummary(requireTarget(id));
    }

    @Transactional
    public void resetPassword(long id, String temporaryPassword) {
        CurrentUser actor = requireAdmin();
        forbidSelf(actor, id);
        checkNewPassword(temporaryPassword);
        lockActor(actor);
        requireTarget(id);
        store.updatePassword(id, encoder.encode(temporaryPassword), true);
        audit.success("USER_RESET_PASSWORD", userTarget(id));
    }

    private void lockActor(CurrentUser actor) {
        if (!store.lockCurrentUser(actor)) {
            throw new BusinessException(401, "会话已失效，请重新登录");
        }
    }

    private CurrentUser requireTarget(long id) {
        CurrentUser target = store.byId(id);
        if (target == null) {
            throw new BusinessException(404, "账号不存在");
        }
        return target;
    }

    private static CurrentUser requireAdmin() {
        CurrentUser actor = CurrentUser.require();
        if (!actor.isAdmin() || actor.isMustChangePassword()) {
            throw new BusinessException(403, "无权管理账号");
        }
        return actor;
    }

    private static void forbidSelf(CurrentUser actor, long targetId) {
        if (actor.getId() == targetId) {
            throw new BusinessException(403, "不能通过账号管理接口修改本人账号");
        }
    }

    private static String checkedUsername(String username) {
        String name = username == null ? "" : username.trim();
        if (!USERNAME.matcher(name).matches()) {
            throw new BusinessException(400, "用户名须为 1 至 64 位字母、数字、下划线、点或连字符");
        }
        return name;
    }

    private static String checkedDisplayName(String displayName) {
        String label = displayName == null ? "" : displayName.trim();
        if (label.isEmpty() || label.length() > 100 || label.codePoints().anyMatch(Character::isISOControl)) {
            throw new BusinessException(400, "显示名须为 1 至 100 个非控制字符");
        }
        return label;
    }

    private static boolean validBcryptInput(String password) {
        return password != null && !password.isEmpty() && password.length() <= 72 && password.indexOf('\0') < 0
                && StandardCharsets.UTF_8.newEncoder().canEncode(password)
                && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    private static void checkNewPassword(String password) {
        if (!validBcryptInput(password) || password.trim().isEmpty()
                || password.codePointCount(0, password.length()) < 8) {
            throw new BusinessException(400, "密码须至少 8 个字符、至多 72 个 UTF-8 字节，不得仅为空白");
        }
    }

    private static BusinessException invalidCredentials() {
        return new BusinessException(401, "用户名或密码不正确");
    }

    private static String userTarget(long id) {
        return "user:" + id;
    }
}
