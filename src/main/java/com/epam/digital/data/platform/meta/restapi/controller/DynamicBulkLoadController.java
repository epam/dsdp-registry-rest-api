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

import com.epam.digital.data.platform.meta.restapi.audit.RegistryRestApiAuditFacade;
import com.epam.digital.data.platform.meta.restapi.registry.EntityDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.meta.restapi.service.DynamicBulkLoadService;
import com.epam.digital.data.platform.model.core.dto.EntityId;
import com.epam.digital.data.platform.model.core.dto.Request;
import com.epam.digital.data.platform.model.core.dto.RequestContext;
import com.epam.digital.data.platform.model.core.dto.SecurityContext;
import com.epam.digital.data.platform.restapi.core.annotation.HttpRequestContext;
import com.epam.digital.data.platform.restapi.core.annotation.HttpSecurityContext;
import com.epam.digital.data.platform.restapi.core.exception.NotFoundException;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@RestController
public class DynamicBulkLoadController {

    private final EntityRegistry registry;
    private final DynamicBulkLoadService bulkLoadService;
    private final RegistryRestApiAuditFacade auditFacade;

    public DynamicBulkLoadController(EntityRegistry registry,
                                     DynamicBulkLoadService bulkLoadService,
                                     RegistryRestApiAuditFacade auditFacade) {
        this.registry = registry;
        this.bulkLoadService = bulkLoadService;
        this.auditFacade = auditFacade;
    }

    @PostMapping("/{entity}/list")
    @ResponseStatus(HttpStatus.CREATED)
    @ApiResponse(responseCode = "201", description = "Entities created",
            content = @Content(array = @ArraySchema(schema = @Schema(implementation = EntityId.class))))
    public ResponseEntity<List<EntityId>> createList(
            @PathVariable String entity,
            @RequestBody Map<String, Object> body,
            @HttpRequestContext RequestContext context,
            @HttpSecurityContext SecurityContext securityContext) {

        EntityDefinition def = requireBulkEntity(entity);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> entities = (List<Map<String, Object>>) body.getOrDefault("entities", body.values().stream().findFirst().orElse(List.of()));
        Request<Map<String, Object>> request = buildRequest(null, context, securityContext);
        return ResponseEntity.status(HttpStatus.CREATED)
                             .body(bulkLoadService.createList(def, entities, request));
    }

    @PostMapping(value = "/{entity}/csv", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @ApiResponse(responseCode = "201", description = "Entities created",
            content = @Content(array = @ArraySchema(schema = @Schema(implementation = EntityId.class))))
    public ResponseEntity<List<EntityId>> createFromCsv(
            @PathVariable String entity,
            @RequestParam("file") MultipartFile file,
            @HttpRequestContext RequestContext context,
            @HttpSecurityContext SecurityContext securityContext) throws IOException {

        EntityDefinition def = requireBulkEntity(entity);
        Request<Map<String, Object>> request = buildRequest(null, context, securityContext);
        return ResponseEntity.status(HttpStatus.CREATED)
                             .body(bulkLoadService.createFromCsv(def, file.getInputStream(), request));
    }

    @PostMapping(value = "/{entity}/csv/validation", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<List<Map<String, Object>>> validateCsv(
            @PathVariable String entity,
            @RequestParam("file") MultipartFile file,
            @HttpRequestContext RequestContext context,
            @HttpSecurityContext SecurityContext securityContext) throws IOException {

        EntityDefinition def = requireBulkEntity(entity);
        return ResponseEntity.ok(bulkLoadService.validateCsv(def, file.getInputStream()));
    }

    @PostMapping(value = "/v2/{entity}/csv/validation", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<List<Map<String, Object>>> validateCsvV2(
            @PathVariable String entity,
            @RequestParam("file") MultipartFile file,
            @HttpRequestContext RequestContext context,
            @HttpSecurityContext SecurityContext securityContext) throws IOException {

        String tableName = entity.replace('-', '_');
        EntityDefinition def = registry.getEntity(tableName);
        if (def == null) {
            auditFacade.sendOperationNotFound(entity, "async-load");
            throw new NotFoundException("Entity not found: " + entity);
        }
        if (!def.isAsyncLoadEnabled()) {
            auditFacade.sendOperationNotFound(entity, "async-load");
            throw new NotFoundException("Async load not enabled for: " + entity);
        }
        return ResponseEntity.ok(bulkLoadService.validateCsv(def, file.getInputStream()));
    }

    private EntityDefinition requireBulkEntity(String entityPathSegment) {
        String tableName = entityPathSegment.replace('-', '_');
        EntityDefinition def = registry.getEntity(tableName);
        if (def == null) {
            auditFacade.sendOperationNotFound(entityPathSegment, "bulk-load");
            throw new NotFoundException("Entity not found: " + entityPathSegment);
        }
        if (!def.isBulkLoadEnabled()) {
            auditFacade.sendOperationNotFound(entityPathSegment, "bulk-load");
            throw new NotFoundException("Bulk load not enabled for: " + entityPathSegment);
        }
        return def;
    }

    private <T> Request<T> buildRequest(T payload, RequestContext context, SecurityContext securityContext) {
        var req = new Request<T>();
        req.setPayload(payload);
        req.setRequestContext(context);
        req.setSecurityContext(securityContext);
        return req;
    }
}
