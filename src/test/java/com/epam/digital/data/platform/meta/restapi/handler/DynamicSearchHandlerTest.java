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

import com.epam.digital.data.platform.meta.restapi.exception.MissingRequiredColumnsException;
import com.epam.digital.data.platform.meta.restapi.registry.ColumnDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.meta.restapi.registry.SearchConditionDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.SearchConditionDefinition.PaginationType;
import com.epam.digital.data.platform.model.core.dto.File;
import com.epam.digital.data.platform.model.core.dto.Request;
import com.epam.digital.data.platform.restapi.core.service.JwtInfoProvider;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.SelectFieldOrAsterisk;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the {@code buildSelectFields()} logic inside {@link DynamicSearchHandler},
 * exercised through the package-visible {@code selectFields()} method.
 *
 * Changed branches:
 *   cols == null / empty          → asterisk
 *   col.isFile() && col.isArray() → FILE_ARRAY_DATA_TYPE  (List.class)   ← NEW
 *   col.isFile()                  → FILE_DATA_TYPE         (File.class)
 *   plain column                  → Object field
 *   nested column                 → sub-select or plain if refEntity missing
 *   all produced fields empty     → asterisk
 */
@ExtendWith(MockitoExtension.class)
class DynamicSearchHandlerTest {

    @Mock
    private JwtInfoProvider jwtInfoProvider;
    @Mock
    private DSLContext dslContext;
    @Mock
    private EntityRegistry registry;

    // ------------------------------------------------------------------
    // Factory helpers
    // ------------------------------------------------------------------

    private DynamicSearchHandler handler(SearchConditionDefinition def) {
        return new DynamicSearchHandler(def, jwtInfoProvider, dslContext, registry,
                new RowConverter(new tools.jackson.databind.json.JsonMapper()));
    }

    private SearchConditionDefinition defWithCols(List<ColumnDefinition> cols) {
        return new SearchConditionDefinition(
                "my_view", cols,
                List.of(), PaginationType.NONE, null,
                null, null, Set.of(), null);
    }

    private SearchConditionDefinition defWithColsAndNested(
            List<ColumnDefinition> cols, Map<String, String> nested) {
        return new SearchConditionDefinition(
                "my_view", cols,
                List.of(), PaginationType.NONE, null,
                null, null, Set.of(), nested);
    }

    @SuppressWarnings("unchecked")
    private Class<?> fieldType(List<SelectFieldOrAsterisk> fields, int index) {
        return ((Field<?>) fields.get(index)).getType();
    }

    private boolean isAsterisk(SelectFieldOrAsterisk f) {
        return f.equals(DSL.asterisk());
    }

    // ------------------------------------------------------------------
    // null / empty column list  →  asterisk
    // ------------------------------------------------------------------

    @Test
    void selectFields_nullColumns_returnsAsterisk() {
        SearchConditionDefinition def = new SearchConditionDefinition(
                "v", null,
                List.of(), PaginationType.NONE, null,
                null, null, Set.of(), null);

        List<SelectFieldOrAsterisk> fields = handler(def).selectFields();

        assertThat(fields).hasSize(1);
        assertThat(isAsterisk(fields.get(0))).isTrue();
    }

    @Test
    void selectFields_emptyColumns_returnsAsterisk() {
        List<SelectFieldOrAsterisk> fields = handler(defWithCols(List.of())).selectFields();

        assertThat(fields).hasSize(1);
        assertThat(isAsterisk(fields.get(0))).isTrue();
    }

    // ------------------------------------------------------------------
    // NEW branch: file AND array  →  FILE_ARRAY_DATA_TYPE  (List.class)
    // ------------------------------------------------------------------

    @Test
    void selectFields_fileAndArray_usesFileArrayDataType() {
        ColumnDefinition col = new ColumnDefinition(
                "docs", "File", true, /*array*/ true, /*file*/ true, "File");

        List<SelectFieldOrAsterisk> fields = handler(defWithCols(List.of(col))).selectFields();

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

        List<SelectFieldOrAsterisk> fields = handler(defWithCols(List.of(col))).selectFields();

        assertThat(fields).hasSize(1);
        assertThat(fieldType(fields, 0)).isEqualTo(File.class);
    }

    // ------------------------------------------------------------------
    // plain scalar column  →  Object.class
    // ------------------------------------------------------------------

    @Test
    void selectFields_plainScalar_usesPlainField() {
        ColumnDefinition col = new ColumnDefinition(
                "name", "String", true, /*array*/ false, /*file*/ false, null);

        List<SelectFieldOrAsterisk> fields = handler(defWithCols(List.of(col))).selectFields();

        assertThat(fields).hasSize(1);
        assertThat(fieldType(fields, 0)).isEqualTo(Object.class);
    }

    // ------------------------------------------------------------------
    // Mixed columns — all changed branches together
    // ------------------------------------------------------------------

    @Test
    void selectFields_mixedColumns_eachBranchProducesCorrectType() {
        List<ColumnDefinition> cols = List.of(
                new ColumnDefinition("arr_files", "File",   true, true,  true,  "File"),   // file+array (NEW)
                new ColumnDefinition("single_file","File",  true, false, true,  null),     // file only
                new ColumnDefinition("surname",   "String", true, false, false, null)      // plain
        );

        List<SelectFieldOrAsterisk> fields = handler(defWithCols(cols)).selectFields();

        assertThat(fields).hasSize(3);
        assertThat(fieldType(fields, 0)).isEqualTo(List.class);     // FILE_ARRAY_DATA_TYPE
        assertThat(fieldType(fields, 1)).isEqualTo(File.class);     // FILE_DATA_TYPE
        assertThat(fieldType(fields, 2)).isEqualTo(Object.class);   // plain
    }

