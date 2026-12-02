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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;

import java.sql.ResultSet;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link SchemaInspector#loadColumns()}.
 *
 * The main focus is the fix on line 90:
 *   boolean isFile = isFileType(isArray ? elementUdtName : udtName);
 *
 * We simulate the JdbcTemplate.query(String, RowCallbackHandler, Object...) callback
 * using doAnswer, driving a mocked ResultSet with the values that matter for each scenario.
 */
@ExtendWith(MockitoExtension.class)
@SuppressWarnings({"java:S2077", "squid:S2077"})
class SchemaInspectorTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    // SchemaInspector uses constructor injection with @Qualifier/@Value — construct directly.
    private SchemaInspector inspector() {
        SchemaInspector si = new SchemaInspector(jdbcTemplate, "registry");
        return si;
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /**
     * Configures jdbcTemplate.query(...) so it invokes the RowCallbackHandler once
     * with a ResultSet backed by the supplied values.
     */
    private void stubQueryWithOneRow(String table, String column,
                                     String dataType, String udtName,
                                     String isNullable, String elementUdtName)
            throws Exception {

        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("table_name")).thenReturn(table);
        when(rs.getString("column_name")).thenReturn(column);
        when(rs.getString("data_type")).thenReturn(dataType);
        when(rs.getString("udt_name")).thenReturn(udtName);
        when(rs.getString("is_nullable")).thenReturn(isNullable);
        when(rs.getString("element_udt_name")).thenReturn(elementUdtName);

        doAnswer(inv -> {
            RowCallbackHandler handler = inv.getArgument(1);
            handler.processRow(rs);
            return null;
        }).when(jdbcTemplate).query(anyString(), any(RowCallbackHandler.class), (Object[]) any());
    }

    // ------------------------------------------------------------------
    // Tests for the changed line: isFile = isFileType(isArray ? elementUdtName : udtName)
    // ------------------------------------------------------------------

    /**
     * BUG FIX SCENARIO: array-of-type_file column.
     *
     * Before the fix the code used udtName="_type_file" which does NOT match "type_file",
     * so isFile was false. After the fix it uses elementUdtName="type_file" → isFile=true.
     */
    @Test
    void loadColumns_arrayOfTypeFile_isFileTrue() throws Exception {
        stubQueryWithOneRow("my_table", "attachments",
                "ARRAY", "_type_file",
                "YES", "type_file");

        Map<String, List<ColumnDefinition>> result = inspector().loadColumns();

        assertThat(result).containsKey("my_table");
        ColumnDefinition col = result.get("my_table").get(0);
        assertThat(col.getName()).isEqualTo("attachments");
        assertThat(col.isArray()).isTrue();
        assertThat(col.isFile()).isTrue();
    }

    /**
     * Regular (non-array) type_file column — the original path (udtName used directly).
     * isFile must still be true.
     */
    @Test
    void loadColumns_scalarTypeFile_isFileTrue() throws Exception {
        stubQueryWithOneRow("my_table", "photo",
                "USER-DEFINED", "type_file",
                "NO", null);

        Map<String, List<ColumnDefinition>> result = inspector().loadColumns();

        ColumnDefinition col = result.get("my_table").get(0);
        assertThat(col.isArray()).isFalse();
        assertThat(col.isFile()).isTrue();
    }

    /**
     * Plain scalar column (uuid) — neither file nor array.
     */
    @Test
    void loadColumns_scalarUuid_notFileNotArray() throws Exception {
        stubQueryWithOneRow("my_table", "id",
                "uuid", "uuid",
                "NO", null);

        Map<String, List<ColumnDefinition>> result = inspector().loadColumns();

        ColumnDefinition col = result.get("my_table").get(0);
        assertThat(col.isArray()).isFalse();
        assertThat(col.isFile()).isFalse();
        assertThat(col.getJavaType()).isEqualTo("UUID");
    }

    /**
     * Array of a non-file type (e.g. text[]).
     * elementUdtName is "text", which is NOT "type_file" → isFile=false.
     */
    @Test
    void loadColumns_arrayOfText_notFile() throws Exception {
        stubQueryWithOneRow("my_table", "tags",
                "ARRAY", "_text",
                "YES", "text");

        Map<String, List<ColumnDefinition>> result = inspector().loadColumns();

        ColumnDefinition col = result.get("my_table").get(0);
        assertThat(col.isArray()).isTrue();
        assertThat(col.isFile()).isFalse();
    }

    /**
     * Nullable flag is propagated correctly for nullable="YES".
     */
    @Test
    void loadColumns_nullableYes_isNullableTrue() throws Exception {
        stubQueryWithOneRow("tbl", "note", "text", "text", "YES", null);

        ColumnDefinition col = inspector().loadColumns().get("tbl").get(0);
        assertThat(col.isNullable()).isTrue();
    }

    /**
     * Nullable flag propagated for nullable="NO".
     */
    @Test
    void loadColumns_nullableNo_isNullableFalse() throws Exception {
        stubQueryWithOneRow("tbl", "code", "text", "text", "NO", null);

        ColumnDefinition col = inspector().loadColumns().get("tbl").get(0);
        assertThat(col.isNullable()).isFalse();
    }

    /**
     * arrayElementType is set for array columns and null for scalar columns.
     */
    @Test
    void loadColumns_arrayColumn_arrayElementTypeIsSet() throws Exception {
        stubQueryWithOneRow("tbl", "items", "ARRAY", "_int4", "YES", "int4");

        ColumnDefinition col = inspector().loadColumns().get("tbl").get(0);
        assertThat(col.isArray()).isTrue();
        assertThat(col.getArrayElementType()).isEqualTo("Integer");
    }

    @Test
    void loadColumns_scalarColumn_arrayElementTypeIsNull() throws Exception {
        stubQueryWithOneRow("tbl", "name", "text", "text", "YES", null);

        ColumnDefinition col = inspector().loadColumns().get("tbl").get(0);
        assertThat(col.isArray()).isFalse();
        assertThat(col.getArrayElementType()).isNull();
    }

    /**
     * When the query callback is never invoked (no rows), the result map is empty.
     */
    @Test
    void loadColumns_noRows_returnsEmptyMap() {
        doAnswer(inv -> null)
                .when(jdbcTemplate).query(anyString(), any(RowCallbackHandler.class), (Object[]) any());

        Map<String, List<ColumnDefinition>> result = inspector().loadColumns();
        assertThat(result).isEmpty();
    }

    /**
     * Multiple rows for different tables are grouped by table name.
     */
    @Test
    void loadColumns_multipleTablesAndColumns_groupedByTable() throws Exception {
        ResultSet rs1 = mock(ResultSet.class);
        when(rs1.getString("table_name")).thenReturn("table_a");
        when(rs1.getString("column_name")).thenReturn("col1");
        when(rs1.getString("data_type")).thenReturn("text");
        when(rs1.getString("udt_name")).thenReturn("text");
        when(rs1.getString("is_nullable")).thenReturn("YES");
        when(rs1.getString("element_udt_name")).thenReturn(null);

        ResultSet rs2 = mock(ResultSet.class);
        when(rs2.getString("table_name")).thenReturn("table_b");
        when(rs2.getString("column_name")).thenReturn("col2");
        when(rs2.getString("data_type")).thenReturn("ARRAY");
        when(rs2.getString("udt_name")).thenReturn("_type_file");
        when(rs2.getString("is_nullable")).thenReturn("NO");
        when(rs2.getString("element_udt_name")).thenReturn("type_file");

        doAnswer(inv -> {
            RowCallbackHandler handler = inv.getArgument(1);
            handler.processRow(rs1);
            handler.processRow(rs2);
            return null;
        }).when(jdbcTemplate).query(anyString(), any(RowCallbackHandler.class), (Object[]) any());

        Map<String, List<ColumnDefinition>> result = inspector().loadColumns();

        assertThat(result).containsKeys("table_a", "table_b");
        assertThat(result.get("table_a")).hasSize(1);
        assertThat(result.get("table_b")).hasSize(1);

        ColumnDefinition colB = result.get("table_b").get(0);
        assertThat(colB.isFile()).isTrue();
        assertThat(colB.isArray()).isTrue();
    }
}
