package com.cooling.platform.security;

import com.cooling.platform.common.response.Result;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderNotFoundException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityCustomizer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Configuration
@EnableWebSecurity
class SecurityConfiguration {
    @Bean
    HttpSessionSecurityContextRepository sessionSecurityContexts() {
        HttpSessionSecurityContextRepository contexts = new HttpSessionSecurityContextRepository();
        contexts.setDisableUrlRewriting(true);
        return contexts;
    }

    @Bean
    CsrfTokenRepository sessionCsrfTokens() {
        return new HttpSessionCsrfTokenRepository();
    }

    @Bean
    AuthenticationManager controllerOnlyAuthentication() {
        // Suppress Boot's generated default user. Authentication is performed by the JSON controller only.
        return credentials -> { throw new ProviderNotFoundException("请使用 JSON 登录接口"); };
    }

    @Bean
    SecurityFilterChain applicationSecurity(HttpSecurity http, HttpSessionSecurityContextRepository contexts,
                                            CsrfTokenRepository tokens, AccountStore store, ServletSessions sessions,
                                            SecurityAudit audit, ObjectMapper json) throws Exception {
        http.securityContext().securityContextRepository(contexts);
        http.sessionManagement().sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED);
        http.csrf().csrfTokenRepository(tokens);
        http.exceptionHandling()
                .authenticationEntryPoint((request, response, ex) -> writeError(json, response, 401, "请先登录"))
                .accessDeniedHandler((request, response, ex) -> writeError(json, response, 403, "请求缺少有效的 CSRF 令牌或权限"));
        http.requestCache().disable();
        http.formLogin().disable();
        http.httpBasic().disable();
        http.logout().disable();
        http.anonymous().disable();
        // The allowlist is enforced before CSRF so an anonymous protected write gets 401, not 403.
        http.addFilterBefore(new CoarseAuthorizationFilter(store, sessions, audit, json), CsrfFilter.class);
        return http.build();
    }

    @Bean
    WebSecurityCustomizer rejectedRequests(ObjectMapper json) {
        return web -> web.requestRejectedHandler((request, response, ex) ->
                writeError(json, response, 400, "请求路径或方法不合法"));
    }

    static void writeError(ObjectMapper json, HttpServletResponse response, int code, String message) throws IOException {
        response.setStatus(code);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json");
        json.writeValue(response.getOutputStream(), Result.fail(code, message));
    }
}
