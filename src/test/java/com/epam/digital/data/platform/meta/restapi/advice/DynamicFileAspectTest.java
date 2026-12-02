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

package com.epam.digital.data.platform.meta.restapi.advice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.epam.digital.data.platform.meta.restapi.audit.RegistryRestApiAuditFacade;
import com.epam.digital.data.platform.meta.restapi.controller.DynamicNestedController;
import com.epam.digital.data.platform.meta.restapi.controller.DynamicPartialUpdateController;
import com.epam.digital.data.platform.meta.restapi.controller.DynamicRestController;
import com.epam.digital.data.platform.meta.restapi.controller.DynamicSearchController;
import com.epam.digital.data.platform.meta.restapi.handler.DynamicQueryHandler;
import com.epam.digital.data.platform.meta.restapi.handler.DynamicSearchHandler;
import com.epam.digital.data.platform.meta.restapi.handler.RowConverter;
import com.epam.digital.data.platform.meta.restapi.registry.ColumnDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.meta.restapi.registry.NestedChild;
import com.epam.digital.data.platform.meta.restapi.registry.NestedDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.PartialUpdateDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.SearchConditionDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.SearchConditionDefinition.PaginationType;
import com.epam.digital.data.platform.meta.restapi.service.DynamicNestedWriteService;
import com.epam.digital.data.platform.meta.restapi.service.DynamicReadService;
import com.epam.digital.data.platform.meta.restapi.service.DynamicSearchService;
import com.epam.digital.data.platform.meta.restapi.service.DynamicWriteService;
import com.epam.digital.data.platform.model.core.dto.File;
import com.epam.digital.data.platform.model.core.dto.RequestContext;
import com.epam.digital.data.platform.model.core.dto.SecurityContext;
import com.epam.digital.data.platform.model.core.search.SearchConditionPage;
import com.epam.digital.data.platform.restapi.core.config.FileProcessing;
import com.epam.digital.data.platform.restapi.core.service.FileService;
import com.epam.digital.data.platform.restapi.core.service.JwtInfoProvider;
import com.epam.digital.data.platform.starter.audit.service.AuditService;
import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;

// Shared @BeforeEach stubs (e.g. instanceId) are not used by every test (e.g. "disabled" tests),
// so lenient strictness avoids UnnecessaryStubbingException without losing the shared setup.
@MockitoSettings(strictness = Strictness.LENIENT)
@ExtendWith(MockitoExtension.class)
class DynamicFileAspectTest {

  private static final String INSTANCE_ID = "process-instance-123";
  private static final String FILE_ID = "ceph-file-uuid-456";
  private static final String CHECKSUM = "sha256checksum";

  // Aspect dependencies
  @Mock EntityRegistry registry;
  @Mock FileService fileService;
  @Mock FileProcessing fileProcessing;

  // Shared controller dependencies
  @Mock DynamicWriteService writeService;
  @Mock RowConverter rowConverter;
  @Mock DynamicNestedWriteService nestedWriteService;
  @Mock JwtInfoProvider jwtInfoProvider;
  @Mock DSLContext dslContext;
  @Mock AuditService auditService;
  @Mock Clock clock;

  private DynamicFileAspect aspect;
  private RequestContext context;
  private final SecurityContext securityContext = new SecurityContext();

  @BeforeEach
  void setUp() {
    aspect = new DynamicFileAspect(registry, fileService, fileProcessing);
    when(fileProcessing.isEnabled()).thenReturn(true);
    context = mock(RequestContext.class);
    when(context.getRootBusinessProcessInstanceId()).thenReturn(INSTANCE_ID);
  }

  /** Wraps a target object in a Spring AOP proxy with DynamicFileAspect applied. */
  @SuppressWarnings("unchecked")
  private <T> T proxy(T target) {
    var factory = new AspectJProxyFactory(target);
    factory.addAspect(aspect);
    return factory.getProxy();
  }

  private RegistryRestApiAuditFacade audit() {
    return new RegistryRestApiAuditFacade(auditService, "test", clock);
  }

  /** Creates an EntityDefinition mock with one file column, wired to the registry. */
  private EntityDefinition entityWithFileCol(String tableName, String snakeColName) {
    var col = new ColumnDefinition(snakeColName, "File", true, false, true, null);
    var def = mock(EntityDefinition.class);
    when(def.getFileColumns()).thenReturn(List.of(col));
    when(registry.getEntity(tableName)).thenReturn(def);
    return def;
  }

