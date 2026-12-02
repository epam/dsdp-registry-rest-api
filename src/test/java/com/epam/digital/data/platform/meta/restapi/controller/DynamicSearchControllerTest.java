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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.epam.digital.data.platform.meta.restapi.audit.RegistryRestApiAuditFacade;
import com.epam.digital.data.platform.meta.restapi.handler.DynamicSearchHandler;
import com.epam.digital.data.platform.meta.restapi.handler.RowConverter;
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.meta.restapi.registry.SearchConditionDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.SearchConditionDefinition.PaginationType;
import com.epam.digital.data.platform.meta.restapi.service.DynamicSearchService;
import com.epam.digital.data.platform.model.core.dto.RequestContext;
import com.epam.digital.data.platform.model.core.dto.SecurityContext;
import com.epam.digital.data.platform.model.core.search.SearchConditionPage;
import com.epam.digital.data.platform.restapi.core.exception.NotFoundException;
import com.epam.digital.data.platform.restapi.core.service.JwtInfoProvider;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedConstruction;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class DynamicSearchControllerTest {

  @Mock
  private EntityRegistry registry;

  @Mock
  private JwtInfoProvider jwtInfoProvider;

  @Mock
  private DSLContext dslContext;

  @Mock
  private RegistryRestApiAuditFacade auditFacade;

  @Mock
  private RowConverter rowConverter;

  private DynamicSearchController controller;

  private final RequestContext context = new RequestContext();
  private final SecurityContext securityContext = new SecurityContext();

  @BeforeEach
  void setUp() {
    controller = new DynamicSearchController(registry, jwtInfoProvider, dslContext, auditFacade, rowConverter);
  }

  private SearchConditionDefinition mockSearchCondition(String resolvedViewName,
                                                        PaginationType paginationType) {
    SearchConditionDefinition searchDef = mock(SearchConditionDefinition.class);
    when(searchDef.getPaginationType()).thenReturn(paginationType);
    when(registry.getSearchCondition(resolvedViewName)).thenReturn(searchDef);
    return searchDef;
  }

  @SuppressWarnings("unchecked")
  private MockedConstruction<DynamicSearchService> mockSearchService(
      SearchConditionPage<Map<String, Object>> page) {
    return mockConstruction(DynamicSearchService.class,
        (mock, ctx) -> when(mock.request(any())).thenReturn(page));
  }

  @Test
  void testSearchGetViewNotFound() {
    when(registry.getSearchCondition("unknown_view_v")).thenReturn(null);
    when(registry.getSearchCondition("unknown_view")).thenReturn(null);

    assertThrows(NotFoundException.class, () ->
        controller.searchGet("unknown-view", new HashMap<>(), context, securityContext));

    verify(auditFacade).sendViewNotFound("unknown-view");
  }

  @Test
  void testSearchPostViewNotFound() {
    when(registry.getSearchCondition("unknown_view_v")).thenReturn(null);
    when(registry.getSearchCondition("unknown_view")).thenReturn(null);

    assertThrows(NotFoundException.class, () ->
        controller.searchPost("unknown-view", new HashMap<>(), context, securityContext));

    verify(auditFacade).sendViewNotFound("unknown-view");
  }

  @Test
  void testSearchViewNameTransformation() {
    mockSearchCondition("my_search_view_v", PaginationType.PAGE);
    SearchConditionPage<Map<String, Object>> page = new SearchConditionPage<>();

    try (MockedConstruction<DynamicSearchHandler> ignored = mockConstruction(DynamicSearchHandler.class);
         MockedConstruction<DynamicSearchService> service = mockSearchService(page)) {

      controller.searchGet("my-search-view", new HashMap<>(), context, securityContext);
    }

    verify(registry, times(1)).getSearchCondition("my_search_view_v");
  }

  @Test
  void testSearchViewNameTransformationWithoutVSuffix() {
    when(registry.getSearchCondition("my_search_v")).thenReturn(null);
    mockSearchCondition("my_search", PaginationType.PAGE);
    SearchConditionPage<Map<String, Object>> page = new SearchConditionPage<>();

    try (MockedConstruction<DynamicSearchHandler> ignored = mockConstruction(DynamicSearchHandler.class);
         MockedConstruction<DynamicSearchService> service = mockSearchService(page)) {

      controller.searchGet("my-search", new HashMap<>(), context, securityContext);
    }

    verify(registry, times(1)).getSearchCondition("my_search_v");
    verify(registry, times(1)).getSearchCondition("my_search");
  }

  @Test
  void testSearchGetWithParams() {
    mockSearchCondition("users_v", PaginationType.PAGE);
    SearchConditionPage<Map<String, Object>> page = new SearchConditionPage<>();
    Map<String, String> params = new HashMap<>();
    params.put("firstName", "John");
    params.put("lastName", "Doe");

    try (MockedConstruction<DynamicSearchHandler> ignored = mockConstruction(DynamicSearchHandler.class);
         MockedConstruction<DynamicSearchService> service = mockSearchService(page)) {

      ResponseEntity<?> response = controller.searchGet("users", params, context, securityContext);

      assertEquals(HttpStatus.OK, response.getStatusCode());
      assertSame(page, response.getBody());
    }

    verify(registry, times(1)).getSearchCondition("users_v");
  }

  @Test
  void testSearchPostWithBody() {
    mockSearchCondition("users_v", PaginationType.PAGE);
    SearchConditionPage<Map<String, Object>> page = new SearchConditionPage<>();
    Map<String, Object> body = new HashMap<>();
    body.put("firstName", "Jane");
    body.put("pageNo", 1);
    body.put("pageSize", 10);

    try (MockedConstruction<DynamicSearchHandler> ignored = mockConstruction(DynamicSearchHandler.class);
         MockedConstruction<DynamicSearchService> service = mockSearchService(page)) {

      ResponseEntity<?> response = controller.searchPost("users", body, context, securityContext);

      assertEquals(HttpStatus.OK, response.getStatusCode());
      assertSame(page, response.getBody());
    }

    verify(registry, times(1)).getSearchCondition("users_v");
  }

  @Test
  void testSearchWithPagePaginationReturnsWholePage() {
    mockSearchCondition("users_v", PaginationType.PAGE);
    SearchConditionPage<Map<String, Object>> page = new SearchConditionPage<>();
    page.setContent(List.of(Map.of("id", "1")));

    try (MockedConstruction<DynamicSearchHandler> ignored = mockConstruction(DynamicSearchHandler.class);
         MockedConstruction<DynamicSearchService> service = mockSearchService(page)) {

      ResponseEntity<?> response = controller.searchGet("users", new HashMap<>(), context, securityContext);

      assertEquals(HttpStatus.OK, response.getStatusCode());
      assertSame(page, response.getBody());
    }
  }

  @Test
  void testSearchGetWithMissingRequiredParameter() {
    try (MockedConstruction<DynamicSearchHandler> handler = mockConstruction(DynamicSearchHandler.class,
        (mock, ctx) -> {
          when(mock.search(any())).thenThrow(
              new ResponseStatusException(HttpStatus.BAD_REQUEST,
                  "Mandatory search condition field(s) are missing"));
        })) {

      when(registry.getSearchCondition("users_v")).thenReturn(mock(SearchConditionDefinition.class));

      assertThrows(ResponseStatusException.class, () ->
          controller.searchGet("users", new HashMap<>(), context, securityContext));
    }
  }
}
