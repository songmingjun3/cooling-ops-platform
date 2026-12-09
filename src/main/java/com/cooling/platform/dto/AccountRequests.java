package com.cooling.platform.dto;

import com.cooling.platform.security.AccountRole;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.Setter;

/** Deliberately no generated toString or password serialization for credential-bearing inputs. */
public final class AccountRequests {
    private AccountRequests() {
    }

    @Getter
    @Setter
    public static class Login {
        private String username;
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        private String password;
    }

    @Getter
    @Setter
    public static class Create {
        private String username;
        private String displayName;
        private AccountRole role;
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        private String temporaryPassword;
    }

    @Getter
    @Setter
    public static class Edit {
        private String displayName;
        private AccountRole role;
        private Boolean enabled;
    }

    @Getter
    @Setter
    public static class Reset {
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        private String temporaryPassword;
    }

    @Getter
    @Setter
    public static class ChangePassword {
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        private String currentPassword;
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        private String newPassword;
    }
}
