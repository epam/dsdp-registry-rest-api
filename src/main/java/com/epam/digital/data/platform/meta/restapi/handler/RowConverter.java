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

import org.jooq.JSON;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class RowConverter {

    private final JsonMapper objectMapper;

    public RowConverter(JsonMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public Map<String, Object> convertKeys(Map<String, Object> row) {
        Map<String, Object> result = new LinkedHashMap<>(row.size());
        row.forEach((key, val) -> {
            Object processed;
            if (val instanceof JSON json) {
                try {
                    processed = toCamelCaseKeys(objectMapper.readValue(json.data(), Object.class));
                } catch (Exception e) {
                    processed = json.data();
                }
            } else {
                processed = val;
            }
            result.put(snakeToCamel(key), processed);
        });
        return result;
    }

    @SuppressWarnings("unchecked")
    public Object toCamelCaseKeys(Object obj) {
        if (obj instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>(map.size());
            ((Map<String, Object>) map).forEach((k, v) -> result.put(snakeToCamel(k), toCamelCaseKeys(v)));
            return result;
        }
        if (obj instanceof List<?> list) {
            return list.stream().map(this::toCamelCaseKeys).toList();
        }
        return obj;
    }

    public static String snakeToCamel(String snake) {
        StringBuilder sb = new StringBuilder();
        boolean upper = false;
        for (char c : snake.toCharArray()) {
            if (c == '_') { upper = true; continue; }
            sb.append(upper ? Character.toUpperCase(c) : c);
            upper = false;
        }
        return sb.toString();
    }
}
