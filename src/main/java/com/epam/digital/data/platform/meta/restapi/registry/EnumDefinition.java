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

import java.util.Map;

public class EnumDefinition {

    private final String typeName;
    private final Map<String, String> labels;

    public EnumDefinition(String typeName, Map<String, String> labels) {
        this.typeName = typeName;
        this.labels = labels;
    }

    public String getTypeName() { return typeName; }

    /** Returns value → label map. */
    public Map<String, String> getLabels() { return labels; }

    public String getEndpoint() {
        return typeName.replace('_', '-');
    }
}
