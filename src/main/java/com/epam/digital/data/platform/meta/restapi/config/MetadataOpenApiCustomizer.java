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

import com.epam.digital.data.platform.meta.restapi.registry.ColumnDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.meta.restapi.registry.FilterColumn;
import com.epam.digital.data.platform.meta.restapi.registry.FilterColumn.FilterType;
import com.epam.digital.data.platform.meta.restapi.registry.SearchConditionDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.SequenceMapping;
import com.epam.digital.data.platform.restapi.core.utils.Header;
import com.epam.digital.data.platform.meta.restapi.registry.SearchConditionDefinition.PaginationType;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.DateSchema;
import io.swagger.v3.oas.models.media.DateTimeSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.NumberSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.media.UUIDSchema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Component
public class MetadataOpenApiCustomizer implements GlobalOpenApiCustomizer {

    private static final List<String> MANDATORY_MODIFYING_HEADERS = List.of(
            Header.X_SOURCE_SYSTEM.getHeaderName(),
            Header.X_SOURCE_APPLICATION.getHeaderName(),
            Header.X_SOURCE_BUSINESS_PROCESS.getHeaderName());
    private static final String SEARCH_PATH_PREFIX = "/search/";
    private static final String REQUEST_CONTEXT_SCHEMA = "RequestContext";
    private static final String SECURITY_CONTEXT_SCHEMA = "SecurityContext";

    private final EntityRegistry registry;
    private final BusinessApiPaths apiPaths;

    public MetadataOpenApiCustomizer(EntityRegistry registry, BusinessApiPaths apiPaths) {
        this.registry = registry;
        this.apiPaths = apiPaths;
    }

    @Override
    public void customise(OpenAPI openApi) {
        Paths paths = openApi.getPaths();
        if (paths == null) return;

        PathItem entityPost       = paths.remove(apiPaths.path("/{entity}"));
        PathItem entityById       = paths.remove(apiPaths.path("/{entity}/{id}"));
        PathItem entityList       = paths.remove(apiPaths.path("/{entity}/list"));
        PathItem entityCsv        = paths.remove(apiPaths.path("/{entity}/csv"));
        PathItem entityCsvValid   = paths.remove(apiPaths.path("/{entity}/csv/validation"));
        PathItem entityV2CsvValid = paths.remove(apiPaths.path("/v2/{entity}/csv/validation"));
        PathItem directViewGet    = paths.remove(apiPaths.path("/{view}"));
        PathItem searchTemplate   = paths.remove(apiPaths.path("/search/{view}"));
        PathItem enumTemplate     = paths.remove(apiPaths.path("/enum/{type}"));
        PathItem enumValue        = paths.remove(apiPaths.path("/enum/{type}/{value}"));
        PathItem nestedTemplate   = paths.remove(apiPaths.path("/nested/{operationName}"));
        PathItem partialTemplate  = paths.remove(apiPaths.path("/partial/{operationName}/{id}"));

        registry.getAllEntities().forEach(entity -> {
            String kebab = entity.tableName().replace('_', '-');
            addIfPresent(paths, apiPaths.path("/" + kebab), entityPost, item -> {
                removeParam(item, "entity");
                applyEntityBodySchema(item.getPost(), entity, true);
            });
            addIfPresent(paths, apiPaths.path("/" + kebab + "/{id}"), entityById, item -> {
                removeParam(item, "entity");
                applyEntityBodySchema(item.getPut(), entity, false);
                applyEntityResponseSchema(item.getGet(), entity);
            });
            if (entity.isBulkLoadEnabled()) {
                addIfPresent(paths, apiPaths.path("/" + kebab + "/list"),           entityList,     item -> removeParam(item, "entity"));
                addIfPresent(paths, apiPaths.path("/" + kebab + "/csv"),            entityCsv,      item -> removeParam(item, "entity"));
                addIfPresent(paths, apiPaths.path("/" + kebab + "/csv/validation"), entityCsvValid, item -> removeParam(item, "entity"));
            }
            if (entity.isAsyncLoadEnabled()) {
                addIfPresent(paths, apiPaths.path("/v2/" + kebab + "/csv/validation"), entityV2CsvValid, item -> removeParam(item, "entity"));
            }
        });

        registry.getAllSearchConditions().forEach(sc -> {
            String kebab = sc.getEndpoint();
            addIfPresent(paths, apiPaths.path("/search/" + kebab), searchTemplate, item -> {
                removeParam(item, "view");
                applySearchConditionSchema(item, sc);
            });
            addIfPresent(paths, apiPaths.path("/" + kebab), directViewGet, item -> {
                removeParam(item, "view");
                applySearchConditionSchema(item, sc);
            });
        });

        registry.getAllEnums().forEach(en -> {
            String name = en.getTypeName().replace('_', '-');
            addIfPresent(paths, apiPaths.path("/enum/" + name),              enumTemplate, item -> removeParam(item, "type"));
            addIfPresent(paths, apiPaths.path("/enum/" + name + "/{value}"), enumValue,    item -> removeParam(item, "type"));
        });

        registry.getAllNestedOperations().forEach(nested -> {
            String kebab = nested.getOperationName().replace('_', '-');
            addIfPresent(paths, apiPaths.path("/nested/" + kebab), nestedTemplate, item -> removeParam(item, "operationName"));
        });

        registry.getAllPartialUpdates().forEach(partial -> {
            String kebab = partial.getOperationName().replace('_', '-');
            addIfPresent(paths, apiPaths.path("/partial/" + kebab + "/{id}"), partialTemplate, item -> removeParam(item, "operationName"));
        });

        paths.values().forEach(this::normalizeParameters);
        paths.forEach((path, item) -> {
            if (!path.startsWith(apiPaths.path(SEARCH_PATH_PREFIX))) addMandatoryModifyingHeaders(item);
        });
    }

