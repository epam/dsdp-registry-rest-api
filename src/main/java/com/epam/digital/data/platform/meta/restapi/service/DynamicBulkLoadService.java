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

package com.epam.digital.data.platform.meta.restapi.service;

import com.epam.digital.data.platform.meta.restapi.registry.ColumnDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityDefinition;
import com.epam.digital.data.platform.model.core.dto.EntityId;
import com.epam.digital.data.platform.model.core.dto.Request;
import tools.jackson.dataformat.csv.CsvMapper;
import tools.jackson.dataformat.csv.CsvSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component
public class DynamicBulkLoadService {

    private static final Logger log = LoggerFactory.getLogger(DynamicBulkLoadService.class);

    private final DynamicWriteService writeService;
    private final CsvMapper csvMapper;

    public DynamicBulkLoadService(DynamicWriteService writeService, CsvMapper csvMapper) {
        this.writeService = writeService;
        this.csvMapper = csvMapper;
    }

    @Transactional
    public List<EntityId> createList(EntityDefinition entity, List<Map<String, Object>> rows,
                                     Request<Map<String, Object>> request) {
        List<EntityId> ids = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            var rowRequest = copyRequest(request, row);
            ids.add(writeService.create(entity, row, rowRequest));
        }
        return ids;
    }

    @Transactional
    public List<EntityId> createFromCsv(EntityDefinition entity, InputStream csvInput,
                                        Request<Map<String, Object>> request) throws IOException {
        List<Map<String, Object>> rows = parseCsv(entity, csvInput);
        return createList(entity, rows, request);
    }

    /** Parses CSV and returns rows as Map<String, Object>, does NOT write to DB. */
    public List<Map<String, Object>> validateCsv(EntityDefinition entity,
                                                  InputStream csvInput) throws IOException {
        return parseCsv(entity, csvInput);
    }

    private List<Map<String, Object>> parseCsv(EntityDefinition entity, InputStream input) throws IOException {
        CsvSchema schema = buildCsvSchema(entity);
        var reader = csvMapper.readerFor(Map.class).with(schema);
        var iterator = reader.readValues(input);
        List<Map<String, Object>> rows = new ArrayList<>();
        while (iterator.hasNext()) {
            @SuppressWarnings("unchecked")
            Map<String, Object> raw = (Map<String, Object>) iterator.next();
            rows.add(raw);
        }
        log.debug("Parsed {} rows from CSV for entity '{}'", rows.size(), entity.tableName());
        return rows;
    }

    private CsvSchema buildCsvSchema(EntityDefinition entity) {
        CsvSchema.Builder builder = CsvSchema.builder().setUseHeader(true);
        for (ColumnDefinition col : entity.getColumns()) {
            if (col.getName().equals(entity.pkColumnName())) continue;
            builder.addColumn(col.getName());
        }
        return builder.build();
    }

    private Request<Map<String, Object>> copyRequest(Request<Map<String, Object>> src,
                                                      Map<String, Object> payload) {
        var req = new Request<Map<String, Object>>();
        req.setPayload(payload);
        req.setRequestContext(src.getRequestContext());
        req.setSecurityContext(src.getSecurityContext());
        return req;
    }
}
