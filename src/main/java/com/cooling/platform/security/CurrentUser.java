package com.cooling.platform.security;

import com.cooling.platform.common.exception.BusinessException;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.Serializable;
import java.util.Collections;

/** Trust only the server-side principal, never an identity supplied by a business request. */
@Getter
@AllArgsConstructor(access = AccessLevel.PACKAGE)
public final class CurrentUser implements Serializable {
    private static final long serialVersionUID = 1L;

    private final Long id;
    private final String username;
    private final String displayName;
    private final AccountRole role;
    private final boolean enabled;
    private final boolean mustChangePassword;
    @Getter(AccessLevel.PACKAGE)
    private final long sessionVersion;

    public static CurrentUser optional() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof CurrentUser)) {
            return null;
        }
        return (CurrentUser) authentication.getPrincipal();
    }

    public static CurrentUser require() {
        CurrentUser user = optional();
        if (user == null) {
            throw new BusinessException(401, "请先登录");
        }
        return user;
    }

    public boolean isAdmin() {
        return role == AccountRole.ADMIN;
    }

    public boolean isOperator() {
        return role == AccountRole.OPERATOR;
    }

    Authentication authentication() {
        return new UsernamePasswordAuthenticationToken(this, null,
                Collections.singletonList(new SimpleGrantedAuthority("ROLE_" + role.name())));
    }
}
