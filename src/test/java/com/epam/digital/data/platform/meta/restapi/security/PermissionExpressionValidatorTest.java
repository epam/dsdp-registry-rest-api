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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PermissionExpressionValidatorTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "isAuthenticated()",
            "denyAll",
            "hasAnyAuthority('ROLE_VIEWER')",
            "hasAnyAuthority('ROLE_EDITOR', 'ROLE_ADMIN')"
    })
    void isValid_acceptsKnownSafeExpressions(String expression) {
        assertThat(PermissionExpressionValidator.isValid(expression)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "T(java.lang.Runtime).getRuntime().exec('evil')",
            "hasAnyAuthority('ROLE') or true",
            "permitAll",
            "hasRole('ADMIN')"
    })
    void isValid_rejectsUnsafeExpressions(String expression) {
        assertThat(PermissionExpressionValidator.isValid(expression)).isFalse();
    }

    @Test
    void isValid_rejectsNull() {
        assertThat(PermissionExpressionValidator.isValid(null)).isFalse();
    }

    @Test
    void evaluate_denyAll_returnsFalse() {
        var auth = authWithRoles("ROLE_USER");
        assertThat(PermissionExpressionValidator.evaluate("denyAll", auth)).isFalse();
    }

    @Test
    void evaluate_isAuthenticated_returnsTrue() {
        var auth = authWithRoles("ROLE_USER");
        assertThat(PermissionExpressionValidator.evaluate("isAuthenticated()", auth)).isTrue();
    }

    @Test
    void evaluate_hasAnyAuthority_returnsTrueWhenRoleMatches() {
        var auth = authWithRoles("ROLE_EDITOR");
        assertThat(PermissionExpressionValidator.evaluate(
                "hasAnyAuthority('ROLE_EDITOR', 'ROLE_ADMIN')", auth)).isTrue();
    }

    @Test
    void evaluate_hasAnyAuthority_returnsFalseWhenRoleMissing() {
        var auth = authWithRoles("ROLE_VIEWER");
        assertThat(PermissionExpressionValidator.evaluate(
                "hasAnyAuthority('ROLE_EDITOR')", auth)).isFalse();
    }

    private static UsernamePasswordAuthenticationToken authWithRoles(String... roles) {
        return new UsernamePasswordAuthenticationToken(
                "user", "pass",
                List.of(roles).stream().map(SimpleGrantedAuthority::new).toList());
    }
}
