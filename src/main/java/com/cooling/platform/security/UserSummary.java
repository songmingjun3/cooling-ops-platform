package com.cooling.platform.security;

import lombok.Getter;

/** The only account fields exposed to HTTP clients. */
@Getter
public final class UserSummary {
    private final Long id;
    private final String username;
    private final String displayName;
    private final AccountRole role;
    private final boolean enabled;
    private final boolean mustChangePassword;

    public UserSummary(CurrentUser user) {
        this.id = user.getId();
        this.username = user.getUsername();
        this.displayName = user.getDisplayName();
        this.role = user.getRole();
        this.enabled = user.isEnabled();
        this.mustChangePassword = user.isMustChangePassword();
    }
}
