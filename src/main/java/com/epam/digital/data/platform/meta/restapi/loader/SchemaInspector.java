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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class SchemaInspector {

    private static final Logger log = LoggerFactory.getLogger(SchemaInspector.class);

    private static final String COLUMNS_QUERY = """
            SELECT c.table_name,
                   c.column_name,
                   c.data_type,
                   c.udt_name,
                   c.is_nullable,
                   e.data_type AS element_type,
                   e.udt_name  AS element_udt_name
            FROM information_schema.columns c
            LEFT JOIN information_schema.element_types e
                   ON c.dtd_identifier = e.collection_type_identifier
                   AND c.table_schema  = e.object_schema
                   AND c.table_name    = e.object_name
            WHERE c.table_schema = ?
              AND c.table_name NOT LIKE 'ddm%'
              AND c.table_name NOT LIKE 'test%'
              AND c.table_name NOT LIKE 'public.%'
            ORDER BY c.table_name, c.ordinal_position
            """;

    private static final String TABLES_QUERY = """
            SELECT table_name, table_type
            FROM information_schema.tables
            WHERE table_schema = ?
              AND table_name NOT LIKE 'ddm%'
              AND table_name NOT LIKE 'test%'
            ORDER BY table_name
            """;

    private static final String PK_QUERY = """
            SELECT kcu.table_name, kcu.column_name
            FROM information_schema.table_constraints tc
            JOIN information_schema.key_column_usage kcu
                 ON tc.constraint_name = kcu.constraint_name
                 AND tc.table_schema   = kcu.table_schema
            WHERE tc.constraint_type = 'PRIMARY KEY'
              AND tc.table_schema = ?
            """;

    private final JdbcTemplate jdbc;
    private final String schema;

    public SchemaInspector(@Qualifier("metadataJdbcTemplate") JdbcTemplate jdbc,
                           @Value("${meta.schema:registry}") String schema) {
        this.jdbc = jdbc;
        this.schema = schema;
    }

    public List<String> loadTableNames() {
        return jdbc.queryForList(TABLES_QUERY, String.class, schema)
                   .stream()
                   .filter(r -> true)
                   .toList();
    }

    /** Returns map of tableName → list of ColumnDefinition for all tables/views in the schema. */
    public Map<String, List<ColumnDefinition>> loadColumns() {
        Map<String, List<ColumnDefinition>> result = new HashMap<>();
        jdbc.query(COLUMNS_QUERY, rs -> {
            String table = rs.getString("table_name");
            String colName = rs.getString("column_name");
            String dataType = rs.getString("data_type");
            String udtName = rs.getString("udt_name");
            boolean nullable = "YES".equalsIgnoreCase(rs.getString("is_nullable"));
            String elementUdtName = rs.getString("element_udt_name");

            boolean isArray = "ARRAY".equalsIgnoreCase(dataType);
            boolean isFile = isFileType(isArray ? elementUdtName : udtName);
            String javaType = resolveJavaType(isArray ? elementUdtName : udtName, isArray);
            String arrayElemType = isArray ? resolveJavaType(elementUdtName, false) : null;

            result.computeIfAbsent(table, t -> new ArrayList<>())
                  .add(new ColumnDefinition(colName, javaType, nullable, isArray, isFile, arrayElemType));
        }, schema);
        log.info("SchemaInspector: loaded columns for {} tables/views", result.size());
        return result;
    }

    /** Returns map of tableName → PK column name. */
    public Map<String, String> loadPrimaryKeys() {
        Map<String, String> result = new HashMap<>();
        jdbc.query(PK_QUERY, rs -> {
            result.put(rs.getString("table_name"), rs.getString("column_name"));
        }, schema);
        return result;
    }

    /** Returns set of table names (excludes views). */
    public Set<String> loadTableNamesOnly() {
        Set<String> result = new HashSet<>();
        jdbc.query(TABLES_QUERY, rs -> {
            if ("BASE TABLE".equalsIgnoreCase(rs.getString("table_type"))) {
                result.add(rs.getString("table_name"));
            }
        }, schema);
        return result;
    }

    /** Returns set of view names. */
    public Set<String> loadViewNames() {
        Set<String> result = new HashSet<>();
        jdbc.query(TABLES_QUERY, rs -> {
            if ("VIEW".equalsIgnoreCase(rs.getString("table_type"))) {
                result.add(rs.getString("table_name"));
            }
        }, schema);
        return result;
    }

    // PostgreSQL type_file is a composite type with specific structure
    private boolean isFileType(String udtName) {
        return udtName != null && udtName.equals("type_file");
    }

    private String resolveJavaType(String udtName, boolean isArray) {
        if (udtName == null) return "Object";
        return switch (udtName.toLowerCase()) {
            case "uuid" -> "UUID";
            case "text", "varchar", "bpchar", "char", "name" -> "String";
            case "int4", "int2", "integer", "smallint" -> "Integer";
            case "int8", "bigint", "serial", "bigserial" -> "Long";
            case "numeric", "decimal" -> "BigDecimal";
            case "bool", "boolean" -> "Boolean";
            case "date" -> "LocalDate";
            case "timestamp", "timestamptz", "timestamp with time zone",
                 "timestamp without time zone" -> "LocalDateTime";
            case "type_file" -> "File";
            case "jsonb", "json" -> "Object";
            case "geometry" -> "String";
            default -> "Object";
        };
    }
}
