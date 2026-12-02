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

package com.epam.digital.data.platform.meta.restapi.service;

import com.epam.digital.data.platform.meta.restapi.registry.NestedChild;
import com.epam.digital.data.platform.meta.restapi.registry.NestedDefinition;
import com.epam.digital.data.platform.model.core.dto.EntityId;
import com.epam.digital.data.platform.model.core.dto.Request;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class DynamicNestedWriteService {

    private final DynamicWriteService writeService;

    public DynamicNestedWriteService(DynamicWriteService writeService) {
        this.writeService = writeService;
    }

    @Transactional
    public EntityId upsert(NestedDefinition def, Map<String, Object> body,
                           Request<Map<String, Object>> request) {
        // Extract parent payload
        @SuppressWarnings("unchecked")
        Map<String, Object> parentPayload = (Map<String, Object>) body.getOrDefault(
                def.getParentBodyKey(), body);

        // Upsert parent
        var parentRequest = copyRequest(request, parentPayload);
        EntityId parentId = writeService.upsert(def.getParentEntity(), parentPayload, parentRequest);

        // Remaining top-level fields (minus parent key) as fallback child payload
        Map<String, Object> bodyMinusParent = new HashMap<>(body);
        bodyMinusParent.remove(def.getParentBodyKey());

        // Upsert each child; track last child ID to return it
        EntityId lastChildId = null;
        for (NestedChild child : def.getChildren()) {
            Object childData = body.get(child.getBodyKey());
            if (childData == null) childData = bodyMinusParent;
            if (childData == null) continue;

            List<Map<String, Object>> childPayloads = toList(childData);
            for (Map<String, Object> childPayload : childPayloads) {
                Map<String, Object> withFk = new HashMap<>(childPayload);
                withFk.put(child.getFkColumnName(), parentId.getId().toString());
                var childRequest = copyRequest(request, withFk);
                lastChildId = writeService.upsert(child.getEntityDefinition(), withFk, childRequest);
            }
        }
        return lastChildId != null ? lastChildId : parentId;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> toList(Object data) {
        if (data instanceof Collection) {
            return (List<Map<String, Object>>) List.copyOf((Collection<?>) data);
        }
        return List.of((Map<String, Object>) data);
    }

    private Request<Map<String, Object>> copyRequest(Request<Map<String, Object>> src,
                                                      Map<String, Object> payload) {
        var req = new Request<Map<String, Object>>();
        req.setPayload(payload);
        req.setRequestContext(src.getRequestContext());
        req.setSecurityContext(src.getSecurityContext());
        return req;
    }
}
