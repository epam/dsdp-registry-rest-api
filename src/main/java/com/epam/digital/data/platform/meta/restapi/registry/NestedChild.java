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

public class NestedChild {

    private final EntityDefinition entityDefinition;
    private final String fkColumnName;
    private final String bodyKey;

    public NestedChild(EntityDefinition entityDefinition, String fkColumnName, String bodyKey) {
        this.entityDefinition = entityDefinition;
        this.fkColumnName = fkColumnName;
        this.bodyKey = bodyKey;
    }

    public EntityDefinition getEntityDefinition() { return entityDefinition; }
    /** FK column in the child table that references the parent PK. */
    public String getFkColumnName() { return fkColumnName; }
    /** Key in the request body Map that holds the child payload (or list). */
    public String getBodyKey() { return bodyKey; }
}
