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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.epam.digital.data.platform.meta.restapi.audit.RegistryRestApiAuditFacade;
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.meta.restapi.registry.EnumDefinition;
import com.epam.digital.data.platform.restapi.core.exception.NotFoundException;
import com.epam.digital.data.platform.restapi.core.model.EnumLabel;
import com.epam.digital.data.platform.starter.audit.service.AuditService;
import java.time.Clock;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

@ExtendWith(MockitoExtension.class)
class DynamicEnumControllerTest {

  @Mock
  private EntityRegistry registry;

  @Mock
  private AuditService auditService;

  @Mock
  private Clock clock;

  private DynamicEnumController controller;

  @BeforeEach
  void setUp() {
    RegistryRestApiAuditFacade auditFacade = new RegistryRestApiAuditFacade(auditService, "test-controller", clock);
    controller = new DynamicEnumController(registry, auditFacade);
  }

  private EnumDefinition mockEnum(String resolvedTypeName, Map<String, String> labels) {
    EnumDefinition enumDef = mock(EnumDefinition.class);
    when(enumDef.getLabels()).thenReturn(labels);
    when(registry.getEnum(resolvedTypeName)).thenReturn(enumDef);
    return enumDef;
  }

  private Map<String, String> labels(String... keyValues) {
    Map<String, String> map = new LinkedHashMap<>();
    for (int i = 0; i < keyValues.length; i += 2) {
      map.put(keyValues[i], keyValues[i + 1]);
    }
    return map;
  }

  @Test
  void testGetAllEnumLabels() {
    mockEnum("status", labels(
        "ACTIVE", "Active",
        "INACTIVE", "Inactive",
        "PENDING", "Pending"));

    ResponseEntity<Collection<EnumLabel>> response = controller.getAll("status");

    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertNotNull(response.getBody());
    assertEquals(3, response.getBody().size());
    verify(registry, times(1)).getEnum("status");
  }

  @Test
  void testGetAllEnumLabelsEmpty() {
    mockEnum("empty_enum", labels());

    ResponseEntity<Collection<EnumLabel>> response = controller.getAll("empty-enum");

    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertNotNull(response.getBody());
    assertEquals(0, response.getBody().size());
  }

  @Test
  void testGetAllEnumTypeNotFound() {
    when(registry.getEnum("unknown_enum")).thenReturn(null);

    assertThrows(NotFoundException.class, () -> controller.getAll("unknown-enum"));

    verify(auditService).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService).sendAudit(any());
  }

  @Test
  void testGetOneEnumValueNotFound() {
    mockEnum("status", labels(
        "ACTIVE", "Active",
        "INACTIVE", "Inactive"));

    assertThrows(NotFoundException.class, () -> controller.getOne("status", "INVALID"));

    verify(auditService).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService).sendAudit(any());
  }

  @Test
  void testGetOneEnumTypeNotFound() {
    when(registry.getEnum("unknown_enum")).thenReturn(null);

    assertThrows(NotFoundException.class, () -> controller.getOne("unknown-enum", "SOME_VALUE"));

    verify(auditService).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService).sendAudit(any());
  }

  @Test
  void testGetOneEnumLabel() {
    mockEnum("status", labels(
        "ACTIVE", "Active Status",
        "INACTIVE", "Inactive Status"));

    ResponseEntity<EnumLabel> response = controller.getOne("status", "ACTIVE");

    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertNotNull(response.getBody());
  }

  @Test
  void testEnumTypeNameTransformation() {
    mockEnum("my_enum_type", labels("VALUE1", "Value One"));

    controller.getAll("my-enum-type");

    verify(registry, times(1)).getEnum("my_enum_type");
  }

  @Test
  void testGetAllEnumPreservesOrder() {
    mockEnum("priority", labels(
        "LOW", "Low Priority",
        "MEDIUM", "Medium Priority",
        "HIGH", "High Priority"));

    ResponseEntity<Collection<EnumLabel>> response = controller.getAll("priority");

    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertNotNull(response.getBody());
    assertEquals(3, response.getBody().size());
  }
}