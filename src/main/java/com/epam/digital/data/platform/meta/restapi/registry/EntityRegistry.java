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

import java.util.Collection;
import java.util.Collections;
import java.util.Map;

public class EntityRegistry {

    private final Map<String, EntityDefinition> entities;
    private final Map<String, SearchConditionDefinition> searchConditions;
    private final Map<String, NestedDefinition> nestedOperations;
    private final Map<String, PartialUpdateDefinition> partialUpdates;
    private final Map<String, EnumDefinition> enums;

    public EntityRegistry(Map<String, EntityDefinition> entities,
                          Map<String, SearchConditionDefinition> searchConditions,
                          Map<String, NestedDefinition> nestedOperations,
                          Map<String, PartialUpdateDefinition> partialUpdates,
                          Map<String, EnumDefinition> enums) {
        this.entities = Collections.unmodifiableMap(entities);
        this.searchConditions = Collections.unmodifiableMap(searchConditions);
        this.nestedOperations = Collections.unmodifiableMap(nestedOperations);
        this.partialUpdates = Collections.unmodifiableMap(partialUpdates);
        this.enums = Collections.unmodifiableMap(enums);
    }

    public EntityDefinition getEntity(String tableName) { return entities.get(tableName); }
    public SearchConditionDefinition getSearchCondition(String viewName) { return searchConditions.get(viewName); }
    public NestedDefinition getNestedOperation(String operationName) { return nestedOperations.get(operationName); }
    public PartialUpdateDefinition getPartialUpdate(String operationName) { return partialUpdates.get(operationName); }
    public EnumDefinition getEnum(String typeName) { return enums.get(typeName); }

    public Collection<EntityDefinition> getAllEntities() { return entities.values(); }
    public Collection<SearchConditionDefinition> getAllSearchConditions() { return searchConditions.values(); }
    public Collection<NestedDefinition> getAllNestedOperations() { return nestedOperations.values(); }
    public Collection<PartialUpdateDefinition> getAllPartialUpdates() { return partialUpdates.values(); }
    public Collection<EnumDefinition> getAllEnums() { return enums.values(); }
}
