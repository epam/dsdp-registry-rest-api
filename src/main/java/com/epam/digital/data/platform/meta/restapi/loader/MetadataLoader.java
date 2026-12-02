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

import com.epam.digital.data.platform.meta.restapi.registry.ColumnDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EnumDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.meta.restapi.registry.FilterColumn;
import com.epam.digital.data.platform.meta.restapi.registry.FilterColumn.FilterType;
import com.epam.digital.data.platform.meta.restapi.registry.NestedChild;
import com.epam.digital.data.platform.meta.restapi.registry.NestedDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.PartialUpdateDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.RlsRule;
import com.epam.digital.data.platform.meta.restapi.registry.SearchConditionDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.SearchConditionDefinition.PaginationType;
import com.epam.digital.data.platform.meta.restapi.registry.SequenceMapping;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class MetadataLoader {

    private static final Logger log = LoggerFactory.getLogger(MetadataLoader.class);

    private static final String DDM_METADATA_QUERY =
            "SELECT change_type, change_name, attribute_name, attribute_value FROM ddm_liquibase_metadata";
    private static final String RLS_QUERY =
            "SELECT name, type, jwt_attribute, check_column, check_table FROM ddm_rls_metadata";
    private static final String PERMISSIONS_QUERY =
            "SELECT object_name, operation, role_name FROM ddm_role_permission";

    private final JdbcTemplate jdbc;
    private final SchemaInspector schemaInspector;
    private final PermissionExpressionBuilder permissionBuilder;

    public MetadataLoader(@Qualifier("metadataJdbcTemplate") JdbcTemplate jdbc,
                          SchemaInspector schemaInspector,
                          PermissionExpressionBuilder permissionBuilder) {
        this.jdbc = jdbc;
        this.schemaInspector = schemaInspector;
        this.permissionBuilder = permissionBuilder;
    }

    public EntityRegistry load() {
        log.info("Loading entity registry from DB metadata...");

        Map<String, List<ColumnDefinition>> allColumns = schemaInspector.loadColumns();
        Map<String, String> primaryKeys = schemaInspector.loadPrimaryKeys();
        Set<String> tables = schemaInspector.loadTableNamesOnly();
        Set<String> views = schemaInspector.loadViewNames();

        // Load raw metadata rows grouped by changeType
        Map<String, List<Map<String, String>>> byChangeType = new HashMap<>();
        jdbc.query(DDM_METADATA_QUERY, rs -> {
            Map<String, String> row = new HashMap<>();
            row.put("changeName", rs.getString("change_name"));
            row.put("name", rs.getString("attribute_name"));
            row.put("value", rs.getString("attribute_value"));
            byChangeType.computeIfAbsent(rs.getString("change_type"), k -> new ArrayList<>()).add(row);
        });

        // RLS rules: type → list of {jwtAttribute, checkColumn, checkTable}
        Map<String, List<Map<String, String>>> rlsByType = new HashMap<>();
        jdbc.query(RLS_QUERY, rs -> {
            Map<String, String> row = new HashMap<>();
            row.put("jwtAttribute", rs.getString("jwt_attribute"));
            row.put("checkColumn", rs.getString("check_column"));
            row.put("checkTable", rs.getString("check_table"));
            rlsByType.computeIfAbsent(rs.getString("type"), k -> new ArrayList<>()).add(row);
        });

        // Permissions
        List<Map<String, Object>> permRows = jdbc.queryForList(PERMISSIONS_QUERY);
        Map<String, Map<String, String>> permissions = permissionBuilder.build(permRows);

        // Derived indexes
        Set<String> bulkLoadTables = extractBulkLoadTables(byChangeType);
        Set<String> asyncLoadTables = extractAsyncLoadTables(byChangeType);
        Map<String, List<SequenceMapping>> sequencesByTable = extractSequences(byChangeType);
        Map<String, RlsRule> readRlsByTable = indexRlsByTable(rlsByType.getOrDefault("read", List.of()));
        Map<String, RlsRule> writeRlsByTable = indexRlsByTable(rlsByType.getOrDefault("write", List.of()));

        // Build entity definitions (non-view, non-hst, non-ddm/test prefix tables)
        Map<String, EntityDefinition> entities = new LinkedHashMap<>();
        for (String table : tables) {
            if (isSystemTable(table)) continue;
            List<ColumnDefinition> cols = allColumns.getOrDefault(table, List.of());
            String pk = primaryKeys.getOrDefault(table, table + "_id");
            Map<String, String> perms = permissions.getOrDefault(table, Map.of());
            entities.put(table, new EntityDefinition(
                    table, pk, cols, perms,
                    readRlsByTable.get(table), writeRlsByTable.get(table),
                    sequencesByTable.getOrDefault(table, List.of()),
                    bulkLoadTables.contains(table),
                    asyncLoadTables.contains(table)));
        }

        // Build search condition definitions from views registered in ddm_liquibase_metadata
        Map<String, SearchConditionDefinition> searchConditions = buildSearchConditions(
                byChangeType, allColumns, permissions, readRlsByTable, views);

        // Build nested definitions
        Map<String, NestedDefinition> nestedOps = buildNestedDefinitions(
                byChangeType.getOrDefault("nested", List.of()), entities);

        // Build partial update definitions
        Map<String, PartialUpdateDefinition> partialUpdates = buildPartialUpdates(
                byChangeType.getOrDefault("partialUpdate", List.of()), entities);

        // Build enum definitions
        Map<String, EnumDefinition> enums = buildEnums(byChangeType);

        log.info("Registry loaded: {} entities, {} search conditions, {} nested ops, {} partial updates, {} enums",
                entities.size(), searchConditions.size(), nestedOps.size(), partialUpdates.size(), enums.size());
        return new EntityRegistry(entities, searchConditions, nestedOps, partialUpdates, enums);
    }

    // ---- helpers ----

    private boolean isSystemTable(String name) {
        return name.startsWith("ddm") || name.startsWith("test") || name.endsWith("_hst");
    }

    private Set<String> extractBulkLoadTables(Map<String, List<Map<String, String>>> byType) {
        Set<String> result = new HashSet<>();
        for (var row : byType.getOrDefault("bulkLoad", List.of())) {
            result.add(row.get("changeName"));
        }
        return result;
    }

    private Set<String> extractAsyncLoadTables(Map<String, List<Map<String, String>>> byType) {
        // create_async_load: change_name is operation name, attribute_name holds the table name
        Set<String> result = new HashSet<>();
        for (var row : byType.getOrDefault("create_async_load", List.of())) {
            result.add(row.get("name"));
        }
        return result;
    }

    private Map<String, List<SequenceMapping>> extractSequences(Map<String, List<Map<String, String>>> byType) {
        // autoGenerate rows: changeName=tableName, name=columnName, value=format pattern (e.g. "pc-{seq}") or "uuid"
        // Sequence name convention: {table}_{column}_seq
        // Format pattern: uppercase value with {seq} → {SEQ}, or null if no braces
        Map<String, List<SequenceMapping>> result = new HashMap<>();
        for (var row : byType.getOrDefault("autoGenerate", List.of())) {
            String table = row.get("changeName");
            String col = row.get("name");
            String val = row.get("value");
            if (val == null || "uuid".equalsIgnoreCase(val)) continue; // UUID PK, not a sequence
            String seqName = table + "_" + col + "_seq";
            // Normalize only the {seq} token to uppercase; preserve date-pattern tokens (dd.MM.yyyy etc.)
            String pattern = val.replaceAll("(?i)\\{seq\\}", "{SEQ}");
            result.computeIfAbsent(table, t -> new ArrayList<>())
                  .add(new SequenceMapping(col, seqName, pattern));
        }
        return result;
    }

    private Map<String, RlsRule> indexRlsByTable(List<Map<String, String>> rules) {
        Map<String, RlsRule> result = new HashMap<>();
        for (var r : rules) {
            result.put(r.get("checkTable"), new RlsRule(r.get("jwtAttribute"), r.get("checkColumn")));
        }
        return result;
    }

    private Map<String, SearchConditionDefinition> buildSearchConditions(
            Map<String, List<Map<String, String>>> byType,
            Map<String, List<ColumnDefinition>> allColumns,
            Map<String, Map<String, String>> permissions,
            Map<String, RlsRule> readRls,
            Set<String> views) {

        // Group search condition rows by changeName (= view name)
        Map<String, List<Map<String, String>>> scRows = new HashMap<>();
        for (var row : byType.getOrDefault("searchCondition", List.of())) {
            scRows.computeIfAbsent(row.get("changeName"), k -> new ArrayList<>()).add(row);
        }

        // nestedRead rows: changeName=scName(no _v), name=refTable, value=colAlias
        Map<String, Map<String, String>> nestedReadBySc = new HashMap<>();
        for (var row : byType.getOrDefault("nestedRead", List.of())) {
            nestedReadBySc.computeIfAbsent(row.get("changeName"), k -> new LinkedHashMap<>())
                         .put(row.get("value"), row.get("name")); // colAlias → refTable
        }

        Map<String, SearchConditionDefinition> result = new LinkedHashMap<>();
        for (var entry : scRows.entrySet()) {
            String metaName = entry.getKey();        // e.g. "project_by_name_or_owner" (no _v)
            String dbViewName = metaName + "_v";     // actual DB view name
            if (!views.contains(dbViewName)) continue; // view not present in schema
            List<Map<String, String>> rows = entry.getValue();

            List<FilterColumn> filterCols = new ArrayList<>();
            PaginationType paginationType = PaginationType.NONE;
            Set<String> requiredColumns = new HashSet<>();
            Integer limit = null;

            for (var row : rows) {
                String attrName = row.get("name");
                String attrValue = row.get("value");
                FilterType ft = parseFilterType(attrName);
                if (ft != null) {
                    filterCols.add(new FilterColumn(attrValue, ft));
                } else if ("pagination".equals(attrName)) {
                    paginationType = switch (attrValue) {
                        case "page" -> PaginationType.PAGE;
                        case "offset" -> PaginationType.OFFSET;
                        default -> PaginationType.NONE;
                    };
                } else if ("requiredColumn".equals(attrName)) {
                    requiredColumns.add(attrValue);
                } else if ("limit".equals(attrName)) {
                    try { limit = Integer.parseInt(attrValue); } catch (NumberFormatException ignored) {}
                }
            }

            List<ColumnDefinition> cols = allColumns.getOrDefault(dbViewName, List.of());
            String permExpr = permissions.getOrDefault(dbViewName, Map.of()).getOrDefault("S", "isAuthenticated()");
            result.put(dbViewName, new SearchConditionDefinition(
                    dbViewName, cols, filterCols, paginationType, limit,
                    readRls.get(dbViewName), permExpr, requiredColumns,
                    nestedReadBySc.getOrDefault(metaName, Map.of())));
        }
        return result;
    }

    private FilterType parseFilterType(String attrName) {
        return switch (attrName) {
            case "equalColumn" -> FilterType.EQUAL;
            case "startsWithColumn" -> FilterType.STARTS_WITH;
            case "containsColumn" -> FilterType.CONTAINS;
            case "inColumn" -> FilterType.IN;
            case "notInColumn" -> FilterType.NOT_IN;
            case "betweenColumn" -> FilterType.BETWEEN;
            case "notEqualColumn" -> FilterType.NOT_EQUAL;
            case "startsWithArrayColumn" -> FilterType.STARTS_WITH_ARRAY;
            default -> null;
        };
    }

    private Map<String, NestedDefinition> buildNestedDefinitions(
            List<Map<String, String>> rows, Map<String, EntityDefinition> entities) {
        // nested rows: changeName=operationName, name=parentTableName, value=fkColumnName
        Map<String, NestedDefinition> result = new LinkedHashMap<>();
        Map<String, List<Map<String, String>>> byOp = new HashMap<>();
        for (var r : rows) byOp.computeIfAbsent(r.get("changeName"), k -> new ArrayList<>()).add(r);

        for (var entry : byOp.entrySet()) {
            String opName = entry.getKey();
            List<Map<String, String>> opRows = entry.getValue();
            if (opRows.isEmpty()) continue;

            // Each row: name=childTable, value=fkColumnName
            // Derive parent table from fkColumn: "project_id" → "project"
            String fkColFirst = opRows.get(0).get("value");
            String parentTable = fkColFirst.endsWith("_id")
                    ? fkColFirst.substring(0, fkColFirst.length() - 3) : fkColFirst;
            EntityDefinition parentDef = entities.get(parentTable);
            if (parentDef == null) {
                log.warn("Nested op '{}': cannot derive parent from FK '{}', skipping", opName, fkColFirst);
                continue;
            }

            List<NestedChild> children = new ArrayList<>();
            for (var r : opRows) {
                String childTable = r.get("name");
                String fkCol = r.get("value");
                EntityDefinition childDef = entities.get(childTable);
                if (childDef == null) {
                    log.warn("Nested op '{}': child table '{}' not found, skipping child", opName, childTable);
                    continue;
                }
                children.add(new NestedChild(childDef, fkCol, childTable));
            }
            result.put(opName, new NestedDefinition(opName, parentDef, parentTable, children));
        }
        return result;
    }

    private Map<String, PartialUpdateDefinition> buildPartialUpdates(
            List<Map<String, String>> rows, Map<String, EntityDefinition> entities) {
        // partialUpdate rows: changeName=operationName, name=tableName, value=columnName
        Map<String, List<Map<String, String>>> byOp = new HashMap<>();
        for (var r : rows) byOp.computeIfAbsent(r.get("changeName"), k -> new ArrayList<>()).add(r);

        Map<String, PartialUpdateDefinition> result = new LinkedHashMap<>();
        for (var entry : byOp.entrySet()) {
            String opName = entry.getKey();
            List<Map<String, String>> opRows = entry.getValue();
            if (opRows.isEmpty()) continue;

            String tableName = opRows.get(0).get("name");
            EntityDefinition entityDef = entities.get(tableName);
            if (entityDef == null) {
                log.warn("PartialUpdate '{}': table '{}' not found, skipping", opName, tableName);
                continue;
            }
            List<String> cols = opRows.stream().map(r -> r.get("value")).toList();
            result.put(opName, new PartialUpdateDefinition(opName, entityDef, cols));
        }
        return result;
    }

    private Map<String, EnumDefinition> buildEnums(Map<String, List<Map<String, String>>> byType) {
        // type rows: changeName=typeName, name="label", value=enumValue
        // label rows: changeName=typeName, name=enumValue, value=displayLabel
        Map<String, Map<String, String>> labelsByType = new HashMap<>();
        for (var row : byType.getOrDefault("label", List.of())) {
            labelsByType.computeIfAbsent(row.get("changeName"), k -> new LinkedHashMap<>())
                        .put(row.get("name"), row.get("value"));
        }

        Map<String, EnumDefinition> result = new LinkedHashMap<>();
        Set<String> typeNames = new HashSet<>();
        for (var row : byType.getOrDefault("type", List.of())) {
            typeNames.add(row.get("changeName"));
        }
        for (String typeName : typeNames) {
            Map<String, String> labels = labelsByType.getOrDefault(typeName, Map.of());
            result.put(typeName, new EnumDefinition(typeName, labels));
        }
        return result;
    }
}