  /** Request body with a single file column value (camelCase key, Map value from JSON). */
  private Map<String, Object> bodyWithFile(String camelKey) {
    Map<String, Object> body = new HashMap<>();
    body.put(camelKey, Map.of("id", FILE_ID, "checksum", CHECKSUM));
    return body;
  }

  /** Response row with a single file column value (camelCase key, File object from jOOQ). */
  private Map<String, Object> rowWithFile(String camelKey) {
    var file = new File();
    file.setId(FILE_ID);
    file.setChecksum(CHECKSUM);
    Map<String, Object> row = new HashMap<>();
    row.put(camelKey, file);
    return row;
  }

  // =========================================================================
  // DynamicRestController — writes (create/update)
  // =========================================================================

  @Nested
  class CreateTests {

    private DynamicRestController proxiedController;

    @BeforeEach
    void setUp() {
      proxiedController = proxy(new DynamicRestController(
          registry, writeService, jwtInfoProvider, dslContext, audit(), rowConverter));
    }

    @Test
    void storeFileWhenCreateIsCalled() {
      entityWithFileCol("test_entity", "file_field");

      // camelCase key "fileField" must resolve to snake_case column "file_field"
      proxiedController.create("test-entity", bodyWithFile("fileField"), context, securityContext);

      var captor = ArgumentCaptor.forClass(File.class);
      verify(fileService).store(eq(INSTANCE_ID), captor.capture());
      assertEquals(FILE_ID, captor.getValue().getId());
      assertEquals(CHECKSUM, captor.getValue().getChecksum());
    }

    @Test
    void skipStoreWhenFileProcessingDisabled() {
      when(fileProcessing.isEnabled()).thenReturn(false);
      // aspect exits before reading file columns — only stub the registry lookup used by controller
      when(registry.getEntity("test_entity")).thenReturn(mock(EntityDefinition.class));

      proxiedController.create("test-entity", bodyWithFile("fileField"), context, securityContext);

      verify(fileService, never()).store(any(), any());
    }

    @Test
    void skipStoreWhenInstanceIdIsNull() {
      when(context.getRootBusinessProcessInstanceId()).thenReturn(null);
      // aspect exits after null instanceId check, before reading file columns
      when(registry.getEntity("test_entity")).thenReturn(mock(EntityDefinition.class));

      proxiedController.create("test-entity", bodyWithFile("fileField"), context, securityContext);

      verify(fileService, never()).store(any(), any());
    }

    @Test
    void skipStoreWhenEntityHasNoFileColumns() {
      var def = mock(EntityDefinition.class);
      when(def.getFileColumns()).thenReturn(List.of());
      when(registry.getEntity("test_entity")).thenReturn(def);

      proxiedController.create("test-entity", bodyWithFile("fileField"), context, securityContext);

      verify(fileService, never()).store(any(), any());
    }

    @Test
    void storeEachFileInArrayColumn() {
      var col = new ColumnDefinition("photos", "File", true, true, true, "File");
      var def = mock(EntityDefinition.class);
      when(def.getFileColumns()).thenReturn(List.of(col));
      when(registry.getEntity("test_entity")).thenReturn(def);

      List<Map<String, Object>> photos = List.of(
          Map.of("id", "f1", "checksum", "c1"),
          Map.of("id", "f2", "checksum", "c2")
      );
      proxiedController.create("test-entity", Map.of("photos", photos), context, securityContext);

      verify(fileService, times(2)).store(eq(INSTANCE_ID), any());
    }

    @Test
    void skipStoreWhenEntityNotFoundInRegistry() {
      when(registry.getEntity("test_entity")).thenReturn(null);

      // Controller throws NotFoundException when entity is unknown; aspect must not call fileService
      assertThrows(RuntimeException.class, () ->
          proxiedController.create("test-entity", bodyWithFile("fileField"), context, securityContext));

      verify(fileService, never()).store(any(), any());
    }

    @Test
    void skipStoreWhenFileMissingId() {
      entityWithFileCol("test_entity", "file_field");

      Map<String, Object> body = new HashMap<>();
      body.put("fileField", Map.of("checksum", CHECKSUM)); // no "id" key

      proxiedController.create("test-entity", body, context, securityContext);

      verify(fileService, never()).store(any(), any());
    }

    @Test
    void kebabCaseEntityNameIsNormalizedToSnakeCase() {
      entityWithFileCol("my_test_entity", "file_field");

      // "my-test-entity" → "my_test_entity"
      proxiedController.create("my-test-entity", bodyWithFile("fileField"), context, securityContext);

      // both aspect and controller call getEntity → 2 times total
      verify(registry, times(2)).getEntity("my_test_entity");
      verify(fileService).store(eq(INSTANCE_ID), any());
    }
  }

