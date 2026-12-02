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
import com.epam.digital.data.platform.meta.restapi.registry.PartialUpdateDefinition;
import com.epam.digital.data.platform.meta.restapi.service.DynamicWriteService;
import com.epam.digital.data.platform.model.core.dto.Request;
import com.epam.digital.data.platform.model.core.dto.RequestContext;
import com.epam.digital.data.platform.model.core.dto.SecurityContext;
import com.epam.digital.data.platform.restapi.core.annotation.HttpRequestContext;
import com.epam.digital.data.platform.restapi.core.annotation.HttpSecurityContext;
import com.epam.digital.data.platform.restapi.core.exception.NotFoundException;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/partial")
public class DynamicPartialUpdateController {

    private final EntityRegistry registry;
    private final DynamicWriteService writeService;
    private final RegistryRestApiAuditFacade auditFacade;

    public DynamicPartialUpdateController(EntityRegistry registry,
                                          DynamicWriteService writeService,
                                          RegistryRestApiAuditFacade auditFacade) {
        this.registry = registry;
        this.writeService = writeService;
        this.auditFacade = auditFacade;
    }

    @PatchMapping("/{operationName}/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "Entity partially updated")
    public ResponseEntity<Void> partialUpdate(
            @PathVariable String operationName,
            @PathVariable UUID id,
            @RequestBody Map<String, Object> body,
            @HttpRequestContext RequestContext context,
            @HttpSecurityContext SecurityContext securityContext) {

        PartialUpdateDefinition def = requirePartialUpdate(operationName);
        Map<String, Object> filtered = filterToAllowedColumns(def, body);
        var request = buildRequest(filtered, context, securityContext);
        writeService.update(def.getEntityDefinition(), id, filtered, request);
        return ResponseEntity.noContent().build();
    }

    private Map<String, Object> filterToAllowedColumns(PartialUpdateDefinition def,
                                                        Map<String, Object> body) {
        Map<String, Object> filtered = new LinkedHashMap<>();
        for (String col : def.getUpdatableColumns()) {
            if (body.containsKey(col)) {
                filtered.put(col, body.get(col));
            }
        }
        return filtered;
    }

    private PartialUpdateDefinition requirePartialUpdate(String operationPathSegment) {
        String opName = operationPathSegment.replace('-', '_');
        PartialUpdateDefinition def = registry.getPartialUpdate(opName);
        if (def == null) {
            auditFacade.sendOperationNotFound(operationPathSegment, "partial-update");
            throw new NotFoundException("Partial update operation not found: " + operationPathSegment);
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
