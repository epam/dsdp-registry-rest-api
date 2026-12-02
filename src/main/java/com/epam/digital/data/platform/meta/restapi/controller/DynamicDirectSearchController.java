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
import com.epam.digital.data.platform.meta.restapi.handler.DynamicSearchHandler;
import com.epam.digital.data.platform.meta.restapi.handler.RowConverter;
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.meta.restapi.registry.SearchConditionDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.SearchConditionDefinition.PaginationType;
import com.epam.digital.data.platform.meta.restapi.service.DynamicSearchService;
import com.epam.digital.data.platform.model.core.dto.Request;
import com.epam.digital.data.platform.model.core.dto.RequestContext;
import com.epam.digital.data.platform.model.core.dto.SecurityContext;
import com.epam.digital.data.platform.model.core.search.SearchConditionPage;
import com.epam.digital.data.platform.restapi.core.annotation.HttpRequestContext;
import com.epam.digital.data.platform.restapi.core.annotation.HttpSecurityContext;
import com.epam.digital.data.platform.restapi.core.exception.NotFoundException;
import com.epam.digital.data.platform.restapi.core.service.JwtInfoProvider;
import org.jooq.DSLContext;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/**
 * Exposes search condition views at their direct path (e.g. GET /project-by-name-or-owner),
 * mirroring the generated rest-api which provides both /search/{view} and /{view} for each view.
 */
@RestController
public class DynamicDirectSearchController {

    private final EntityRegistry registry;
    private final JwtInfoProvider jwtInfoProvider;
    private final DSLContext dslContext;
    private final RegistryRestApiAuditFacade auditFacade;
    private final RowConverter rowConverter;

    public DynamicDirectSearchController(EntityRegistry registry, JwtInfoProvider jwtInfoProvider,
                                         DSLContext dslContext, RegistryRestApiAuditFacade auditFacade,
                                         RowConverter rowConverter) {
        this.registry = registry;
        this.jwtInfoProvider = jwtInfoProvider;
        this.dslContext = dslContext;
        this.auditFacade = auditFacade;
        this.rowConverter = rowConverter;
    }

    @Deprecated
    @GetMapping("/{view}")
    public ResponseEntity<?> searchDirect(
            @PathVariable String view,
            @RequestParam Map<String, String> params,
            @HttpRequestContext RequestContext context,
            @HttpSecurityContext SecurityContext securityContext) {

        String viewName = view.replace('-', '_') + "_v";
        SearchConditionDefinition def = registry.getSearchCondition(viewName);
        if (def == null) {
            def = registry.getSearchCondition(view.replace('-', '_'));
        }
        if (def == null) {
            auditFacade.sendViewNotFound(view);
            throw new NotFoundException("Search condition not found: " + view);
        }

        Map<String, Object> conditions = new HashMap<>(params);
        var handler = new DynamicSearchHandler(def, jwtInfoProvider, dslContext, registry, rowConverter);
        var service = new DynamicSearchService(handler);
        var req = new Request<Map<String, Object>>();
        req.setPayload(conditions);
        req.setRequestContext(context);
        req.setSecurityContext(securityContext);
        SearchConditionPage<Map<String, Object>> page = service.request(req);
        if (def.getPaginationType() == PaginationType.PAGE) {
            return ResponseEntity.ok(page);
        }
        return ResponseEntity.ok(page.getContent());
    }
}