  @Nested
  class UpdateTests {

    private DynamicRestController proxiedController;

    @BeforeEach
    void setUp() {
      proxiedController = proxy(new DynamicRestController(
          registry, writeService, jwtInfoProvider, dslContext, audit(), rowConverter));
    }

    @Test
    void storeFileWhenUpdateIsCalled() {
      entityWithFileCol("test_entity", "file_field");

      proxiedController.update("test-entity", UUID.randomUUID(),
          bodyWithFile("fileField"), context, securityContext);

      var captor = ArgumentCaptor.forClass(File.class);
      verify(fileService).store(eq(INSTANCE_ID), captor.capture());
      assertEquals(FILE_ID, captor.getValue().getId());
    }
  }

  // =========================================================================
  // DynamicRestController — reads (getById)
  // =========================================================================

  @Nested
  class GetByIdTests {

    @Test
    void retrieveFileWhenGetByIdReturnRowWithFile() {
      var col = new ColumnDefinition("file_field", "File", true, false, true, null);
      var def = mock(EntityDefinition.class);
      when(def.getFileColumns()).thenReturn(List.of(col));
      when(registry.getEntity("test_entity")).thenReturn(def);

      Map<String, Object> row = rowWithFile("fileField");
      var proxiedController = proxy(new DynamicRestController(
          registry, writeService, jwtInfoProvider, dslContext, audit(), rowConverter));

      try (var ignored1 = mockConstruction(DynamicQueryHandler.class);
           var ignored2 = mockConstruction(DynamicReadService.class,
               (mock, ctx) -> when(mock.request(any())).thenReturn(row))) {

        proxiedController.getById("test-entity", UUID.randomUUID(), context, securityContext);
      }

      var captor = ArgumentCaptor.forClass(File.class);
      verify(fileService).retrieve(eq(INSTANCE_ID), captor.capture());
      assertEquals(FILE_ID, captor.getValue().getId());
    }

    @Test
    void skipRetrieveWhenEntityHasNoFileColumns() {
      var def = mock(EntityDefinition.class);
      when(def.getFileColumns()).thenReturn(List.of());
      when(registry.getEntity("test_entity")).thenReturn(def);

      var proxiedController = proxy(new DynamicRestController(
          registry, writeService, jwtInfoProvider, dslContext, audit(), rowConverter));

      try (var ignored1 = mockConstruction(DynamicQueryHandler.class);
           var ignored2 = mockConstruction(DynamicReadService.class,
               (mock, ctx) -> when(mock.request(any())).thenReturn(rowWithFile("fileField")))) {

        proxiedController.getById("test-entity", UUID.randomUUID(), context, securityContext);
      }

      verify(fileService, never()).retrieve(any(), any());
    }

    @Test
    void skipRetrieveWhenInstanceIdIsNull() {
      when(context.getRootBusinessProcessInstanceId()).thenReturn(null);
      // aspect exits before reading file columns; controller still uses registry stub
      when(registry.getEntity("test_entity")).thenReturn(mock(EntityDefinition.class));

      Map<String, Object> row = rowWithFile("fileField");
      var proxiedController = proxy(new DynamicRestController(
          registry, writeService, jwtInfoProvider, dslContext, audit(), rowConverter));

      try (var ignored1 = mockConstruction(DynamicQueryHandler.class);
           var ignored2 = mockConstruction(DynamicReadService.class,
               (mock, ctx) -> when(mock.request(any())).thenReturn(row))) {

        proxiedController.getById("test-entity", UUID.randomUUID(), context, securityContext);
      }

      verify(fileService, never()).retrieve(any(), any());
    }
  }

  // =========================================================================
  // DynamicPartialUpdateController
  // =========================================================================

  @Nested
  class PartialUpdateTests {

    @Test
    void storeFileWhenPartialUpdateIsCalled() {
      var col = new ColumnDefinition("file_field", "File", true, false, true, null);
      var entityDef = mock(EntityDefinition.class);
      when(entityDef.getFileColumns()).thenReturn(List.of(col));

      var partialDef = mock(PartialUpdateDefinition.class);
      when(partialDef.getEntityDefinition()).thenReturn(entityDef);
      when(partialDef.getUpdatableColumns()).thenReturn(List.of("file_field"));
      when(registry.getPartialUpdate("update_entity_status")).thenReturn(partialDef);

      var proxiedController = proxy(new DynamicPartialUpdateController(
          registry, writeService, audit()));

      proxiedController.partialUpdate("update-entity-status", UUID.randomUUID(),
          bodyWithFile("fileField"), context, securityContext);

      var captor = ArgumentCaptor.forClass(File.class);
      verify(fileService).store(eq(INSTANCE_ID), captor.capture());
      assertEquals(FILE_ID, captor.getValue().getId());
    }
  }

