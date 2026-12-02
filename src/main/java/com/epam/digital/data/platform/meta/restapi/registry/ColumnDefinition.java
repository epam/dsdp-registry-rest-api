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

public class ColumnDefinition {

    private final String name;
    private final String javaType;
    private final boolean nullable;
    private final boolean array;
    private final boolean file;
    private final String arrayElementType;

    public ColumnDefinition(String name, String javaType, boolean nullable,
                            boolean array, boolean file, String arrayElementType) {
        this.name = name;
        this.javaType = javaType;
        this.nullable = nullable;
        this.array = array;
        this.file = file;
        this.arrayElementType = arrayElementType;
    }

    public String getName() { return name; }
    public String getJavaType() { return javaType; }
    public boolean isNullable() { return nullable; }
    public boolean isArray() { return array; }
    public boolean isFile() { return file; }
    public String getArrayElementType() { return arrayElementType; }
}
