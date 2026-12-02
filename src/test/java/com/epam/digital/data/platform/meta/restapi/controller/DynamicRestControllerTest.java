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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.epam.digital.data.platform.meta.restapi.audit.RegistryRestApiAuditFacade;
import com.epam.digital.data.platform.meta.restapi.handler.DynamicQueryHandler;
import com.epam.digital.data.platform.meta.restapi.handler.RowConverter;
import com.epam.digital.data.platform.meta.restapi.registry.EntityDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.meta.restapi.service.DynamicReadService;
import com.epam.digital.data.platform.meta.restapi.service.DynamicWriteService;
import com.epam.digital.data.platform.model.core.dto.EntityId;
import com.epam.digital.data.platform.model.core.dto.RequestContext;
import com.epam.digital.data.platform.model.core.dto.SecurityContext;
import com.epam.digital.data.platform.restapi.core.exception.NotFoundException;
import com.epam.digital.data.platform.restapi.core.service.JwtInfoProvider;
import com.epam.digital.data.platform.starter.audit.service.AuditService;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.mockito.MockedConstruction;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

@ExtendWith(MockitoExtension.class)
class DynamicRestControllerTest {

  @Mock
  private EntityRegistry registry;

  @Mock
  private DynamicWriteService writeService;

  @Mock
  private JwtInfoProvider jwtInfoProvider;

  @Mock
  private DSLContext dslContext;

  @Mock
  private AuditService auditService;

  @Mock
  private Clock clock;

  @Mock
  private RowConverter rowConverter;

  private DynamicRestController controller;

  private final RequestContext context = new RequestContext();
  private final SecurityContext securityContext = new SecurityContext();

  @BeforeEach
  void setUp() {
    RegistryRestApiAuditFacade auditFacade = new RegistryRestApiAuditFacade(auditService, "test-controller", clock);
    controller = new DynamicRestController(registry, writeService, jwtInfoProvider, dslContext, auditFacade, rowConverter);
  }

  private EntityDefinition mockEntity(String resolvedTableName) {
    EntityDefinition entity = mock(EntityDefinition.class);
    when(registry.getEntity(resolvedTableName)).thenReturn(entity);
    return entity;
  }

  private Map<String, Object> body(Object... keyValues) {
    Map<String, Object> map = new HashMap<>();
    for (int i = 0; i < keyValues.length; i += 2) {
      map.put((String) keyValues[i], keyValues[i + 1]);
    }
    return map;
  }

  @Test
  void testGetByIdSuccess() {
    UUID testId = UUID.randomUUID();
    mockEntity("test_entity");
    Map<String, Object> expectedResult = body("id", testId.toString(), "name", "Test");

    try (MockedConstruction<DynamicQueryHandler> ignoredHandler =
             mockConstruction(DynamicQueryHandler.class);
         MockedConstruction<DynamicReadService> readServiceMock =
             mockConstruction(DynamicReadService.class,
                 (mock, ctx) -> when(mock.request(any())).thenReturn(expectedResult))) {

      ResponseEntity<Map<String, Object>> response =
          controller.getById("test-entity", testId, context, securityContext);

      assertEquals(HttpStatus.OK, response.getStatusCode());
      assertEquals(expectedResult, response.getBody());
    }
  }

  @Test
  void testGetByIdEntityNotFound() {
    UUID testId = UUID.randomUUID();
    when(registry.getEntity("unknown_entity")).thenReturn(null);

    assertThrows(NotFoundException.class, () ->
        controller.getById("unknown-entity", testId, context, securityContext));

    verify(auditService).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService).sendAudit(any());
  }

  @Test
  void testCreateSuccess() {
    EntityDefinition entity = mockEntity("test_entity");
    Map<String, Object> requestBody = body("name", "New Entity");
    UUID newId = UUID.randomUUID();
    when(writeService.create(eq(entity), eq(requestBody), any())).thenReturn(new EntityId(newId));

    ResponseEntity<EntityId> response =
        controller.create("test-entity", requestBody, context, securityContext);

    assertEquals(HttpStatus.CREATED, response.getStatusCode());
    assertNotNull(response.getBody());
    assertEquals(newId, response.getBody().getId());
    verify(writeService, times(1)).create(eq(entity), eq(requestBody), any());
  }

  @Test
  void testCreateEntityNotFound() {
    when(registry.getEntity("unknown_entity")).thenReturn(null);

    assertThrows(NotFoundException.class, () ->
        controller.create("unknown-entity", body(), context, securityContext));

    verify(auditService).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService).sendAudit(any());
  }

  @Test
  void testUpdateSuccess() {
    UUID testId = UUID.randomUUID();
    EntityDefinition entity = mockEntity("test_entity");
    Map<String, Object> requestBody = body("name", "Updated");

    ResponseEntity<Void> response =
        controller.update("test-entity", testId, requestBody, context, securityContext);

    assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode());
    verify(writeService, times(1)).update(eq(entity), eq(testId), eq(requestBody), any());
  }

  @Test
  void testDeleteSuccess() {
    UUID testId = UUID.randomUUID();
    EntityDefinition entity = mockEntity("test_entity");

    ResponseEntity<Void> response =
        controller.delete("test-entity", testId, context, securityContext);

    assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode());
    verify(writeService, times(1)).delete(eq(entity), eq(testId), any());
  }

  @Test
  void testEntityNameTransformation() {
    EntityDefinition entity = mockEntity("test_entity_name");
    Map<String, Object> requestBody = body();
    when(writeService.create(eq(entity), eq(requestBody), any()))
        .thenReturn(new EntityId(UUID.randomUUID()));

    controller.create("test-entity-name", requestBody, context, securityContext);

    verify(registry, times(1)).getEntity("test_entity_name");
  }

  @Test
  void createShouldDocumentCreatedResponse() throws NoSuchMethodException {
    var method = DynamicRestController.class.getMethod("create", String.class, Map.class,
        RequestContext.class, SecurityContext.class);

    assertEquals(HttpStatus.CREATED, method.getAnnotation(ResponseStatus.class).value());
    assertEquals("201", method.getAnnotation(ApiResponse.class).responseCode());
  }

  @Test
  void updateAndDeleteShouldDocumentNoContentResponse() throws NoSuchMethodException {
    var update = DynamicRestController.class.getMethod("update", String.class, UUID.class,
        Map.class, RequestContext.class, SecurityContext.class);
    var delete = DynamicRestController.class.getMethod("delete", String.class, UUID.class,
        RequestContext.class, SecurityContext.class);

    for (var method : java.util.List.of(update, delete)) {
      assertEquals(HttpStatus.NO_CONTENT, method.getAnnotation(ResponseStatus.class).value());
      assertEquals("204", method.getAnnotation(ApiResponse.class).responseCode());
    }
  }
}