    // DynamicHeaderValidationFilter rejects POST/PUT/DELETE without these headers
    // (HEADERS_ARE_MISSING), except for /search/**, so declare them as required to make such
    // requests possible from Swagger UI. The other X-Source-* headers are optional and are only
    // written to the audit log.
    private void addMandatoryModifyingHeaders(PathItem item) {
        Stream.of(item.getPost(), item.getPut(), item.getDelete())
                .filter(Objects::nonNull)
                .forEach(op -> MANDATORY_MODIFYING_HEADERS.forEach(header -> {
                    if (op.getParameters() == null) op.setParameters(new ArrayList<>());
                    boolean present = op.getParameters().stream()
                            .anyMatch(p -> "header".equals(p.getIn()) && header.equalsIgnoreCase(p.getName()));
                    if (!present) {
                        op.addParametersItem(new Parameter().name(header).in("header").required(true)
                                .description("Required for POST/PUT/DELETE. Written to the audit log.")
                                .schema(new StringSchema()));
                    }
                }));
    }

    // Controllers receive RequestContext/SecurityContext through custom argument resolvers, so
    // springdoc wrongly exposes them as required query parameters, and a UUID path variable may be
    // described as an object. Swagger UI then refuses to send the request.
    private void normalizeParameters(PathItem item) {
        operations(item).forEach(op -> {
            if (op.getParameters() == null) return;
            op.getParameters().removeIf(this::isInternalContextParam);
            op.getParameters().stream()
                    .filter(p -> "path".equals(p.getIn()) && p.getSchema() != null
                            && "uuid".equals(p.getSchema().getFormat()))
                    .forEach(p -> p.setSchema(new UUIDSchema()));
        });
    }

    private boolean isInternalContextParam(Parameter param) {
        String ref = param.getSchema() == null ? null : param.getSchema().get$ref();
        return "query".equals(param.getIn()) && ref != null
                && (ref.endsWith("/" + REQUEST_CONTEXT_SCHEMA) || ref.endsWith("/" + SECURITY_CONTEXT_SCHEMA));
    }

    private void applySearchConditionSchema(PathItem item, SearchConditionDefinition sc) {
        Schema<?> requestSchema  = buildSearchConditionSchema(sc);
        Schema<?> responseSchema = buildSearchConditionResponseSchema(sc);
        if (item.getGet()  != null) { applyToGetOp(item.getGet(), requestSchema);   applyResponseSchema(item.getGet(),  responseSchema); }
        if (item.getPost() != null) { applyToPostOp(item.getPost(), requestSchema); applyResponseSchema(item.getPost(), responseSchema); }
    }

