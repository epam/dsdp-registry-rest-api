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
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.meta.restapi.registry.NestedDefinition;
import com.epam.digital.data.platform.meta.restapi.service.DynamicNestedWriteService;
import com.epam.digital.data.platform.model.core.dto.EntityId;
import com.epam.digital.data.platform.model.core.dto.Request;
import com.epam.digital.data.platform.model.core.dto.RequestContext;
import com.epam.digital.data.platform.model.core.dto.SecurityContext;
import com.epam.digital.data.platform.restapi.core.annotation.HttpRequestContext;
import com.epam.digital.data.platform.restapi.core.annotation.HttpSecurityContext;
import com.epam.digital.data.platform.restapi.core.exception.NotFoundException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/nested")
public class DynamicNestedController {

    private final EntityRegistry registry;
    private final DynamicNestedWriteService nestedWriteService;
    private final RegistryRestApiAuditFacade auditFacade;

    public DynamicNestedController(EntityRegistry registry,
                                   DynamicNestedWriteService nestedWriteService,
                                   RegistryRestApiAuditFacade auditFacade) {
        this.registry = registry;
        this.nestedWriteService = nestedWriteService;
        this.auditFacade = auditFacade;
    }

    @PutMapping("/{operationName}")
    public ResponseEntity<EntityId> upsertNested(
            @PathVariable String operationName,
            @RequestBody Map<String, Object> body,
            @HttpRequestContext RequestContext context,
            @HttpSecurityContext SecurityContext securityContext) {

        NestedDefinition def = requireNested(operationName);
        var request = buildRequest(body, context, securityContext);
        EntityId id = nestedWriteService.upsert(def, body, request);
        return ResponseEntity.ok(id);
    }

    private NestedDefinition requireNested(String operationPathSegment) {
        String opName = operationPathSegment.replace('-', '_');
        NestedDefinition def = registry.getNestedOperation(opName);
        if (def == null) {
            auditFacade.sendOperationNotFound(operationPathSegment, "nested-operation");
            throw new NotFoundException("Nested operation not found: " + operationPathSegment);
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