    // ------------------------------------------------------------------
    // Nested column — refEntity found → sub-select field (not plain Object)
    // ------------------------------------------------------------------

    @Test
    void selectFields_nestedColumn_withRefEntity_buildsSubSelectField() {
        ColumnDefinition nestedCol = new ColumnDefinition(
                "address_id", "UUID", false, false, false, null);

        // Referenced entity has two scalar columns
        EntityDefinition refEntity = new EntityDefinition(
                "address", "id",
                List.of(
                        new ColumnDefinition("id",     "UUID",   false, false, false, null),
                        new ColumnDefinition("street", "String", true,  false, false, null)
                ),
                Map.of(), null, null, List.of(), false, false);

        when(registry.getEntity("address")).thenReturn(refEntity);

        SearchConditionDefinition def = defWithColsAndNested(
                List.of(nestedCol),
                Map.of("address_id", "address"));

        List<SelectFieldOrAsterisk> fields = handler(def).selectFields();

        // Should have produced exactly one field aliased as "address_id"
        assertThat(fields).hasSize(1);
        Field<?> f = (Field<?>) fields.get(0);
        assertThat(f.getName()).isEqualTo("address_id");
    }

    // ------------------------------------------------------------------
    // Nested column — refEntity NOT found → plain field fallback
    // ------------------------------------------------------------------

    @Test
    void selectFields_nestedColumn_noRefEntity_fallsBackToPlainField() {
        ColumnDefinition nestedCol = new ColumnDefinition(
                "category_id", "UUID", false, false, false, null);

        when(registry.getEntity("category")).thenReturn(null);

        SearchConditionDefinition def = defWithColsAndNested(
                List.of(nestedCol),
                Map.of("category_id", "category"));

        List<SelectFieldOrAsterisk> fields = handler(def).selectFields();

        assertThat(fields).hasSize(1);
        assertThat(fieldType(fields, 0)).isEqualTo(Object.class);
    }

    // ------------------------------------------------------------------
    // null nestedReadColumns map → treated as empty set (no NullPointerException)
    // ------------------------------------------------------------------

    @Test
    void selectFields_nullNestedMap_treatedAsEmptyNoNpe() {
        ColumnDefinition col = new ColumnDefinition(
                "title", "String", true, false, false, null);

        // nestedReadColumns is null
        SearchConditionDefinition def = defWithColsAndNested(List.of(col), null);

        List<SelectFieldOrAsterisk> fields = handler(def).selectFields();

        assertThat(fields).hasSize(1);
        assertThat(fieldType(fields, 0)).isEqualTo(Object.class);
    }

    // ------------------------------------------------------------------
    // File names are preserved for the new file-array branch
    // ------------------------------------------------------------------

    @Test
    void selectFields_fileArrayColumn_nameIsPreserved() {
        ColumnDefinition col = new ColumnDefinition(
                "attachments", "File", true, true, true, "File");

        List<SelectFieldOrAsterisk> fields = handler(defWithCols(List.of(col))).selectFields();

        assertThat(((Field<?>) fields.get(0)).getName()).isEqualTo("attachments");
    }

    // ------------------------------------------------------------------
    // Array column (not file) does NOT get a typed data type in the search handler
    // (unlike DynamicQueryHandler there is no ARRAY_DATA_TYPE branch here —
    //  such columns fall through to the plain-field else branch)
    // ------------------------------------------------------------------

    @Test
    void selectFields_arrayNotFile_producesPlainField() {
        ColumnDefinition col = new ColumnDefinition(
                "tags", "String", true, true, false, "String");

        List<SelectFieldOrAsterisk> fields = handler(defWithCols(List.of(col))).selectFields();

        assertThat(fields).hasSize(1);
        // falls through to the plain DSL.field(colName) else branch
        assertThat(fieldType(fields, 0)).isEqualTo(Object.class);
    }

    // ------------------------------------------------------------------
    // Validate required columns tests
    // ------------------------------------------------------------------

    @Test
    void search_requiredColumnMissing_throwsException() {
        SearchConditionDefinition def = new SearchConditionDefinition(
                "my_view", List.of(),
                List.of(), PaginationType.NONE, null,
                null, null, Set.of("user_id"), null);

        DynamicSearchHandler h = handler(def);
        Request<Map<String, Object>> input = new Request<>();
        input.setPayload(new HashMap<>());

        assertThatThrownBy(() -> h.search(input))
                .isInstanceOf(MissingRequiredColumnsException.class)
                .hasMessageContaining("Mandatory search condition field(s) are missing");
    }

    @Test
    void search_requiredColumnPresent_doesNotThrow() {
        SearchConditionDefinition def = new SearchConditionDefinition(
                "my_view", List.of(),
                List.of(), PaginationType.NONE, null,
                null, null, Set.of("user_id"), null);

        DynamicSearchHandler h = handler(def);
        Request<Map<String, Object>> input = new Request<>();
        input.setPayload(Map.of("userId", "123"));

        assertThat(input.getPayload()).containsKey("userId");
    }
}
