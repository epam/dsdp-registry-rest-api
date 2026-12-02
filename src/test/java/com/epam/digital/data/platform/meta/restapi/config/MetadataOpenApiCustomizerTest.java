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

package com.epam.digital.data.platform.meta.restapi.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.epam.digital.data.platform.meta.restapi.registry.ColumnDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.meta.restapi.registry.SequenceMapping;
import com.epam.digital.data.platform.meta.restapi.registry.SearchConditionDefinition;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MetadataOpenApiCustomizerTest {

  private MetadataOpenApiCustomizer customizer;
  private OpenAPI openApi;
  private EntityRegistry registry;

  @BeforeEach
  void setUp() {
    var entity = mock(EntityDefinition.class);
    when(entity.tableName()).thenReturn("consent");
    registry = mock(EntityRegistry.class);
    when(registry.getAllEntities()).thenReturn(List.of(entity));
    when(registry.getAllSearchConditions()).thenReturn(List.of());
    when(registry.getAllEnums()).thenReturn(List.of());
    when(registry.getAllNestedOperations()).thenReturn(List.of());
    when(registry.getAllPartialUpdates()).thenReturn(List.of());
    customizer = new MetadataOpenApiCustomizer(registry, new BusinessApiPaths(""));

    var operation = new Operation()
        .addParametersItem(new Parameter().name("entity").in("path").required(true)
            .schema(new Schema<>().type("string")))
        .addParametersItem(new Parameter().name("id").in("path").required(true)
            .schema(new ObjectSchema().format("uuid")))
        .addParametersItem(new Parameter().name("context").in("query").required(true)
            .schema(new Schema<>().$ref("#/components/schemas/RequestContext")))
        .addParametersItem(new Parameter().name("securityContext").in("query").required(true)
            .schema(new Schema<>().$ref("#/components/schemas/SecurityContext")));
    openApi = new OpenAPI().paths(new Paths().addPathItem("/{entity}/{id}",
        new PathItem().get(operation)));
  }

  @Test
  void shouldRemoveInternalContextQueryParameters() {
    customizer.customise(openApi);

    List<Parameter> parameters = openApi.getPaths().get("/consent/{id}").getGet().getParameters();

    assertEquals(List.of("id"), parameters.stream().map(Parameter::getName).toList());
  }

  @Test
  void shouldExpandTemplatesUnderBasePath() {
    var prefixedApi = new OpenAPI().paths(new Paths().addPathItem("/api/data-factory/{entity}/{id}",
        openApi.getPaths().get("/{entity}/{id}")));

    new MetadataOpenApiCustomizer(registry, new BusinessApiPaths("/api/data-factory"))
        .customise(prefixedApi);

    assertNull(prefixedApi.getPaths().get("/api/data-factory/{entity}/{id}"));
    assertNotNull(prefixedApi.getPaths().get("/api/data-factory/consent/{id}"));
  }

  @Test
  void shouldDescribeUuidPathParameterAsString() {
    customizer.customise(openApi);

    Parameter id = openApi.getPaths().get("/consent/{id}").getGet().getParameters().get(0);

    assertNotNull(id.getSchema());
    assertEquals("string", id.getSchema().getType());
    assertEquals("uuid", id.getSchema().getFormat());
  }

  @Test
  void shouldKeepRegularQueryParameters() {
    openApi.getPaths().get("/{entity}/{id}").getGet()
        .addParametersItem(new Parameter().name("context").in("path")
            .schema(new Schema<>().type("string")))
        .addParametersItem(new Parameter().name("limit").in("query")
            .schema(new Schema<>().type("integer")));

    customizer.customise(openApi);

    List<Parameter> parameters = openApi.getPaths().get("/consent/{id}").getGet().getParameters();

    assertEquals(List.of("id", "context", "limit"),
        parameters.stream().map(Parameter::getName).toList());
    assertNull(parameters.get(1).getSchema().get$ref());
  }

  @Test
  void shouldDescribeCreateBodyWithoutServerManagedColumns() {
    Schema<?> body = customiseEntityBody().getPaths().get("/consent").getPost()
        .getRequestBody().getContent().get("application/json").getSchema();

    assertEquals(List.of("name", "age", "tags", "doc", "data", "files"),
        List.copyOf(body.getProperties().keySet()));
    assertEquals(List.of("name"), body.getRequired());
  }

  @Test
  void shouldDescribeUpdateBodyWithoutRequiredAndKeepSequenceColumns() {
    Schema<?> body = customiseEntityBody().getPaths().get("/consent/{id}").getPut()
        .getRequestBody().getContent().get("application/json").getSchema();

    assertEquals(List.of("name", "code", "age", "tags", "doc", "data", "files"),
        List.copyOf(body.getProperties().keySet()));
    assertNull(body.getRequired());
  }

  @Test
  void shouldMapColumnTypesInBodySchema() {
    Schema<?> body = customiseEntityBody().getPaths().get("/consent").getPost()
        .getRequestBody().getContent().get("application/json").getSchema();

    assertEquals("integer", body.getProperties().get("age").getType());
    assertEquals("int32", body.getProperties().get("age").getFormat());
    assertEquals("array", body.getProperties().get("tags").getType());
    assertEquals("string", body.getProperties().get("tags").getItems().getType());
    assertEquals(List.of("id", "checksum"),
        List.copyOf(body.getProperties().get("doc").getProperties().keySet()));
    assertEquals("object", body.getProperties().get("data").getType());
  }

  @Test
  void shouldDescribeGetByIdResponseWithAllColumns() {
    Schema<?> response = customiseEntityBody().getPaths().get("/consent/{id}").getGet()
        .getResponses().get("200").getContent().get("*/*").getSchema();

    assertEquals(List.of("id", "name", "code", "age", "tags", "doc", "data", "files", "ddmCreatedAt"),
        List.copyOf(response.getProperties().keySet()));
    assertEquals("uuid", response.getProperties().get("id").getFormat());
    assertEquals("array", response.getProperties().get("tags").getType());
  }

  @Test
  void shouldDescribeFileAndFileArrayColumns() {
    Schema<?> response = customiseEntityBody().getPaths().get("/consent/{id}").getGet()
        .getResponses().get("200").getContent().get("*/*").getSchema();

    assertEquals("object", response.getProperties().get("files").getItems().getType());
    assertEquals(List.of("id", "checksum"),
        List.copyOf(response.getProperties().get("files").getItems().getProperties().keySet()));
  }

  @Test
  void shouldDescribeFileColumnsInSearchResponse() {
    var sc = mock(SearchConditionDefinition.class);
    when(sc.getEndpoint()).thenReturn("consent-by-id");
    when(sc.getColumns()).thenReturn(List.of(
        new ColumnDefinition("doc", "File", true, false, true, null),
        new ColumnDefinition("files", "File", true, true, true, "File")));
    var registry = mock(EntityRegistry.class);
    when(registry.getAllEntities()).thenReturn(List.of());
    when(registry.getAllSearchConditions()).thenReturn(List.of(sc));
    when(registry.getAllEnums()).thenReturn(List.of());
    when(registry.getAllNestedOperations()).thenReturn(List.of());
    when(registry.getAllPartialUpdates()).thenReturn(List.of());
    var api = new OpenAPI().paths(new Paths().addPathItem("/search/{view}",
        new PathItem().get(new Operation().responses(new ApiResponses().addApiResponse("200",
            new ApiResponse().content(new Content().addMediaType("*/*",
                new MediaType().schema(new ObjectSchema()))))))));

    new MetadataOpenApiCustomizer(registry, new BusinessApiPaths("")).customise(api);

    Schema<?> page = api.getPaths().get("/search/consent-by-id").getGet().getResponses().get("200")
        .getContent().get("*/*").getSchema();
    Schema<?> item = ((Schema<?>) page.getProperties().get("content")).getItems();
    assertEquals(List.of("id", "checksum"),
        List.copyOf(item.getProperties().get("doc").getProperties().keySet()));
    assertEquals("array", item.getProperties().get("files").getType());
    assertEquals("object", item.getProperties().get("files").getItems().getType());
  }

  @Test
  void shouldRequireSourceHeadersOnModifyingOperations() {
    var api = customiseEntityBody();
    var expected = List.of("X-Source-System", "X-Source-Application", "X-Source-Business-Process");

    for (Operation op : List.of(api.getPaths().get("/consent").getPost(),
        api.getPaths().get("/consent/{id}").getPut())) {
      List<Parameter> headers = op.getParameters().stream()
          .filter(p -> "header".equals(p.getIn())).toList();
      assertEquals(expected, headers.stream().map(Parameter::getName).toList());
      headers.forEach(h -> assertEquals(Boolean.TRUE, h.getRequired()));
    }
  }

  @Test
  void shouldNotAddSourceHeadersToSearchPostOperations() {
    openApi.getPaths().addPathItem("/search/consent-by-visitor-id",
        new PathItem().post(new Operation()));

    customizer.customise(openApi);

    Operation post = openApi.getPaths().get("/search/consent-by-visitor-id").getPost();
    assertNull(post.getParameters());
  }

  @Test
  void shouldNotAddSourceHeadersToGetOperations() {
    customizer.customise(openApi);

    List<Parameter> parameters = openApi.getPaths().get("/consent/{id}").getGet().getParameters();

    assertEquals(0, parameters.stream().filter(p -> "header".equals(p.getIn())).count());
  }

  private OpenAPI customiseEntityBody() {
    var entity = mock(EntityDefinition.class);
    when(entity.tableName()).thenReturn("consent");
    when(entity.pkColumnName()).thenReturn("id");
    when(entity.getColumns()).thenReturn(List.of(
        new ColumnDefinition("id", "UUID", false, false, false, null),
        new ColumnDefinition("name", "String", false, false, false, null),
        new ColumnDefinition("code", "String", false, false, false, null),
        new ColumnDefinition("age", "Integer", true, false, false, null),
        new ColumnDefinition("tags", "String", true, true, false, "String"),
        new ColumnDefinition("doc", "File", true, false, true, null),
        new ColumnDefinition("data", "Object", true, false, false, null),
        new ColumnDefinition("files", "File", true, true, true, "File"),
        new ColumnDefinition("ddm_created_at", "LocalDateTime", false, false, false, null)));
    when(entity.getSequenceMappings())
        .thenReturn(List.of(new SequenceMapping("code", "code_seq", null)));
    var registry = mock(EntityRegistry.class);
    when(registry.getAllEntities()).thenReturn(List.of(entity));
    when(registry.getAllSearchConditions()).thenReturn(List.of());
    when(registry.getAllEnums()).thenReturn(List.of());
    when(registry.getAllNestedOperations()).thenReturn(List.of());
    when(registry.getAllPartialUpdates()).thenReturn(List.of());

    RequestBody body = new RequestBody().content(
        new Content().addMediaType("application/json", new MediaType().schema(new ObjectSchema())));
    var api = new OpenAPI().paths(new Paths()
        .addPathItem("/{entity}", new PathItem().post(new Operation().requestBody(body)))
        .addPathItem("/{entity}/{id}", new PathItem()
            .put(new Operation().requestBody(body))
            .get(new Operation().responses(new ApiResponses().addApiResponse("200",
                new ApiResponse().content(new Content().addMediaType("*/*",
                    new MediaType().schema(new ObjectSchema()))))))));
    new MetadataOpenApiCustomizer(registry, new BusinessApiPaths("")).customise(api);
    return api;
  }
}
