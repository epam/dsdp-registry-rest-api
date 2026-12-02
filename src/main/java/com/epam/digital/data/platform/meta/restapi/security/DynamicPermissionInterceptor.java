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

import com.epam.digital.data.platform.meta.restapi.registry.EntityDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.meta.restapi.registry.NestedDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.PartialUpdateDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.SearchConditionDefinition;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import com.epam.digital.data.platform.meta.restapi.config.BusinessApiPaths;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Profile("!local")
@Component
public class DynamicPermissionInterceptor implements HandlerInterceptor {

    private static final String OP_READ   = "S";
    private static final String OP_CREATE = "I";
    private static final String OP_UPDATE = "U";
    private static final String OP_DELETE = "D";

    private final EntityRegistry registry;
    private final BusinessApiPaths apiPaths;

    public DynamicPermissionInterceptor(EntityRegistry registry, BusinessApiPaths apiPaths) {
        this.registry = registry;
        this.apiPaths = apiPaths;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String expression = resolveExpression(request);
        if (expression == null) return true;

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            throw new AccessDeniedException("Not authenticated");
        }

        if (!PermissionExpressionValidator.isValid(expression)) {
            throw new AccessDeniedException("Unsupported permission expression");
        }
        if (!PermissionExpressionValidator.evaluate(expression, auth)) {
            throw new AccessDeniedException("Access denied");
        }
        return true;
    }

    private String resolveExpression(HttpServletRequest request) {
        // Relative to the base path: segments[1] must be the entity/view/operation kind, never a
        // base path segment -- an unknown first segment resolves to no expression (allowed).
        String path = apiPaths.relativePath(request);
        if (path == null) {
            throw new AccessDeniedException("Not a business endpoint");
        }
        // -1 keeps trailing empty segments: "/person/" must be seen, not split to ["", "person"].
        String[] segments = path.split("/", -1);
        // segments[0] = "" (before leading slash), segments[1] = first path segment
        if (segments.length < 2) return null;
        // Any other empty segment ("//view", "/search//view", trailing "/") would shift the
        // resource name and resolve to no expression, i.e. skip the permission check.
        for (int i = 1; i < segments.length; i++) {
            if (segments[i].isEmpty()) {
                throw new AccessDeniedException("Malformed path");
            }
        }

        String first = segments[1];
        String method = request.getMethod().toUpperCase();

        return switch (first) {
            case "search"  -> resolveSearchExpression(segments);
            case "enum"    -> "isAuthenticated()";
            case "nested"  -> resolveNestedExpression(segments);
            case "partial" -> resolvePartialUpdateExpression(segments);
            default        -> resolveDefaultExpression(first, method, segments);
        };
    }

    private String resolveSearchExpression(String[] segments) {
        if (segments.length < 3) return null;
        return lookupSearchExpression(segments[2]);
    }

    private String lookupSearchExpression(String viewSegment) {
        String viewName = viewSegment.replace('-', '_');
        SearchConditionDefinition def = registry.getSearchCondition(viewName + "_v");
        if (def == null) def = registry.getSearchCondition(viewName);
        return def != null ? def.getPermissionExpression() : null;
    }

    private String resolveDefaultExpression(String first, String method, String[] segments) {
        // GET /{view} is DynamicDirectSearchController, an alias of /search/{view}:
        // it must be authorized by the same view permission.
        if ("GET".equals(method) && segments.length == 2) {
            String viewExpression = lookupSearchExpression(first);
            if (viewExpression != null) return viewExpression;
        }
        return resolveCrudExpression(first, method, segments);
    }

    private String resolveNestedExpression(String[] segments) {
        if (segments.length < 3) return null;
        String opName = segments[2].replace('-', '_');
        NestedDefinition def = registry.getNestedOperation(opName);
        if (def == null) return null;
        EntityDefinition parent = def.getParentEntity();
        // nested upsert needs either create or update on parent
        String expr = parent.getPermissionExpression(OP_CREATE);
        return expr != null ? expr : parent.getPermissionExpression(OP_UPDATE);
    }

    private String resolvePartialUpdateExpression(String[] segments) {
        if (segments.length < 3) return null;
        String opName = segments[2].replace('-', '_');
        PartialUpdateDefinition def = registry.getPartialUpdate(opName);
        if (def == null) return null;
        return def.getEntityDefinition().getPermissionExpression(OP_UPDATE);
    }

    private String resolveCrudExpression(String entitySegment, String method, String[] segments) {
        String tableName = entitySegment.replace('-', '_');
        EntityDefinition def = registry.getEntity(tableName);
        if (def == null) return null;
        String op = toOperation(method, segments);
        return def.getPermissionExpression(op);
    }

    private String toOperation(String method, String[] segments) {
        return switch (method) {
            case "GET"    -> OP_READ;
            case "POST"   -> isValidationEndpoint(segments) ? OP_READ : OP_CREATE;
            case "PUT"    -> OP_UPDATE;
            case "PATCH"  -> OP_UPDATE;
            case "DELETE" -> OP_DELETE;
            default       -> OP_READ;
        };
    }

    private boolean isValidationEndpoint(String[] segments) {
        return segments.length >= 4 && "validation".equals(segments[3]);
    }
}