  // =========================================================================
  // DynamicNestedController
  // =========================================================================

  @Nested
  class NestedTests {

    @Test
    void storeParentFileAndChildFiles() {
      // Parent entity with one file column
      var parentCol = new ColumnDefinition("parent_file", "File", true, false, true, null);
      var parentEntity = mock(EntityDefinition.class);
      when(parentEntity.getFileColumns()).thenReturn(List.of(parentCol));

      // Child entity with one file column
      var childCol = new ColumnDefinition("child_file", "File", true, false, true, null);
      var childEntity = mock(EntityDefinition.class);
      when(childEntity.getFileColumns()).thenReturn(List.of(childCol));

      var child = mock(NestedChild.class);
      when(child.getBodyKey()).thenReturn("items");
      when(child.getEntityDefinition()).thenReturn(childEntity);

      var nestedDef = mock(NestedDefinition.class);
      when(nestedDef.getParentBodyKey()).thenReturn("order");
      when(nestedDef.getParentEntity()).thenReturn(parentEntity);
      when(nestedDef.getChildren()).thenReturn(List.of(child));
      when(registry.getNestedOperation("order_with_items")).thenReturn(nestedDef);

      // camelCase keys: "parentFile" and "childFile"
      Map<String, Object> body = new HashMap<>();
      body.put("order", Map.of("parentFile", Map.of("id", "p-id", "checksum", "p-chk")));
      body.put("items", List.of(
          Map.of("childFile", Map.of("id", "c-id-1", "checksum", "c-chk-1")),
          Map.of("childFile", Map.of("id", "c-id-2", "checksum", "c-chk-2"))
      ));

      var proxiedController = proxy(new DynamicNestedController(
          registry, nestedWriteService, audit()));

      proxiedController.upsertNested("order-with-items", body, context, securityContext);

      // 1 parent file + 2 child files = 3 store calls
      verify(fileService, times(3)).store(eq(INSTANCE_ID), any());
    }

    @Test
    void skipWhenNoFileColumnsInNestedOperation() {
      var parentEntity = mock(EntityDefinition.class);
      when(parentEntity.getFileColumns()).thenReturn(List.of());

      var child = mock(NestedChild.class);
      when(child.getBodyKey()).thenReturn("items");
      var childEntity = mock(EntityDefinition.class);
      when(childEntity.getFileColumns()).thenReturn(List.of());
      when(child.getEntityDefinition()).thenReturn(childEntity);

      var nestedDef = mock(NestedDefinition.class);
      when(nestedDef.getParentBodyKey()).thenReturn("order");
      when(nestedDef.getParentEntity()).thenReturn(parentEntity);
      when(nestedDef.getChildren()).thenReturn(List.of(child));
      when(registry.getNestedOperation("simple_order")).thenReturn(nestedDef);

      Map<String, Object> body = Map.of("order", Map.of("name", "test"), "items", List.of());

      var proxiedController = proxy(new DynamicNestedController(
          registry, nestedWriteService, audit()));
      proxiedController.upsertNested("simple-order", body, context, securityContext);

      verify(fileService, never()).store(any(), any());
    }
  }

  // =========================================================================
  // DynamicSearchController
  // =========================================================================

  @Nested
  class SearchTests {

    private SearchConditionDefinition searchDefWith(String viewName, PaginationType type) {
      var col = new ColumnDefinition("file_field", "File", true, false, true, null);
      var def = mock(SearchConditionDefinition.class);
      when(def.getColumns()).thenReturn(List.of(col));
      when(def.getPaginationType()).thenReturn(type);
      when(registry.getSearchCondition(viewName)).thenReturn(def);
      return def;
    }

    @Test
    void retrieveFilesFromPagedSearchResult() {
      // PAGE pagination: controller returns ResponseEntity.ok(page)
      searchDefWith("person_by_name_v", PaginationType.PAGE);

      SearchConditionPage<Map<String, Object>> page = new SearchConditionPage<>();
      page.setContent(List.of(rowWithFile("fileField")));

      var proxiedController = proxy(new DynamicSearchController(
          registry, jwtInfoProvider, dslContext, audit(), rowConverter));

      try (var ignored1 = mockConstruction(DynamicSearchHandler.class);
           var ignored2 = mockConstruction(DynamicSearchService.class,
               (mock, ctx) -> when(mock.request(any())).thenReturn(page))) {

        proxiedController.searchGet("person-by-name", new HashMap<>(), context, securityContext);
      }

      var captor = ArgumentCaptor.forClass(File.class);
      verify(fileService).retrieve(eq(INSTANCE_ID), captor.capture());
      assertEquals(FILE_ID, captor.getValue().getId());
    }

