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
import com.epam.digital.data.platform.meta.restapi.registry.EnumDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.restapi.core.exception.NotFoundException;
import com.epam.digital.data.platform.restapi.core.model.EnumLabel;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collection;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/enum")
public class DynamicEnumController {

    private final EntityRegistry registry;
    private final RegistryRestApiAuditFacade auditFacade;

    public DynamicEnumController(EntityRegistry registry, RegistryRestApiAuditFacade auditFacade) {
        this.registry = registry;
        this.auditFacade = auditFacade;
    }

    @GetMapping("/{type}")
    public ResponseEntity<Collection<EnumLabel>> getAll(@PathVariable String type) {
        EnumDefinition def = requireEnum(type);
        Collection<EnumLabel> labels = def.getLabels().entrySet().stream()
                .map(e -> new EnumLabel(e.getKey(), e.getValue()))
                .collect(Collectors.toList());
        return ResponseEntity.ok(labels);
    }

    @GetMapping("/{type}/{value}")
    public ResponseEntity<EnumLabel> getOne(@PathVariable String type, @PathVariable String value) {
        EnumDefinition def = requireEnum(type);
        String label = def.getLabels().get(value);
        if (label == null) {
            auditFacade.sendOperationNotFound("enum", type + "/" + value);
            throw new NotFoundException("Enum value not found: " + value);
        }
        return ResponseEntity.ok(new EnumLabel(value, label));
    }

    private EnumDefinition requireEnum(String typePathSegment) {
        String typeName = typePathSegment.replace('-', '_');
        EnumDefinition def = registry.getEnum(typeName);
        if (def == null) {
            auditFacade.sendViewNotFound(typePathSegment);
            throw new NotFoundException("Enum type not found: " + typePathSegment);
        }
        return def;
    }
}
