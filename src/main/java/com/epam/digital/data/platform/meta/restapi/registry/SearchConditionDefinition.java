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

package com.epam.digital.data.platform.meta.restapi.registry;

import java.util.List;
import java.util.Map;
import java.util.Set;

public class SearchConditionDefinition {

    public enum PaginationType { NONE, PAGE, OFFSET }

    private final String viewName;
    private final List<ColumnDefinition> columns;
    private final List<FilterColumn> filterColumns;
    private final PaginationType paginationType;
    private final Integer defaultLimit;
    private final RlsRule readRlsRule;
    private final String permissionExpression;
    private final Set<String> requiredColumns;
    /** Maps view column alias → referenced table name for nested entity expansion. */
    private final Map<String, String> nestedReadColumns;

    public SearchConditionDefinition(String viewName, List<ColumnDefinition> columns,
                                     List<FilterColumn> filterColumns, PaginationType paginationType,
                                     Integer defaultLimit, RlsRule readRlsRule,
                                     String permissionExpression, Set<String> requiredColumns,
                                     Map<String, String> nestedReadColumns) {
        this.viewName = viewName;
        this.columns = columns;
        this.filterColumns = filterColumns;
        this.paginationType = paginationType;
        this.defaultLimit = defaultLimit;
        this.readRlsRule = readRlsRule;
        this.permissionExpression = permissionExpression;
        this.requiredColumns = requiredColumns;
        this.nestedReadColumns = nestedReadColumns;
    }

    public String getViewName() { return viewName; }
    public List<ColumnDefinition> getColumns() { return columns; }
    public List<FilterColumn> getFilterColumns() { return filterColumns; }
    public PaginationType getPaginationType() { return paginationType; }
    /** True only for page-based (pageNo/pageSize) pagination. */
    public boolean isPaginated() { return paginationType == PaginationType.PAGE; }
    public Integer getDefaultLimit() { return defaultLimit; }
    public RlsRule getReadRlsRule() { return readRlsRule; }
    public String getPermissionExpression() { return permissionExpression; }
    public Set<String> getRequiredColumns() { return requiredColumns; }
    public Map<String, String> getNestedReadColumns() { return nestedReadColumns; }

    /** Converts view name to endpoint path segment (e.g. person_by_name_v → person-by-name). */
    public String getEndpoint() {
        String base = viewName.endsWith("_v") ? viewName.substring(0, viewName.length() - 2) : viewName;
        return base.replace('_', '-');
    }
}