    @SuppressWarnings("rawtypes")
    private Schema<?> buildSearchConditionResponseSchema(SearchConditionDefinition sc) {
        Map<String, Schema> itemProps = new LinkedHashMap<>();
        for (ColumnDefinition col : sc.getColumns()) {
            itemProps.put(snakeToCamel(col.getName()), bodyPropertySchema(col));
        }
        ObjectSchema itemSchema = new ObjectSchema();
        itemSchema.setProperties(itemProps);

        ArraySchema content = new ArraySchema();
        content.setItems(itemSchema);

        Map<String, Schema> pageProps = new LinkedHashMap<>();
        pageProps.put("content", content);
        if (sc.getPaginationType() == PaginationType.PAGE) {
            pageProps.put("totalElements", new IntegerSchema().format("int64"));
            pageProps.put("totalPages",    intSchema());
            pageProps.put("pageNo",        intSchema());
            pageProps.put("pageSize",      intSchema());
        }

        ObjectSchema page = new ObjectSchema();
        page.setProperties(pageProps);
        return page;
    }

    private void applyResponseSchema(Operation op, Schema<?> schema) {
        if (op.getResponses() == null) return;
        ApiResponse r200 = op.getResponses().get("200");
        if (r200 == null || r200.getContent() == null) return;
        r200.getContent().forEach((mt, mediaType) -> mediaType.setSchema(schema));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private Schema<?> buildSearchConditionSchema(SearchConditionDefinition sc) {
        Map<String, ColumnDefinition> colsByName = sc.getColumns().stream()
                .collect(Collectors.toMap(ColumnDefinition::getName, c -> c, (a, b) -> a));

        Map<String, Schema> props = new LinkedHashMap<>();
        List<String> required = new ArrayList<>();

        for (FilterColumn fc : sc.getFilterColumns()) {
            String col = fc.getName();
            ColumnDefinition colDef = colsByName.get(col);
            String camel = snakeToCamel(col);
            switch (fc.getFilterType()) {
                case IN, NOT_IN, STARTS_WITH_ARRAY -> {
                    ArraySchema arr = new ArraySchema();
                    arr.setItems(javaTypeToSchema(colDef));
                    props.put(camel, arr);
                }
                case BETWEEN -> {
                    props.put(camel + "From", javaTypeToSchema(colDef));
                    props.put(camel + "To",   javaTypeToSchema(colDef));
                }
                default -> {
                    props.put(camel, javaTypeToSchema(colDef));
                    if (sc.getRequiredColumns().contains(col)) required.add(camel);
                }
            }
        }

        if (sc.getPaginationType() == PaginationType.PAGE) {
            props.put("pageNo",   intSchema());
            props.put("pageSize", intSchema());
        } else if (sc.getPaginationType() == PaginationType.OFFSET) {
            props.put("offset", intSchema());
            props.put("limit",  intSchema());
        }

        ObjectSchema schema = new ObjectSchema();
        schema.setProperties(props);
        if (!required.isEmpty()) schema.setRequired(required);
        return schema;
    }

    // Describes the request body of POST /{entity} and PUT /{entity}/{id}. Server-managed columns
    // (PK, ddm_* system columns and, on create, sequence-generated ones) are not accepted from the
    // client, so they are left out. Required properties are only declared for create.
    @SuppressWarnings("rawtypes")
    private void applyEntityBodySchema(Operation op, EntityDefinition entity, boolean create) {
        if (op == null || op.getRequestBody() == null) return;
        Set<String> sequenceColumns = entity.getSequenceMappings().stream()
                .map(SequenceMapping::getColumnName)
                .collect(Collectors.toSet());

        Map<String, Schema> props = new LinkedHashMap<>();
        List<String> required = new ArrayList<>();
        for (ColumnDefinition col : entity.getColumns()) {
            String name = col.getName();
            if (name.equals(entity.pkColumnName()) || name.startsWith("ddm_")
                    || (create && sequenceColumns.contains(name))) {
                continue;
            }
            String camel = snakeToCamel(name);
            props.put(camel, bodyPropertySchema(col));
            if (create && !col.isNullable()) required.add(camel);
        }

        ObjectSchema schema = new ObjectSchema();
        schema.setProperties(props);
        if (!required.isEmpty()) schema.setRequired(required);
        op.getRequestBody().getContent().values().forEach(mediaType -> mediaType.setSchema(schema));
    }

    // Describes the 200 response of GET /{entity}/{id}: unlike the request body, it contains every
    // column of the entity, including the PK and ddm_* system columns.
    @SuppressWarnings("rawtypes")
    private void applyEntityResponseSchema(Operation op, EntityDefinition entity) {
        if (op == null) return;
        Map<String, Schema> props = new LinkedHashMap<>();
        for (ColumnDefinition col : entity.getColumns()) {
            props.put(snakeToCamel(col.getName()), bodyPropertySchema(col));
        }
        ObjectSchema schema = new ObjectSchema();
        schema.setProperties(props);
        applyResponseSchema(op, schema);
    }

    private static Schema<?> bodyPropertySchema(ColumnDefinition col) {
        if (col.isArray()) {
            ArraySchema array = new ArraySchema();
            array.setItems(bodyTypeToSchema(col.getArrayElementType()));
            return array;
        }
        return bodyTypeToSchema(col.getJavaType());
    }

    @SuppressWarnings("rawtypes")
    private static Schema<?> bodyTypeToSchema(String javaType) {
        if ("File".equals(javaType)) {
            Map<String, Schema> fileProps = new LinkedHashMap<>();
            fileProps.put("id", new StringSchema());
            fileProps.put("checksum", new StringSchema());
            ObjectSchema file = new ObjectSchema();
            file.setProperties(fileProps);
            return file;
        }
        if ("Object".equals(javaType)) return new ObjectSchema();
        return typeToSchema(javaType);
    }

    private static Schema<?> javaTypeToSchema(ColumnDefinition col) {
        return typeToSchema(col != null ? col.getJavaType() : "String");
    }

    private static Schema<?> typeToSchema(String javaType) {
        return switch (javaType == null ? "String" : javaType) {
            case "UUID"          -> new UUIDSchema();
            case "LocalDate"     -> new DateSchema();
            case "LocalDateTime" -> new DateTimeSchema();
            case "Integer"       -> new IntegerSchema().format("int32");
            case "Long"          -> new IntegerSchema().format("int64");
            case "BigDecimal", "Double", "Float" -> new NumberSchema();
            case "Boolean"       -> new BooleanSchema();
            default              -> new StringSchema();
        };
    }

    private static Schema<?> intSchema() {
        return new IntegerSchema().format("int32");
    }

    private void applyToGetOp(Operation op, Schema<?> schema) {
        if (op.getParameters() != null)
            op.getParameters().removeIf(p -> "query".equals(p.getIn()));
        if (op.getParameters() == null) op.setParameters(new ArrayList<>());
        op.getParameters().add(new Parameter().name("searchConditions").in("query").required(true).schema(schema));
    }

    private void applyToPostOp(Operation op, Schema<?> schema) {
        op.setRequestBody(new RequestBody()
                .content(new Content().addMediaType("application/json", new MediaType().schema(schema))));
    }

    private static String snakeToCamel(String snake) {
        StringBuilder sb = new StringBuilder();
        boolean upper = false;
        for (char c : snake.toCharArray()) {
            if (c == '_') { upper = true; continue; }
            sb.append(upper ? Character.toUpperCase(c) : c);
            upper = false;
        }
        return sb.toString();
    }

    private void addIfPresent(Paths paths, String path, PathItem template, Consumer<PathItem> transform) {
        if (template == null) return;
        PathItem clone = clone(template);
        transform.accept(clone);
        paths.addPathItem(path, clone);
    }

    private PathItem clone(PathItem original) {
        try {
            return Json.mapper().readValue(Json.mapper().writeValueAsString(original), PathItem.class);
        } catch (Exception e) {
            throw new RuntimeException("Failed to clone PathItem", e);
        }
    }

    private void removeParam(PathItem item, String paramName) {
        operations(item).forEach(op -> {
            if (op.getParameters() != null)
                op.getParameters().removeIf(p -> paramName.equals(p.getName()));
        });
    }

    private List<Operation> operations(PathItem item) {
        List<Operation> ops = new ArrayList<>();
        if (item.getGet()    != null) ops.add(item.getGet());
        if (item.getPost()   != null) ops.add(item.getPost());
        if (item.getPut()    != null) ops.add(item.getPut());
        if (item.getDelete() != null) ops.add(item.getDelete());
        if (item.getPatch()  != null) ops.add(item.getPatch());
        return ops;
    }
}
