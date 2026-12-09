package com.cooling.platform.security;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;

public enum AccountRole {
    ADMIN, OPERATOR, VIEWER;

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static AccountRole fromJson(JsonNode value) {
        // A JSON number is not a role name; never interpret an enum ordinal as a role assignment.
        if (!value.isTextual()) {
            throw new IllegalArgumentException("Role must be a JSON string");
        }
        return valueOf(value.textValue());
    }
}
