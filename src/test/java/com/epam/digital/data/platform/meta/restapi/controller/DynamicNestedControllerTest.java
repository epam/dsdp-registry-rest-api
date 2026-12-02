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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.epam.digital.data.platform.meta.restapi.audit.RegistryRestApiAuditFacade;
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.meta.restapi.registry.NestedDefinition;
import com.epam.digital.data.platform.meta.restapi.service.DynamicNestedWriteService;
import com.epam.digital.data.platform.model.core.dto.EntityId;
import com.epam.digital.data.platform.model.core.dto.RequestContext;
import com.epam.digital.data.platform.model.core.dto.SecurityContext;
import com.epam.digital.data.platform.restapi.core.exception.NotFoundException;
import com.epam.digital.data.platform.starter.audit.service.AuditService;
import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

@ExtendWith(MockitoExtension.class)
class DynamicNestedControllerTest {

  @Mock
  private EntityRegistry registry;

  @Mock
  private DynamicNestedWriteService nestedWriteService;

  @Mock
  private AuditService auditService;

  @Mock
  private Clock clock;

  private DynamicNestedController controller;

  private final RequestContext context = new RequestContext();
  private final SecurityContext securityContext = new SecurityContext();

  @BeforeEach
  void setUp() {
    RegistryRestApiAuditFacade auditFacade = new RegistryRestApiAuditFacade(auditService, "test-controller", clock);
    controller = new DynamicNestedController(registry, nestedWriteService, auditFacade);
  }

  private NestedDefinition mockNestedOperation(String resolvedOperationName) {
    NestedDefinition def = mock(NestedDefinition.class);
    when(registry.getNestedOperation(resolvedOperationName)).thenReturn(def);
    return def;
  }

  private Map<String, Object> body(Object... keyValues) {
    Map<String, Object> map = new HashMap<>();
    for (int i = 0; i < keyValues.length; i += 2) {
      map.put((String) keyValues[i], keyValues[i + 1]);
    }
    return map;
  }

  @Test
  void testUpsertNestedSuccess() {
    NestedDefinition def = mockNestedOperation("upsert_order");
    Map<String, Object> requestBody = body("name", "Order 1", "amount", 100);
    EntityId resultId = new EntityId(UUID.randomUUID());
    when(nestedWriteService.upsert(eq(def), eq(requestBody), any())).thenReturn(resultId);

    ResponseEntity<EntityId> response =
        controller.upsertNested("upsert-order", requestBody, context, securityContext);

    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertNotNull(response.getBody());
    assertSame(resultId, response.getBody());
    verify(nestedWriteService, times(1)).upsert(eq(def), eq(requestBody), any());
  }

  @Test
  void testUpsertNestedOperationNotFound() {
    when(registry.getNestedOperation("unknown_operation")).thenReturn(null);

    assertThrows(NotFoundException.class, () ->
        controller.upsertNested("unknown-operation", new HashMap<>(), context, securityContext));

    verify(auditService).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService).sendAudit(any());
  }

  @Test
  void testUpsertNestedWithEmptyBody() {
    NestedDefinition def = mockNestedOperation("upsert_order");
    Map<String, Object> requestBody = body();
    EntityId resultId = new EntityId(UUID.randomUUID());
    when(nestedWriteService.upsert(eq(def), eq(requestBody), any())).thenReturn(resultId);

    ResponseEntity<EntityId> response =
        controller.upsertNested("upsert-order", requestBody, context, securityContext);

    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertSame(resultId, response.getBody());
    verify(nestedWriteService, times(1)).upsert(eq(def), eq(requestBody), any());
  }

  @Test
  void testUpsertNestedOperationNameTransformation() {
    NestedDefinition def = mockNestedOperation("upsert_some_nested_operation");
    when(nestedWriteService.upsert(eq(def), any(), any()))
        .thenReturn(new EntityId(UUID.randomUUID()));

    controller.upsertNested("upsert-some-nested-operation", new HashMap<>(), context, securityContext);

    verify(registry, times(1)).getNestedOperation("upsert_some_nested_operation");
  }
}