    @Test
    void retrieveFilesFromListSearchResult() {
      // NONE pagination: controller returns ResponseEntity.ok(page.getContent()) — a List
      searchDefWith("person_by_name_v", PaginationType.NONE);

      SearchConditionPage<Map<String, Object>> page = new SearchConditionPage<>();
      page.setContent(List.of(rowWithFile("fileField")));

      var proxiedController = proxy(new DynamicSearchController(
          registry, jwtInfoProvider, dslContext, audit(), rowConverter));

      try (var ignored1 = mockConstruction(DynamicSearchHandler.class);
           var ignored2 = mockConstruction(DynamicSearchService.class,
               (mock, ctx) -> when(mock.request(any())).thenReturn(page))) {

        proxiedController.searchGet("person-by-name", new HashMap<>(), context, securityContext);
      }

      var captor = ArgumentCaptor.forClass(File.class);
      verify(fileService).retrieve(eq(INSTANCE_ID), captor.capture());
      assertEquals(FILE_ID, captor.getValue().getId());
    }

    @Test
    void skipRetrieveWhenInstanceIdIsNullOnSearch() {
      when(context.getRootBusinessProcessInstanceId()).thenReturn(null);
      // aspect exits before reading columns; controller still needs the def for pagination
      var def = mock(SearchConditionDefinition.class);
      when(def.getPaginationType()).thenReturn(PaginationType.NONE);
      when(registry.getSearchCondition("person_by_name_v")).thenReturn(def);

      SearchConditionPage<Map<String, Object>> page = new SearchConditionPage<>();
      page.setContent(List.of(rowWithFile("fileField")));

      var proxiedController = proxy(new DynamicSearchController(
          registry, jwtInfoProvider, dslContext, audit(), rowConverter));

      try (var ignored1 = mockConstruction(DynamicSearchHandler.class);
           var ignored2 = mockConstruction(DynamicSearchService.class,
               (mock, ctx) -> when(mock.request(any())).thenReturn(page))) {

        proxiedController.searchGet("person-by-name", new HashMap<>(), context, securityContext);
      }

      verify(fileService, never()).retrieve(any(), any());
    }

    @Test
    void retrieveFilesWhenSearchConditionFoundWithoutVSuffix() {
      // _v version not registered; fallback to plain name
      when(registry.getSearchCondition("docs_v")).thenReturn(null);
      var col = new ColumnDefinition("file_field", "File", true, false, true, null);
      var def = mock(SearchConditionDefinition.class);
      when(def.getColumns()).thenReturn(List.of(col));
      when(def.getPaginationType()).thenReturn(PaginationType.NONE);
      when(registry.getSearchCondition("docs")).thenReturn(def);

      SearchConditionPage<Map<String, Object>> page = new SearchConditionPage<>();
      page.setContent(List.of(rowWithFile("fileField")));

      var proxiedController = proxy(new DynamicSearchController(
          registry, jwtInfoProvider, dslContext, audit(), rowConverter));

      try (var ignored1 = mockConstruction(DynamicSearchHandler.class);
           var ignored2 = mockConstruction(DynamicSearchService.class,
               (mock, ctx) -> when(mock.request(any())).thenReturn(page))) {

        proxiedController.searchGet("docs", new HashMap<>(), context, securityContext);
      }

      verify(fileService).retrieve(eq(INSTANCE_ID), any());
    }

    @Test
    void retrieveFilesForMultipleRowsInSearchResult() {
      searchDefWith("docs_v", PaginationType.NONE);

      SearchConditionPage<Map<String, Object>> page = new SearchConditionPage<>();
      page.setContent(List.of(rowWithFile("fileField"), rowWithFile("fileField")));

      var proxiedController = proxy(new DynamicSearchController(
          registry, jwtInfoProvider, dslContext, audit(), rowConverter));

      try (var ignored1 = mockConstruction(DynamicSearchHandler.class);
           var ignored2 = mockConstruction(DynamicSearchService.class,
               (mock, ctx) -> when(mock.request(any())).thenReturn(page))) {

        proxiedController.searchGet("docs", new HashMap<>(), context, securityContext);
      }

      verify(fileService, times(2)).retrieve(eq(INSTANCE_ID), any());
    }
  }
}
