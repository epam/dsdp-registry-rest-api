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

package com.epam.digital.data.platform.meta.restapi.loader;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PermissionExpressionBuilderTest {

    private final PermissionExpressionBuilder builder = new PermissionExpressionBuilder();

    @Test
    void build_noRows_returnsEmptyMap() {
        assertThat(builder.build(List.of())).isEmpty();
    }

    @Test
    void build_operationWithNoMatchingRows_isAbsentFromResult() {
        var result = builder.build(List.of(row("person", "S", "ROLE_VIEWER")));

        assertThat(result.get("person")).containsKey("S");
        assertThat(result.get("person")).doesNotContainKey("I");
    }

    @Test
    void build_singleRole_returnsHasAnyAuthority() {
        var result = builder.build(List.of(row("person", "S", "ROLE_VIEWER")));

        assertThat(result.get("person").get("S"))
                .isEqualTo("hasAnyAuthority('ROLE_VIEWER')");
    }

    @Test
    void build_multipleRoles_returnsHasAnyAuthorityWithAllRoles() {
        var result = builder.build(List.of(
                row("person", "S", "ROLE_A"),
                row("person", "S", "ROLE_B")
        ));

        assertThat(result.get("person").get("S"))
                .isEqualTo("hasAnyAuthority('ROLE_A', 'ROLE_B')");
    }

    @Test
    void build_isAuthenticatedRole_returnsIsAuthenticatedExpression() {
        var result = builder.build(List.of(row("person", "S", "isAuthenticated")));

        assertThat(result.get("person").get("S")).isEqualTo("isAuthenticated()");
    }

    @Test
    void build_multipleOperations_groupsByOperation() {
        var result = builder.build(List.of(
                row("person", "S", "ROLE_READER"),
                row("person", "I", "ROLE_WRITER"),
                row("order", "S", "ROLE_READER")
        ));

        assertThat(result).containsKeys("person", "order");
        assertThat(result.get("person")).containsKeys("S", "I");
        assertThat(result.get("person").get("S")).isEqualTo("hasAnyAuthority('ROLE_READER')");
        assertThat(result.get("person").get("I")).isEqualTo("hasAnyAuthority('ROLE_WRITER')");
    }

    @Test
    void build_invalidRoleName_throwsIllegalArgumentException() {
        assertThatThrownBy(() -> builder.build(List.of(
                row("person", "S", "') or T(java.lang.Runtime).getRuntime().exec('evil")
        ))).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid role name");
    }

    private static Map<String, Object> row(String table, String operation, String role) {
        return Map.of("object_name", table, "operation", operation, "role_name", role);
    }
}
