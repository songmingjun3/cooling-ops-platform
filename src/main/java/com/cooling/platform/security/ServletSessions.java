package com.cooling.platform.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Component;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

@Component
public class ServletSessions {
    private final HttpSessionSecurityContextRepository contexts;
    private final CsrfAuthenticationStrategy rotateCsrf;
    private final SecurityContextLogoutHandler logout = new SecurityContextLogoutHandler();

    ServletSessions(HttpSessionSecurityContextRepository contexts, CsrfTokenRepository tokens) {
        this.contexts = contexts;
        this.rotateCsrf = new CsrfAuthenticationStrategy(tokens);
    }

    public void start(CurrentUser user, HttpServletRequest request, HttpServletResponse response) {
        Authentication authentication = user.authentication();
        if (request.getSession(false) == null) {
            request.getSession();
        } else {
            request.changeSessionId();
        }
        rotateCsrf.onAuthentication(authentication, request, response);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
    }

    public void end(HttpServletRequest request, HttpServletResponse response) {
        logout.logout(request, response, SecurityContextHolder.getContext().getAuthentication());
    }
}
