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

public class SequenceMapping {

    private final String columnName;
    private final String sequenceName;
    private final String formatPattern;

    public SequenceMapping(String columnName, String sequenceName, String formatPattern) {
        this.columnName = columnName;
        this.sequenceName = sequenceName;
        this.formatPattern = formatPattern;
    }

    public String getColumnName() { return columnName; }
    public String getSequenceName() { return sequenceName; }
    public String getFormatPattern() { return formatPattern; }
}
