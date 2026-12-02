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

package com.epam.digital.data.platform.meta.restapi.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.epam.digital.data.platform.meta.restapi.audit.RegistryRestApiAuditFacade;
import com.epam.digital.data.platform.meta.restapi.registry.EntityDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.meta.restapi.service.DynamicBulkLoadService;
import com.epam.digital.data.platform.model.core.dto.EntityId;
import com.epam.digital.data.platform.model.core.dto.RequestContext;
import com.epam.digital.data.platform.model.core.dto.SecurityContext;
import com.epam.digital.data.platform.restapi.core.exception.NotFoundException;
import com.epam.digital.data.platform.starter.audit.service.AuditService;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;

@ExtendWith(MockitoExtension.class)
class DynamicBulkLoadControllerTest {

  @Mock
  private EntityRegistry registry;

  @Mock
  private DynamicBulkLoadService bulkLoadService;

  @Mock
  private AuditService auditService;

  @Mock
  private Clock clock;

  private DynamicBulkLoadController controller;

  private final RequestContext context = new RequestContext();
  private final SecurityContext securityContext = new SecurityContext();

  @BeforeEach
  void setUp() {
    RegistryRestApiAuditFacade auditFacade = new RegistryRestApiAuditFacade(auditService, "test-controller", clock);
    controller = new DynamicBulkLoadController(registry, bulkLoadService, auditFacade);
  }

  private EntityDefinition mockBulkEnabledEntity(String resolvedTableName) {
    EntityDefinition entity = mock(EntityDefinition.class);
    when(entity.isBulkLoadEnabled()).thenReturn(true);
    when(registry.getEntity(resolvedTableName)).thenReturn(entity);
    return entity;
  }

  private MultipartFile mockFile() throws IOException {
    MultipartFile file = mock(MultipartFile.class);
    InputStream stream = new ByteArrayInputStream("col1,col2\n1,2".getBytes());
    when(file.getInputStream()).thenReturn(stream);
    return file;
  }

  @Test
  void testCreateListSuccess() {
    EntityDefinition entity = mockBulkEnabledEntity("test_entity");
    List<EntityId> created = List.of(new EntityId(UUID.randomUUID()));
    when(bulkLoadService.createList(eq(entity), any(), any())).thenReturn(created);

    Map<String, Object> body = new HashMap<>();
    body.put("entities", List.of(Map.of("name", "A"), Map.of("name", "B")));

    ResponseEntity<List<EntityId>> response =
        controller.createList("test-entity", body, context, securityContext);

    assertEquals(HttpStatus.CREATED, response.getStatusCode());
    assertSame(created, response.getBody());
    verify(bulkLoadService, times(1)).createList(eq(entity), any(), any());
  }

  @Test
  void testCreateListEntityNotFound() {
    when(registry.getEntity("unknown_entity")).thenReturn(null);

    assertThrows(NotFoundException.class, () ->
        controller.createList("unknown-entity", new HashMap<>(), context, securityContext));

    verify(auditService).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService).sendAudit(any());
  }

  @Test
  void testCreateListBulkLoadNotEnabled() {
    EntityDefinition entity = mock(EntityDefinition.class);
    when(entity.isBulkLoadEnabled()).thenReturn(false);
    when(registry.getEntity("test_entity")).thenReturn(entity);

    assertThrows(NotFoundException.class, () ->
        controller.createList("test-entity", new HashMap<>(), context, securityContext));

    verify(auditService).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService).sendAudit(any());
  }

  @Test
  void testCreateFromCsvSuccess() throws IOException {
    EntityDefinition entity = mockBulkEnabledEntity("test_entity");
    MultipartFile file = mockFile();
    List<EntityId> created = List.of(new EntityId(UUID.randomUUID()));
    when(bulkLoadService.createFromCsv(eq(entity), any(), any())).thenReturn(created);

    ResponseEntity<List<EntityId>> response =
        controller.createFromCsv("test-entity", file, context, securityContext);

    assertEquals(HttpStatus.CREATED, response.getStatusCode());
    assertSame(created, response.getBody());
    verify(bulkLoadService, times(1)).createFromCsv(eq(entity), any(), any());
  }

  @Test
  void testCreateFromCsvEntityNotFound() {
    when(registry.getEntity("unknown_entity")).thenReturn(null);
    MultipartFile file = mock(MultipartFile.class);

    assertThrows(NotFoundException.class, () ->
        controller.createFromCsv("unknown-entity", file, context, securityContext));

    verify(auditService).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService).sendAudit(any());
  }

  @Test
  void testValidateCsvSuccess() throws IOException {
    EntityDefinition entity = mockBulkEnabledEntity("test_entity");
    MultipartFile file = mockFile();
    List<Map<String, Object>> result = List.of(Map.of("row", 1, "valid", true));
    when(bulkLoadService.validateCsv(eq(entity), any())).thenReturn(result);

    ResponseEntity<List<Map<String, Object>>> response =
        controller.validateCsv("test-entity", file, context, securityContext);

    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertSame(result, response.getBody());
    verify(bulkLoadService, times(1)).validateCsv(eq(entity), any());
  }

  @Test
  void testValidateCsvEntityNotFound() {
    when(registry.getEntity("unknown_entity")).thenReturn(null);
    MultipartFile file = mock(MultipartFile.class);

    assertThrows(NotFoundException.class, () ->
        controller.validateCsv("unknown-entity", file, context, securityContext));

    verify(auditService).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService).sendAudit(any());
  }

  @Test
  void testValidateCsvV2Success() throws IOException {
    EntityDefinition entity = mock(EntityDefinition.class);
    when(entity.isAsyncLoadEnabled()).thenReturn(true);
    when(registry.getEntity("test_entity")).thenReturn(entity);
    MultipartFile file = mockFile();
    List<Map<String, Object>> result = List.of(Map.of("row", 1, "valid", true));
    when(bulkLoadService.validateCsv(eq(entity), any())).thenReturn(result);

    ResponseEntity<List<Map<String, Object>>> response =
        controller.validateCsvV2("test-entity", file, context, securityContext);

    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertSame(result, response.getBody());
    verify(bulkLoadService, times(1)).validateCsv(eq(entity), any());
  }

  @Test
  void testValidateCsvV2EntityNotFound() {
    when(registry.getEntity("unknown_entity")).thenReturn(null);
    MultipartFile file = mock(MultipartFile.class);

    assertThrows(NotFoundException.class, () ->
        controller.validateCsvV2("unknown-entity", file, context, securityContext));

    verify(auditService).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService).sendAudit(any());
  }

  @Test
  void testValidateCsvV2AsyncNotEnabled() {
    EntityDefinition entity = mock(EntityDefinition.class);
    when(entity.isAsyncLoadEnabled()).thenReturn(false);
    when(registry.getEntity("test_entity")).thenReturn(entity);
    MultipartFile file = mock(MultipartFile.class);

    assertThrows(NotFoundException.class, () ->
        controller.validateCsvV2("test-entity", file, context, securityContext));

    verify(auditService).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService).sendAudit(any());
  }

  @Test
  void testEntityNameTransformation() {
    EntityDefinition entity = mockBulkEnabledEntity("test_entity_name");
    when(bulkLoadService.createList(eq(entity), any(), any())).thenReturn(List.of());

    controller.createList("test-entity-name", new HashMap<>(), context, securityContext);

    verify(registry, times(1)).getEntity("test_entity_name");
  }
}