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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.epam.digital.data.platform.meta.restapi.audit.RegistryRestApiAuditFacade;
import com.epam.digital.data.platform.meta.restapi.registry.EntityDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.meta.restapi.registry.PartialUpdateDefinition;
import com.epam.digital.data.platform.meta.restapi.service.DynamicWriteService;
import com.epam.digital.data.platform.model.core.dto.RequestContext;
import com.epam.digital.data.platform.model.core.dto.SecurityContext;
import com.epam.digital.data.platform.restapi.core.exception.NotFoundException;
import com.epam.digital.data.platform.starter.audit.service.AuditService;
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

@ExtendWith(MockitoExtension.class)
class DynamicPartialUpdateControllerTest {

  @Mock
  private EntityRegistry registry;

  @Mock
  private DynamicWriteService writeService;

  @Mock
  private AuditService auditService;

  @Mock
  private Clock clock;

  private DynamicPartialUpdateController controller;

  private final RequestContext context = new RequestContext();
  private final SecurityContext securityContext = new SecurityContext();

  @BeforeEach
  void setUp() {
    RegistryRestApiAuditFacade auditFacade = new RegistryRestApiAuditFacade(auditService, "test-controller", clock);
    controller = new DynamicPartialUpdateController(registry, writeService, auditFacade);
  }

  private EntityDefinition mockPartialUpdate(String resolvedOperationName, List<String> updatableColumns) {
    EntityDefinition entityDef = mock(EntityDefinition.class);
    PartialUpdateDefinition partialUpdate = mock(PartialUpdateDefinition.class);
    when(partialUpdate.getEntityDefinition()).thenReturn(entityDef);
    when(partialUpdate.getUpdatableColumns()).thenReturn(updatableColumns);
    when(registry.getPartialUpdate(resolvedOperationName)).thenReturn(partialUpdate);
    return entityDef;
  }

  private Map<String, Object> body(Object... keyValues) {
    Map<String, Object> map = new HashMap<>();
    for (int i = 0; i < keyValues.length; i += 2) {
      map.put((String) keyValues[i], keyValues[i + 1]);
    }
    return map;
  }

  @Test
  void testPartialUpdateSuccess() {
    UUID testId = UUID.randomUUID();
    EntityDefinition entityDef = mockPartialUpdate("update_status",
        List.of("status", "description", "modified_date"));

    ResponseEntity<Void> response = controller.partialUpdate("update-status", testId,
        body("status", "ACTIVE", "description", "Updated description"), context, securityContext);

    assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode());
    verify(writeService, times(1)).update(eq(entityDef), eq(testId), any(), any());
  }

  @Test
  void testPartialUpdateFiltersColumns() {
    UUID testId = UUID.randomUUID();
    EntityDefinition entityDef = mockPartialUpdate("update_status", List.of("status", "description"));

    controller.partialUpdate("update-status", testId,
        body("status", "ACTIVE", "forbidden_field", "SHOULD_BE_REMOVED", "description", "Updated"),
        context, securityContext);

    verify(writeService, times(1)).update(
        eq(entityDef),
        eq(testId),
        argThat(map -> !map.containsKey("forbidden_field")
            && map.containsKey("status")
            && map.containsKey("description")),
        any());
  }

  @Test
  void testPartialUpdateOperationNotFound() {
    UUID testId = UUID.randomUUID();
    when(registry.getPartialUpdate("unknown_operation")).thenReturn(null);

    assertThrows(NotFoundException.class, () ->
        controller.partialUpdate("unknown-operation", testId, body(), context, securityContext));

    verify(auditService).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService).sendAudit(any());
  }

  @Test
  void testPartialUpdateNameTransformation() {
    UUID testId = UUID.randomUUID();
    mockPartialUpdate("update_some_operation", List.of("status"));

    controller.partialUpdate("update-some-operation", testId, body(), context, securityContext);

    verify(registry, times(1)).getPartialUpdate("update_some_operation");
  }

  @Test
  void testPartialUpdateWithEmptyBody() {
    UUID testId = UUID.randomUUID();
    EntityDefinition entityDef = mockPartialUpdate("update_status", List.of("status", "description"));

    controller.partialUpdate("update-status", testId, body(), context, securityContext);

    verify(writeService, times(1)).update(
        eq(entityDef),
        eq(testId),
        argThat(Map::isEmpty),
        any());
  }

  @Test
  void testPartialUpdatePreservesAllowedColumns() {
    UUID testId = UUID.randomUUID();
    EntityDefinition entityDef = mockPartialUpdate("update_status",
        List.of("status", "priority", "description"));

    controller.partialUpdate("update-status", testId,
        body("status", "ACTIVE", "priority", "HIGH", "description", "New description"),
        context, securityContext);

    verify(writeService, times(1)).update(
        eq(entityDef),
        eq(testId),
        argThat(map -> map.size() == 3
            && map.containsKey("status")
            && map.containsKey("priority")
            && map.containsKey("description")),
        any());
  }
}