/*
 * Copyright 2026 EPAM Systems.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.epam.digital.data.platform.meta.restapi.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Validates and evaluates permission expressions without SpEL.
 * Only the patterns produced by {@link com.epam.digital.data.platform.meta.restapi.loader.PermissionExpressionBuilder}
 * are accepted.
 */
public final class PermissionExpressionValidator {

    private static final Pattern SAFE_ROLE = Pattern.compile("^[\\w-]+$");
    private static final Pattern HAS_ANY_AUTHORITY = Pattern.compile(
            "^hasAnyAuthority\\(\\s*('[\\w-]+'\\s*(,\\s*'[\\w-]+'\\s*)*)\\)$");
    private static final Pattern QUOTED_ROLE = Pattern.compile("'([\\w-]+)'");

    private PermissionExpressionValidator() {}

    public static boolean isValid(String expression) {
        if (expression == null) return false;
        return switch (expression) {
            case "isAuthenticated()", "denyAll" -> true;
            default -> HAS_ANY_AUTHORITY.matcher(expression).matches();
        };
    }

    public static boolean evaluate(String expression, Authentication auth) {
        return switch (expression) {
            case "isAuthenticated()" -> true;
            case "denyAll" -> false;
            default -> {
                List<String> requiredRoles = extractRoles(expression);
                yield auth.getAuthorities().stream()
                        .map(GrantedAuthority::getAuthority)
                        .anyMatch(requiredRoles::contains);
            }
        };
    }

    public static void validateRoleName(String role) {
        if ("isAuthenticated".equals(role)) return;
        if (role == null || !SAFE_ROLE.matcher(role).matches()) {
            throw new IllegalArgumentException("Invalid role name: " + role);
        }
    }

    private static List<String> extractRoles(String expression) {
        List<String> roles = new ArrayList<>();
        Matcher matcher = QUOTED_ROLE.matcher(expression);
        while (matcher.find()) {
            roles.add(matcher.group(1));
        }
        return roles;
    }
}
