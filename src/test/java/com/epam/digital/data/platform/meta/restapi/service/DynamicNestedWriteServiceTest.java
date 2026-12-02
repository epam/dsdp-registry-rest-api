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

import com.epam.digital.data.platform.meta.restapi.registry.EntityDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.NestedChild;
import com.epam.digital.data.platform.meta.restapi.registry.NestedDefinition;
import com.epam.digital.data.platform.model.core.dto.EntityId;
import com.epam.digital.data.platform.model.core.dto.Request;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DynamicNestedWriteServiceTest {

  @Mock
  private DynamicWriteService writeService;

  private DynamicNestedWriteService nestedWriteService;

  private final Request<Map<String, Object>> request = new Request<>();

  @BeforeEach
  void setUp() {
    nestedWriteService = new DynamicNestedWriteService(writeService);
  }

  private Map<String, Object> map(Object... keyValues) {
    Map<String, Object> map = new HashMap<>();
    for (int i = 0; i < keyValues.length; i += 2) {
      map.put((String) keyValues[i], keyValues[i + 1]);
    }
    return map;
  }

  @Test
  void testUpsertParentOnlyReturnsParentId() {
    EntityDefinition parentEntity = mock(EntityDefinition.class);
    NestedDefinition def = mock(NestedDefinition.class);
    when(def.getParentBodyKey()).thenReturn("parent");
    when(def.getParentEntity()).thenReturn(parentEntity);
    when(def.getChildren()).thenReturn(List.of());

    UUID parentId = UUID.randomUUID();
    Map<String, Object> body = map("parent", map("name", "Parent"));
    when(writeService.upsert(eq(parentEntity), any(), any())).thenReturn(new EntityId(parentId));

    EntityId result = nestedWriteService.upsert(def, body, request);

    assertEquals(parentId, result.getId());
    verify(writeService, times(1)).upsert(eq(parentEntity), any(), any());
  }

  @Test
  void testUpsertWithChildrenReturnsLastChildId() {
    EntityDefinition parentEntity = mock(EntityDefinition.class);
    EntityDefinition childEntity = mock(EntityDefinition.class);

    NestedChild child = mock(NestedChild.class);
    when(child.getBodyKey()).thenReturn("items");
    when(child.getFkColumnName()).thenReturn("parent_id");
    when(child.getEntityDefinition()).thenReturn(childEntity);

    NestedDefinition def = mock(NestedDefinition.class);
    when(def.getParentBodyKey()).thenReturn("parent");
    when(def.getParentEntity()).thenReturn(parentEntity);
    when(def.getChildren()).thenReturn(List.of(child));

    UUID parentId = UUID.randomUUID();
    UUID childId1 = UUID.randomUUID();
    UUID childId2 = UUID.randomUUID();

    Map<String, Object> body = new HashMap<>();
    body.put("parent", map("name", "Parent"));
    body.put("items", List.of(map("title", "A"), map("title", "B")));

    when(writeService.upsert(eq(parentEntity), any(), any())).thenReturn(new EntityId(parentId));
    when(writeService.upsert(eq(childEntity), any(), any()))
        .thenReturn(new EntityId(childId1))
        .thenReturn(new EntityId(childId2));

    EntityId result = nestedWriteService.upsert(def, body, request);

    assertEquals(childId2, result.getId());
    verify(writeService, times(1)).upsert(eq(parentEntity), any(), any());
    verify(writeService, times(2)).upsert(eq(childEntity), any(), any());
  }

  @Test
  void testUpsertChildGetsForeignKeyFromParent() {
    EntityDefinition parentEntity = mock(EntityDefinition.class);
    EntityDefinition childEntity = mock(EntityDefinition.class);

    NestedChild child = mock(NestedChild.class);
    when(child.getBodyKey()).thenReturn("items");
    when(child.getFkColumnName()).thenReturn("parent_id");
    when(child.getEntityDefinition()).thenReturn(childEntity);

    NestedDefinition def = mock(NestedDefinition.class);
    when(def.getParentBodyKey()).thenReturn("parent");
    when(def.getParentEntity()).thenReturn(parentEntity);
    when(def.getChildren()).thenReturn(List.of(child));

    UUID parentId = UUID.randomUUID();
    Map<String, Object> body = new HashMap<>();
    body.put("parent", map("name", "Parent"));
    body.put("items", List.of(map("title", "A")));

    when(writeService.upsert(eq(parentEntity), any(), any())).thenReturn(new EntityId(parentId));
    when(writeService.upsert(eq(childEntity), any(), any()))
        .thenReturn(new EntityId(UUID.randomUUID()));

    nestedWriteService.upsert(def, body, request);

    verify(writeService, times(1)).upsert(
        eq(childEntity),
        org.mockito.ArgumentMatchers.argThat(
            payload -> parentId.toString().equals(payload.get("parent_id"))),
        any());
  }

  @Test
  void testUpsertSingleChildObjectInsteadOfList() {
    EntityDefinition parentEntity = mock(EntityDefinition.class);
    EntityDefinition childEntity = mock(EntityDefinition.class);

    NestedChild child = mock(NestedChild.class);
    when(child.getBodyKey()).thenReturn("item");
    when(child.getFkColumnName()).thenReturn("parent_id");
    when(child.getEntityDefinition()).thenReturn(childEntity);

    NestedDefinition def = mock(NestedDefinition.class);
    when(def.getParentBodyKey()).thenReturn("parent");
    when(def.getParentEntity()).thenReturn(parentEntity);
    when(def.getChildren()).thenReturn(List.of(child));

    Map<String, Object> body = new HashMap<>();
    body.put("parent", map("name", "Parent"));
    body.put("item", map("title", "Single"));

    UUID childId = UUID.randomUUID();
    when(writeService.upsert(eq(parentEntity), any(), any()))
        .thenReturn(new EntityId(UUID.randomUUID()));
    when(writeService.upsert(eq(childEntity), any(), any())).thenReturn(new EntityId(childId));

    EntityId result = nestedWriteService.upsert(def, body, request);

    assertEquals(childId, result.getId());
    verify(writeService, times(1)).upsert(eq(childEntity), any(), any());
  }
}