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

public class NestedDefinition {

    private final String operationName;
    private final EntityDefinition parentEntity;
    private final String parentBodyKey;
    private final List<NestedChild> children;

    public NestedDefinition(String operationName, EntityDefinition parentEntity,
                            String parentBodyKey, List<NestedChild> children) {
        this.operationName = operationName;
        this.parentEntity = parentEntity;
        this.parentBodyKey = parentBodyKey;
        this.children = children;
    }

    public String getOperationName() { return operationName; }
    public EntityDefinition getParentEntity() { return parentEntity; }
    public String getParentBodyKey() { return parentBodyKey; }
    public List<NestedChild> getChildren() { return children; }

    public String getEndpoint() {
        return operationName.replace('_', '-');
    }
}
