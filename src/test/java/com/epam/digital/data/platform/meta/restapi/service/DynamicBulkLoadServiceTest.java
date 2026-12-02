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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.epam.digital.data.platform.meta.restapi.registry.ColumnDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityDefinition;
import com.epam.digital.data.platform.model.core.dto.EntityId;
import com.epam.digital.data.platform.model.core.dto.Request;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.dataformat.csv.CsvMapper;

@ExtendWith(MockitoExtension.class)
class DynamicBulkLoadServiceTest {

  @Mock
  private DynamicWriteService writeService;

  private DynamicBulkLoadService bulkLoadService;

  private final Request<Map<String, Object>> request = new Request<>();

  @BeforeEach
  void setUp() {
    bulkLoadService = new DynamicBulkLoadService(writeService, CsvMapper.builder().build());
  }

  private EntityDefinition mockEntityWithColumns(String pkColumn, String... columnNames) {
    List<ColumnDefinition> columns = Arrays.stream(columnNames)
        .map(this::mockColumn)
        .toList();
    EntityDefinition entity = mock(EntityDefinition.class);
    when(entity.pkColumnName()).thenReturn(pkColumn);
    when(entity.getColumns()).thenReturn(columns);
    return entity;
  }

  private ColumnDefinition mockColumn(String name) {
    ColumnDefinition col = mock(ColumnDefinition.class);
    when(col.getName()).thenReturn(name);
    return col;
  }

  private InputStream csv(String content) {
    return new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8));
  }

  @Test
  void testCreateListSuccess() {
    EntityDefinition entity = mock(EntityDefinition.class);
    List<Map<String, Object>> rows = List.of(
        Map.of("name", "A"),
        Map.of("name", "B"));
    when(writeService.create(eq(entity), any(), any()))
        .thenReturn(new EntityId(UUID.randomUUID()))
        .thenReturn(new EntityId(UUID.randomUUID()));

    List<EntityId> result = bulkLoadService.createList(entity, rows, request);

    assertEquals(2, result.size());
    verify(writeService, times(2)).create(eq(entity), any(), any());
  }

  @Test
  void testCreateListEmpty() {
    EntityDefinition entity = mock(EntityDefinition.class);

    List<EntityId> result = bulkLoadService.createList(entity, List.of(), request);

    assertEquals(0, result.size());
    verify(writeService, times(0)).create(any(), any(), any());
  }

  @Test
  void testValidateCsvParsesRows() throws IOException {
    EntityDefinition entity = mockEntityWithColumns("id", "id", "first_name", "last_name");

    List<Map<String, Object>> result = bulkLoadService.validateCsv(entity,
        csv("first_name,last_name\nJohn,Doe\nJane,Smith"));

    assertEquals(2, result.size());
    assertEquals("John", result.get(0).get("first_name"));
    assertEquals("Doe", result.get(0).get("last_name"));
    assertEquals("Jane", result.get(1).get("first_name"));
    verify(writeService, times(0)).create(any(), any(), any());
  }

  @Test
  void testValidateCsvEmpty() throws IOException {
    EntityDefinition entity = mockEntityWithColumns("id", "id", "first_name");

    List<Map<String, Object>> result = bulkLoadService.validateCsv(entity, csv("first_name\n"));

    assertEquals(0, result.size());
  }

  @Test
  void testCreateFromCsvParsesAndCreates() throws IOException {
    EntityDefinition entity = mockEntityWithColumns("id", "id", "first_name", "last_name");
    when(writeService.create(eq(entity), any(), any()))
        .thenReturn(new EntityId(UUID.randomUUID()))
        .thenReturn(new EntityId(UUID.randomUUID()));

    List<EntityId> result = bulkLoadService.createFromCsv(entity,
        csv("first_name,last_name\nJohn,Doe\nJane,Smith"), request);

    assertEquals(2, result.size());
    verify(writeService, times(2)).create(eq(entity), any(), any());
  }
}