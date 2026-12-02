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

import com.epam.digital.data.platform.restapi.core.tabledata.TableDataProvider;

import java.util.List;
import java.util.Map;

public class EntityDefinition implements TableDataProvider {

    private final String tableName;
    private final String pkColumnName;
    private final List<ColumnDefinition> columns;
    private final Map<String, String> permissionExpressions;
    private final RlsRule readRlsRule;
    private final RlsRule writeRlsRule;
    private final List<SequenceMapping> sequenceMappings;
    private final boolean bulkLoadEnabled;
    private final boolean asyncLoadEnabled;

    public EntityDefinition(String tableName, String pkColumnName,
                            List<ColumnDefinition> columns,
                            Map<String, String> permissionExpressions,
                            RlsRule readRlsRule, RlsRule writeRlsRule,
                            List<SequenceMapping> sequenceMappings,
                            boolean bulkLoadEnabled,
                            boolean asyncLoadEnabled) {
        this.tableName = tableName;
        this.pkColumnName = pkColumnName;
        this.columns = columns;
        this.permissionExpressions = permissionExpressions;
        this.readRlsRule = readRlsRule;
        this.writeRlsRule = writeRlsRule;
        this.sequenceMappings = sequenceMappings;
        this.bulkLoadEnabled = bulkLoadEnabled;
        this.asyncLoadEnabled = asyncLoadEnabled;
    }

    @Override
    public String tableName() { return tableName; }

    @Override
    public String pkColumnName() { return pkColumnName; }

    public List<ColumnDefinition> getColumns() { return columns; }

    /** Returns only non-array, non-file scalar columns (excluding the PK). */
    public List<ColumnDefinition> getScalarColumns() {
        return columns.stream()
                .filter(c -> !c.isArray() && !c.isFile())
                .toList();
    }

    public List<ColumnDefinition> getArrayColumns() {
        return columns.stream().filter(ColumnDefinition::isArray).toList();
    }

    public List<ColumnDefinition> getFileColumns() {
        return columns.stream().filter(ColumnDefinition::isFile).toList();
    }

    /** Spring Security expression for the given operation key (S/I/U/D). */
    public String getPermissionExpression(String operation) {
        return permissionExpressions.getOrDefault(operation, "isAuthenticated()");
    }

    public RlsRule getReadRlsRule() { return readRlsRule; }
    public RlsRule getWriteRlsRule() { return writeRlsRule; }
    public List<SequenceMapping> getSequenceMappings() { return sequenceMappings; }
    public boolean isBulkLoadEnabled() { return bulkLoadEnabled; }
    public boolean isAsyncLoadEnabled() { return asyncLoadEnabled; }
}
