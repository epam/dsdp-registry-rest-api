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
import com.epam.digital.data.platform.meta.restapi.service.DynamicReadService;
import com.epam.digital.data.platform.meta.restapi.service.DynamicWriteService;
import com.epam.digital.data.platform.meta.restapi.handler.DynamicQueryHandler;
import com.epam.digital.data.platform.meta.restapi.handler.RowConverter;
import com.epam.digital.data.platform.model.core.dto.EntityId;
import com.epam.digital.data.platform.model.core.dto.Request;
import com.epam.digital.data.platform.model.core.dto.RequestContext;
import com.epam.digital.data.platform.model.core.dto.SecurityContext;
import com.epam.digital.data.platform.restapi.core.annotation.HttpRequestContext;
import com.epam.digital.data.platform.restapi.core.annotation.HttpSecurityContext;
import com.epam.digital.data.platform.restapi.core.exception.NotFoundException;
import com.epam.digital.data.platform.restapi.core.service.JwtInfoProvider;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.jooq.DSLContext;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
public class DynamicRestController {

    private final EntityRegistry registry;
    private final DynamicWriteService writeService;
    private final JwtInfoProvider jwtInfoProvider;
    private final DSLContext dslContext;
    private final RegistryRestApiAuditFacade auditFacade;
    private final RowConverter rowConverter;

    public DynamicRestController(EntityRegistry registry,
                                 DynamicWriteService writeService,
                                 JwtInfoProvider jwtInfoProvider,
                                 DSLContext dslContext,
                                 RegistryRestApiAuditFacade auditFacade,
                                 RowConverter rowConverter) {
        this.registry = registry;
        this.writeService = writeService;
        this.jwtInfoProvider = jwtInfoProvider;
        this.dslContext = dslContext;
        this.auditFacade = auditFacade;
        this.rowConverter = rowConverter;
    }

    private static final String UUID_REGEX =
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";

    @GetMapping("/{entity}/{id:" + UUID_REGEX + "}")
    public ResponseEntity<Map<String, Object>> getById(
            @PathVariable String entity,
            @PathVariable UUID id,
            @HttpRequestContext RequestContext context,
            @HttpSecurityContext SecurityContext securityContext) {

        EntityDefinition def = requireEntity(entity);
        var readService = new DynamicReadService(
                new DynamicQueryHandler(def, registry, jwtInfoProvider, dslContext, rowConverter));
        Map<String, Object> result = readService.request(
                buildRequest(id, context, securityContext));
        return ResponseEntity.ok(result);
    }

    @PostMapping("/{entity}")
    @ResponseStatus(HttpStatus.CREATED)
    @ApiResponse(responseCode = "201", description = "Entity created",
            content = @Content(schema = @Schema(implementation = EntityId.class)))
    public ResponseEntity<EntityId> create(
            @PathVariable String entity,
            @RequestBody Map<String, Object> body,
            @HttpRequestContext RequestContext context,
            @HttpSecurityContext SecurityContext securityContext) {

        EntityDefinition def = requireEntity(entity);
        EntityId id = writeService.create(def, body, buildRequest(body, context, securityContext));
        return ResponseEntity.status(HttpStatus.CREATED).body(id);
    }

    @PutMapping("/{entity}/{id:" + UUID_REGEX + "}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "Entity updated")
    public ResponseEntity<Void> update(
            @PathVariable String entity,
            @PathVariable UUID id,
            @RequestBody Map<String, Object> body,
            @HttpRequestContext RequestContext context,
            @HttpSecurityContext SecurityContext securityContext) {

        EntityDefinition def = requireEntity(entity);
        writeService.update(def, id, body, buildRequest(body, context, securityContext));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{entity}/{id:" + UUID_REGEX + "}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "Entity deleted")
    public ResponseEntity<Void> delete(
            @PathVariable String entity,
            @PathVariable UUID id,
            @HttpRequestContext RequestContext context,
            @HttpSecurityContext SecurityContext securityContext) {

        EntityDefinition def = requireEntity(entity);
        writeService.delete(def, id, buildRequest(null, context, securityContext));
        return ResponseEntity.noContent().build();
    }

    // ---- helpers ----

    private EntityDefinition requireEntity(String entityPathSegment) {
        String tableName = entityPathSegment.replace('-', '_');
        EntityDefinition def = registry.getEntity(tableName);
        if (def == null) {
            auditFacade.sendOperationNotFound(entityPathSegment, "read/write/delete");
            throw new NotFoundException("Entity not found: " + entityPathSegment);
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
