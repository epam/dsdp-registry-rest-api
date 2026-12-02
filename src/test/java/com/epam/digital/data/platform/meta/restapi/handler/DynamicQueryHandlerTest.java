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

package com.epam.digital.data.platform.meta.restapi.handler;

import com.epam.digital.data.platform.meta.restapi.registry.ColumnDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.model.core.dto.File;
import com.epam.digital.data.platform.restapi.core.service.JwtInfoProvider;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.SelectFieldOrAsterisk;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link DynamicQueryHandler#selectFields()}.
 *
 * Changed code (the new first branch):
 *   if (col.isFile() && col.isArray())  → FILE_ARRAY_DATA_TYPE  (new branch)
 *   else if (col.isFile())              → FILE_DATA_TYPE
 *   else if (col.isArray())             → ARRAY_DATA_TYPE
 *   else                                → plain Object field
 *
 * We verify the correct jOOQ DataType is attached to each field by inspecting
 * the Java type exposed via Field.getType().
 */
@ExtendWith(MockitoExtension.class)
class DynamicQueryHandlerTest {

    @Mock
    private EntityRegistry registry;
    @Mock
    private JwtInfoProvider jwtInfoProvider;
    @Mock
    private DSLContext dslContext;

    // Convenience factory
    private DynamicQueryHandler handler(List<ColumnDefinition> cols) {
        EntityDefinition entity = new EntityDefinition(
                "my_table", "id", cols,
                Map.of(), null, null, List.of(),
                false, false);
        return new DynamicQueryHandler(entity, registry, jwtInfoProvider, dslContext,
                new RowConverter(new tools.jackson.databind.json.JsonMapper()));
    }

    // ------------------------------------------------------------------
    // Helper: extract the java.lang.Class that jOOQ bound to a field
    // ------------------------------------------------------------------
    @SuppressWarnings("unchecked")
    private Class<?> fieldType(List<SelectFieldOrAsterisk> fields, int index) {
        return ((Field<?>) fields.get(index)).getType();
    }

    // ------------------------------------------------------------------
    // NEW branch: file AND array  →  FILE_ARRAY_DATA_TYPE  (List.class)
    // ------------------------------------------------------------------

    @Test
    void selectFields_fileAndArray_usesFileArrayDataType() {
        ColumnDefinition col = new ColumnDefinition(
                "attachments", "File", true, /*array*/ true, /*file*/ true, "File");

        List<SelectFieldOrAsterisk> fields = handler(List.of(col)).selectFields();

        assertThat(fields).hasSize(1);
        assertThat(fieldType(fields, 0)).isEqualTo(List.class);
    }

    // ------------------------------------------------------------------
    // file only (NOT array)  →  FILE_DATA_TYPE  (File.class)
    // ------------------------------------------------------------------

    @Test
    void selectFields_fileNotArray_usesFileDataType() {
        ColumnDefinition col = new ColumnDefinition(
                "photo", "File", false, /*array*/ false, /*file*/ true, null);

        List<SelectFieldOrAsterisk> fields = handler(List.of(col)).selectFields();

        assertThat(fields).hasSize(1);
        assertThat(fieldType(fields, 0)).isEqualTo(File.class);
    }

    // ------------------------------------------------------------------
    // array only (NOT file)  →  ARRAY_DATA_TYPE  (Object[].class)
    // ------------------------------------------------------------------

    @Test
    void selectFields_arrayNotFile_usesArrayDataType() {
        ColumnDefinition col = new ColumnDefinition(
                "tags", "String", true, /*array*/ true, /*file*/ false, "String");

        List<SelectFieldOrAsterisk> fields = handler(List.of(col)).selectFields();

        assertThat(fields).hasSize(1);
        assertThat(fieldType(fields, 0)).isEqualTo(Object[].class);
    }

    // ------------------------------------------------------------------
    // neither file nor array  →  plain field  (Object.class)
    // ------------------------------------------------------------------

    @Test
    void selectFields_plainScalar_usesPlainField() {
        ColumnDefinition col = new ColumnDefinition(
                "name", "String", true, /*array*/ false, /*file*/ false, null);

        List<SelectFieldOrAsterisk> fields = handler(List.of(col)).selectFields();

        assertThat(fields).hasSize(1);
        assertThat(fieldType(fields, 0)).isEqualTo(Object.class);
    }

    // ------------------------------------------------------------------
    // Mixed column list — all four branches in one call
    // ------------------------------------------------------------------

    @Test
    void selectFields_mixedColumns_eachBranchProducesCorrectType() {
        List<ColumnDefinition> cols = List.of(
                new ColumnDefinition("docs",    "File",   true, true,  true,  "File"),   // file+array
                new ColumnDefinition("avatar",  "File",   true, false, true,  null),     // file only
                new ColumnDefinition("tags",    "String", true, true,  false, "String"), // array only
                new ColumnDefinition("surname", "String", true, false, false, null)      // plain
        );

        List<SelectFieldOrAsterisk> fields = handler(cols).selectFields();

        assertThat(fields).hasSize(4);
        assertThat(fieldType(fields, 0)).isEqualTo(List.class);     // FILE_ARRAY_DATA_TYPE
        assertThat(fieldType(fields, 1)).isEqualTo(File.class);     // FILE_DATA_TYPE
        assertThat(fieldType(fields, 2)).isEqualTo(Object[].class); // ARRAY_DATA_TYPE
        assertThat(fieldType(fields, 3)).isEqualTo(Object.class);   // plain
    }

    // ------------------------------------------------------------------
    // Empty column list → empty field list
    // ------------------------------------------------------------------

    @Test
    void selectFields_noColumns_returnsEmptyList() {
        List<SelectFieldOrAsterisk> fields = handler(List.of()).selectFields();
        assertThat(fields).isEmpty();
    }

    // ------------------------------------------------------------------
    // Field names are preserved
    // ------------------------------------------------------------------

    @Test
    void selectFields_fieldNamesArePreserved() {
        List<ColumnDefinition> cols = List.of(
                new ColumnDefinition("file_arr_col", "File",   false, true,  true,  "File"),
                new ColumnDefinition("file_col",     "File",   false, false, true,  null),
                new ColumnDefinition("arr_col",      "String", false, true,  false, "String"),
                new ColumnDefinition("scalar_col",   "String", false, false, false, null)
        );

        List<SelectFieldOrAsterisk> fields = handler(cols).selectFields();

        assertThat(((Field<?>) fields.get(0)).getName()).isEqualTo("file_arr_col");
        assertThat(((Field<?>) fields.get(1)).getName()).isEqualTo("file_col");
        assertThat(((Field<?>) fields.get(2)).getName()).isEqualTo("arr_col");
        assertThat(((Field<?>) fields.get(3)).getName()).isEqualTo("scalar_col");
    }
}
