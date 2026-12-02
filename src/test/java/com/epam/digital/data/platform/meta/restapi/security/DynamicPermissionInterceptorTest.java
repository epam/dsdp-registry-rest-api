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

import com.epam.digital.data.platform.meta.restapi.registry.ColumnDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.meta.restapi.registry.NestedDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.PartialUpdateDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.SearchConditionDefinition;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.epam.digital.data.platform.meta.restapi.config.BusinessApiPaths;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DynamicPermissionInterceptorTest {

    @Mock private HttpServletRequest request;
    @Mock private HttpServletResponse response;
    @Mock private EntityRegistry registry;

    private DynamicPermissionInterceptor interceptor;

    @BeforeEach
    void setUp() {
        interceptor = new DynamicPermissionInterceptor(registry, new BusinessApiPaths(""));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void preHandle_denyAll_throwsAccessDenied() {
        authenticate("ROLE_USER");
        stubEntity("person", Map.of("S", "denyAll"));
        when(request.getServletPath()).thenReturn("/person");
        when(request.getMethod()).thenReturn("GET");

        assertThatThrownBy(() -> interceptor.preHandle(request, response, new Object()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Access denied");
    }

    @Test
    void preHandle_underBasePath_resolvesPermissionOfTheEntityNotOfTheBasePath() {
        // With a base path the first servlet-path segment is "api"; it must not be taken as the
        // entity (no expression -> allowed), the permission of "person" must still apply.
        var prefixed = new DynamicPermissionInterceptor(registry, new BusinessApiPaths("/api/data-factory"));
        authenticate("ROLE_USER");
        stubEntity("person", Map.of("S", "denyAll"));
        when(request.getServletPath()).thenReturn("/api/data-factory/person");
        when(request.getMethod()).thenReturn("GET");

        assertThatThrownBy(() -> prefixed.preHandle(request, response, new Object()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Access denied");
    }

    @Test
    void preHandle_underBasePath_allowsPermittedRequest() {
        var prefixed = new DynamicPermissionInterceptor(registry, new BusinessApiPaths("/api/data-factory"));
        authenticate("ROLE_EDITOR");
        stubEntity("person", Map.of("S", "hasAnyAuthority('ROLE_EDITOR')"));
        when(request.getServletPath()).thenReturn("/api/data-factory/person");
        when(request.getMethod()).thenReturn("GET");

        assertThat(prefixed.preHandle(request, response, new Object())).isTrue();
    }

    @Test
    void preHandle_outsideBasePath_isDenied() {
        var prefixed = new DynamicPermissionInterceptor(registry, new BusinessApiPaths("/api/data-factory"));
        when(request.getServletPath()).thenReturn("/person");

        assertThatThrownBy(() -> prefixed.preHandle(request, response, new Object()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Not a business endpoint");
    }

    @ParameterizedTest
    @ValueSource(strings = {"//person-by-name", "/search//person-by-name", "/person-by-name/",
            "/person//00000000-0000-0000-0000-000000000001"})
    void preHandle_emptyPathSegment_isDeniedInsteadOfSkippingThePermissionCheck(String path) {
        when(request.getServletPath()).thenReturn(path);

        assertThatThrownBy(() -> interceptor.preHandle(request, response, new Object()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Malformed path");
    }

    @Test
    void preHandle_emptyPathSegmentUnderBasePath_isDenied() {
        var prefixed = new DynamicPermissionInterceptor(registry, new BusinessApiPaths("/api/data-factory"));
        when(request.getServletPath()).thenReturn("/api/data-factory//person-by-name");

        assertThatThrownBy(() -> prefixed.preHandle(request, response, new Object()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Malformed path");
    }

    @Test
    void preHandle_isAuthenticated_allowsAuthenticatedUser() {
        authenticate("ROLE_USER");
        when(request.getServletPath()).thenReturn("/enum/status-type");
        when(request.getMethod()).thenReturn("GET");

        assertThat(interceptor.preHandle(request, response, new Object())).isTrue();
    }

    @Test
    void preHandle_hasAnyAuthority_allowsMatchingRole() {
        authenticate("ROLE_EDITOR");
        stubEntity("person", Map.of("S", "hasAnyAuthority('ROLE_EDITOR', 'ROLE_ADMIN')"));
        when(request.getServletPath()).thenReturn("/person");
        when(request.getMethod()).thenReturn("GET");

        assertThat(interceptor.preHandle(request, response, new Object())).isTrue();
    }

    @Test
    void preHandle_hasAnyAuthority_deniesMissingRole() {
        authenticate("ROLE_VIEWER");
        stubEntity("person", Map.of("S", "hasAnyAuthority('ROLE_EDITOR')"));
        when(request.getServletPath()).thenReturn("/person");
        when(request.getMethod()).thenReturn("GET");

        assertThatThrownBy(() -> interceptor.preHandle(request, response, new Object()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Access denied");
    }

    @Test
    void preHandle_unsupportedExpression_throwsAccessDenied() {
        authenticate("ROLE_USER");
        stubEntity("person", Map.of("S", "T(java.lang.Runtime).getRuntime().exec('evil')"));
        when(request.getServletPath()).thenReturn("/person");
        when(request.getMethod()).thenReturn("GET");

        assertThatThrownBy(() -> interceptor.preHandle(request, response, new Object()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Unsupported permission expression");
    }

    @Test
    void preHandle_unauthenticatedUser_throwsAccessDenied() {
        stubEntity("person", Map.of("S", "isAuthenticated()"));
        when(request.getServletPath()).thenReturn("/person");
        when(request.getMethod()).thenReturn("GET");

        assertThatThrownBy(() -> interceptor.preHandle(request, response, new Object()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Not authenticated");
    }

    @Test
    void preHandle_postValidationEndpoint_usesReadPermission() {
        authenticate("ROLE_READER");
        stubEntity("person", Map.of("S", "hasAnyAuthority('ROLE_READER')", "I", "denyAll"));
        when(request.getServletPath()).thenReturn("/person/csv/validation");
        when(request.getMethod()).thenReturn("POST");

        assertThatCode(() -> interceptor.preHandle(request, response, new Object()))
                .doesNotThrowAnyException();
    }

    @Test
    void preHandle_searchEndpoint_resolvesViewPermission() {
        authenticate("ROLE_SEARCH");
        var searchDef = new SearchConditionDefinition(
                "person_by_name_v",
                List.of(),
                List.of(),
                SearchConditionDefinition.PaginationType.NONE,
                null, null,
                "hasAnyAuthority('ROLE_SEARCH')",
                Set.of(), Map.of()
        );
        when(registry.getSearchCondition("person_by_name_v")).thenReturn(searchDef);
        when(request.getServletPath()).thenReturn("/search/person-by-name");
        when(request.getMethod()).thenReturn("GET");

        assertThat(interceptor.preHandle(request, response, new Object())).isTrue();
    }

    @Test
    void preHandle_nestedEndpoint_usesParentCreatePermission() {
        authenticate("ROLE_WRITER");
        EntityDefinition parent = entity("project", Map.of("I", "hasAnyAuthority('ROLE_WRITER')"));
        var nested = new NestedDefinition("project_with_tasks", parent, "project", List.of());
        when(registry.getNestedOperation("project_with_tasks")).thenReturn(nested);
        when(request.getServletPath()).thenReturn("/nested/project-with-tasks");
        when(request.getMethod()).thenReturn("POST");

        assertThat(interceptor.preHandle(request, response, new Object())).isTrue();
    }

    @Test
    void preHandle_partialUpdateEndpoint_usesUpdatePermission() {
        authenticate("ROLE_EDITOR");
        EntityDefinition entity = entity("person", Map.of("U", "hasAnyAuthority('ROLE_EDITOR')"));
        var partial = new PartialUpdateDefinition("person_name", entity, List.of("first_name"));
        when(registry.getPartialUpdate("person_name")).thenReturn(partial);
        when(request.getServletPath()).thenReturn("/partial/person-name/uuid");
        when(request.getMethod()).thenReturn("PATCH");

        assertThat(interceptor.preHandle(request, response, new Object())).isTrue();
    }

    @Test
    void preHandle_unknownEntity_skipsPermissionCheck() {
        when(registry.getEntity("unknown")).thenReturn(null);
        when(request.getServletPath()).thenReturn("/unknown");
        when(request.getMethod()).thenReturn("GET");

        assertThat(interceptor.preHandle(request, response, new Object())).isTrue();
    }

    @Test
    void preHandle_directSearchAlias_deniesUserWithoutViewRole() {
        authenticate("ROLE_OTHER");
        when(registry.getSearchCondition("person_by_name_v"))
                .thenReturn(searchDef("hasAnyAuthority('ROLE_SEARCH')"));
        when(request.getServletPath()).thenReturn("/person-by-name");
        when(request.getMethod()).thenReturn("GET");

        assertThatThrownBy(() -> interceptor.preHandle(request, response, new Object()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Access denied");
    }

    @Test
    void preHandle_directSearchAlias_allowsUserWithViewRole() {
        authenticate("ROLE_SEARCH");
        when(registry.getSearchCondition("person_by_name_v"))
                .thenReturn(searchDef("hasAnyAuthority('ROLE_SEARCH')"));
        when(request.getServletPath()).thenReturn("/person-by-name");
        when(request.getMethod()).thenReturn("GET");

        assertThat(interceptor.preHandle(request, response, new Object())).isTrue();
    }

    @Test
    void preHandle_directSearchAlias_denyAllViewExpression_throwsAccessDenied() {
        authenticate("ROLE_SEARCH");
        when(registry.getSearchCondition("person_by_name_v")).thenReturn(searchDef("denyAll"));
        when(request.getServletPath()).thenReturn("/person-by-name");
        when(request.getMethod()).thenReturn("GET");

        assertThatThrownBy(() -> interceptor.preHandle(request, response, new Object()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Access denied");
    }

    @Test
    void preHandle_directSearchAlias_unauthenticatedUser_throwsAccessDenied() {
        when(registry.getSearchCondition("person_by_name_v"))
                .thenReturn(searchDef("hasAnyAuthority('ROLE_SEARCH')"));
        when(request.getServletPath()).thenReturn("/person-by-name");
        when(request.getMethod()).thenReturn("GET");

        assertThatThrownBy(() -> interceptor.preHandle(request, response, new Object()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Not authenticated");
    }

    @Test
    void preHandle_directSearchAlias_viewNameWithoutSuffix_usesBareName() {
        authenticate("ROLE_OTHER");
        when(registry.getSearchCondition("person_by_name_v")).thenReturn(null);
        when(registry.getSearchCondition("person_by_name"))
                .thenReturn(searchDef("hasAnyAuthority('ROLE_SEARCH')"));
        when(request.getServletPath()).thenReturn("/person-by-name");
        when(request.getMethod()).thenReturn("GET");

        assertThatThrownBy(() -> interceptor.preHandle(request, response, new Object()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Access denied");
    }

    @Test
    void preHandle_directSearchAlias_matchesSearchEndpointDecision() {
        authenticate("ROLE_OTHER");
        when(registry.getSearchCondition("person_by_name_v"))
                .thenReturn(searchDef("hasAnyAuthority('ROLE_SEARCH')"));
        when(request.getMethod()).thenReturn("GET");

        when(request.getServletPath()).thenReturn("/search/person-by-name");
        assertThatThrownBy(() -> interceptor.preHandle(request, response, new Object()))
                .isInstanceOf(AccessDeniedException.class);

        when(request.getServletPath()).thenReturn("/person-by-name");
        assertThatThrownBy(() -> interceptor.preHandle(request, response, new Object()))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void preHandle_postOnSingleSegment_stillUsesEntityCreatePermission() {
        authenticate("ROLE_READER");
        stubEntity("person", Map.of("I", "hasAnyAuthority('ROLE_WRITER')"));
        when(request.getServletPath()).thenReturn("/person");
        when(request.getMethod()).thenReturn("POST");

        assertThatThrownBy(() -> interceptor.preHandle(request, response, new Object()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Access denied");
    }

    private SearchConditionDefinition searchDef(String permissionExpression) {
        return new SearchConditionDefinition(
                "person_by_name_v",
                List.of(),
                List.of(),
                SearchConditionDefinition.PaginationType.NONE,
                null, null,
                permissionExpression,
                Set.of(), Map.of()
        );
    }

    private void authenticate(String role) {
        var auth = new UsernamePasswordAuthenticationToken(
                "user", "pass", List.of(new SimpleGrantedAuthority(role)));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private void stubEntity(String tableName, Map<String, String> permissions) {
        when(registry.getEntity(tableName)).thenReturn(entity(tableName, permissions));
    }

    private EntityDefinition entity(String tableName, Map<String, String> permissions) {
        return new EntityDefinition(
                tableName, "id",
                List.of(new ColumnDefinition("id", "UUID", false, false, false, null)),
                permissions, null, null, List.of(), false, false);
    }
}
