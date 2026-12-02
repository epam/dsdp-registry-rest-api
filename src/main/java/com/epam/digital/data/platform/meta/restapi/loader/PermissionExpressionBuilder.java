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

import com.epam.digital.data.platform.meta.restapi.security.PermissionExpressionValidator;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class PermissionExpressionBuilder {

    /**
     * Builds Spring Security expression strings per (tableName, operation) from raw permission rows.
     *
     * @param rows list of maps with keys: table_name, operation, role_name
     * @return map of tableName → (operation → Spring Security expression)
     */
    public Map<String, Map<String, String>> build(List<Map<String, Object>> rows) {
        // tableName → operation → Set<role>
        Map<String, Map<String, Set<String>>> grouped = new HashMap<>();
        for (var row : rows) {
            String table = (String) row.get("object_name");
            String operation = (String) row.get("operation");
            String role = (String) row.get("role_name");
            grouped.computeIfAbsent(table, t -> new HashMap<>())
                   .computeIfAbsent(operation, op -> new LinkedHashSet<>())
                   .add(role);
        }

        Map<String, Map<String, String>> result = new HashMap<>();
        grouped.forEach((table, opMap) -> {
            Map<String, String> exprMap = new HashMap<>();
            opMap.forEach((op, roles) -> exprMap.put(op, toExpression(roles)));
            result.put(table, exprMap);
        });
        return result;
    }

    private String toExpression(Collection<String> roles) {
        if (roles.isEmpty()) return "denyAll";
        if (roles.contains("isAuthenticated")) return "isAuthenticated()";
        roles.forEach(PermissionExpressionValidator::validateRoleName);
        String quoted = String.join(", ", roles.stream().map(r -> "'" + r + "'").toList());
        return "hasAnyAuthority(" + quoted + ")";
    }
}
