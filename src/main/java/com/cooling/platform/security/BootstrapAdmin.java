package com.cooling.platform.security;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.DependsOn;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;

/** An empty database may be initialized once; startup never edits an existing account. */
@Component
@RequiredArgsConstructor
@DependsOn("sqliteAccessMigration")
class BootstrapAdmin {
    private final Accounts accounts;
    private final AccountStore store;
    private final Environment environment;

    @PostConstruct
    void initialize() {
        String username = environment.getProperty("cooling.security.bootstrap.username", "");
        String password = environment.getProperty("cooling.security.bootstrap.password", "");
        if ((!username.isEmpty() || !password.isEmpty()) && !store.hasAnyUsers()) {
            accounts.bootstrap(username, password);
        }
    }
}
