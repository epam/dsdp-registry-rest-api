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

package com.epam.digital.data.platform.meta.restapi.advice;

import com.epam.digital.data.platform.meta.restapi.registry.ColumnDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.meta.restapi.registry.SearchConditionDefinition;
import com.epam.digital.data.platform.model.core.dto.File;
import com.epam.digital.data.platform.model.core.dto.RequestContext;
import com.epam.digital.data.platform.model.core.search.SearchConditionPage;
import com.epam.digital.data.platform.restapi.core.config.FileProcessing;
import com.epam.digital.data.platform.restapi.core.service.FileService;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Moves files between S3/Ceph buckets for the dynamic Map-based API.
 * On writes (POST/PUT/PATCH): lowcode temp bucket → datafactory permanent bucket.
 * On reads (GET): datafactory permanent bucket → lowcode temp bucket.
 *
 * Uses EntityRegistry metadata to resolve file-type columns precisely,
 * avoiding false positives from arbitrary Map values.
 */
@Aspect
@Component
public class DynamicFileAspect {

    private static final Logger log = LoggerFactory.getLogger(DynamicFileAspect.class);

    private final EntityRegistry registry;
    private final FileService fileService;
    private final FileProcessing fileProcessing;

    public DynamicFileAspect(EntityRegistry registry, FileService fileService,
                              FileProcessing fileProcessing) {
        this.registry = registry;
        this.fileService = fileService;
        this.fileProcessing = fileProcessing;
    }

    @Before("execution(* com.epam.digital.data.platform.meta.restapi.controller.DynamicRestController.create(..)) ||" +
            "execution(* com.epam.digital.data.platform.meta.restapi.controller.DynamicRestController.update(..))")
    public void storeEntityFiles(JoinPoint jp) {
        if (!fileProcessing.isEnabled()) return;
        Object[] args = jp.getArgs();
        String instanceId = extractInstanceId(args);
        Map<String, Object> body = findArg(args, Map.class);
        if (body == null || instanceId == null) return;

        String name = normalizeSegment((String) args[0]);
        var def = registry.getEntity(name);
        if (def == null) return;

        storeFilesFromMap(instanceId, body, def.getFileColumns());
    }

    @Before("execution(* com.epam.digital.data.platform.meta.restapi.controller.DynamicPartialUpdateController.partialUpdate(..))")
    public void storePartialUpdateFiles(JoinPoint jp) {
        if (!fileProcessing.isEnabled()) return;
        Object[] args = jp.getArgs();
        String instanceId = extractInstanceId(args);
        Map<String, Object> body = findArg(args, Map.class);
        if (body == null || instanceId == null) return;

        String name = normalizeSegment((String) args[0]);
        var def = registry.getPartialUpdate(name);
        if (def == null) return;

        storeFilesFromMap(instanceId, body, def.getEntityDefinition().getFileColumns());
    }

    @Before("execution(* com.epam.digital.data.platform.meta.restapi.controller.DynamicNestedController.upsertNested(..))")
    public void storeNestedFiles(JoinPoint jp) {
        if (!fileProcessing.isEnabled()) return;
        Object[] args = jp.getArgs();
        String instanceId = extractInstanceId(args);
        Map<String, Object> body = findArg(args, Map.class);
        if (body == null || instanceId == null) return;

        String name = normalizeSegment((String) args[0]);
        var def = registry.getNestedOperation(name);
        if (def == null) return;

        Object parentData = getBySnakeOrCamelKey(body, def.getParentBodyKey());
        if (parentData instanceof Map<?, ?> parentMap) {
            storeFilesFromMap(instanceId, cast(parentMap), def.getParentEntity().getFileColumns());
        }

        for (var child : def.getChildren()) {
            Object childData = getBySnakeOrCamelKey(body, child.getBodyKey());
            var childFileCols = child.getEntityDefinition().getFileColumns();
            if (childData instanceof Map<?, ?> m) {
                storeFilesFromMap(instanceId, cast(m), childFileCols);
            } else if (childData instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof Map<?, ?> m) storeFilesFromMap(instanceId, cast(m), childFileCols);
                }
            }
        }
    }

    @AfterReturning(
        pointcut = "execution(* com.epam.digital.data.platform.meta.restapi.controller.DynamicRestController.getById(..))",
        returning = "result")
    public void retrieveEntityFiles(JoinPoint jp, Object result) {
        if (!fileProcessing.isEnabled()) return;
        if (!(result instanceof ResponseEntity<?> re) || re.getBody() == null) return;

        Object[] args = jp.getArgs();
        String instanceId = extractInstanceId(args);
        if (instanceId == null) return;

        String name = normalizeSegment((String) args[0]);
        var def = registry.getEntity(name);
        if (def == null || def.getFileColumns().isEmpty()) return;

        if (re.getBody() instanceof Map<?, ?> m) {
            retrieveFilesFromMap(instanceId, cast(m), def.getFileColumns());
        }
    }

    @AfterReturning(
        pointcut = "execution(* com.epam.digital.data.platform.meta.restapi.controller.DynamicSearchController.*(..)) ||" +
                   "execution(* com.epam.digital.data.platform.meta.restapi.controller.DynamicDirectSearchController.*(..))",
        returning = "result")
    public void retrieveSearchFiles(JoinPoint jp, Object result) {
        if (!fileProcessing.isEnabled()) return;
        if (!(result instanceof ResponseEntity<?> re) || re.getBody() == null) return;

        Object[] args = jp.getArgs();
        String instanceId = extractInstanceId(args);
        if (instanceId == null) return;

        String name = normalizeSegment((String) args[0]);
        List<ColumnDefinition> fileColumns = resolveSearchFileColumns(name);
        if (fileColumns.isEmpty()) return;

        Object body = re.getBody();
        if (body instanceof SearchConditionPage<?> page) {
            for (Object item : page.getContent()) {
                if (item instanceof Map<?, ?> m) retrieveFilesFromMap(instanceId, cast(m), fileColumns);
            }
        } else if (body instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) retrieveFilesFromMap(instanceId, cast(m), fileColumns);
            }
        }
    }

    private void storeFilesFromMap(String instanceId, Map<String, Object> body,
                                   List<ColumnDefinition> fileColumns) {
        for (var col : fileColumns) {
            Object value = getBySnakeOrCamelKey(body, col.getName());
            if (value instanceof Map<?, ?> fileMap) {
                File file = mapToFile(fileMap);
                if (file != null) {
                    log.debug("Storing file '{}' for column '{}'", file.getId(), col.getName());
                    fileService.store(instanceId, file);
                }
            } else if (col.isArray() && value instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof Map<?, ?> fileMap) {
                        File file = mapToFile(fileMap);
                        if (file != null) fileService.store(instanceId, file);
                    }
                }
            }
        }
    }

    private void retrieveFilesFromMap(String instanceId, Map<String, Object> row,
                                      List<ColumnDefinition> fileColumns) {
        for (var col : fileColumns) {
            Object value = getBySnakeOrCamelKey(row, col.getName());
            if (value instanceof File file) {
                log.debug("Retrieving file '{}' for column '{}'", file.getId(), col.getName());
                fileService.retrieve(instanceId, file);
            } else if (col.isArray() && value instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof File file) fileService.retrieve(instanceId, file);
                }
            }
        }
    }

    private List<ColumnDefinition> resolveSearchFileColumns(String name) {
        SearchConditionDefinition sc = registry.getSearchCondition(name + "_v");
        if (sc == null) sc = registry.getSearchCondition(name);
        if (sc != null) return sc.getColumns().stream().filter(ColumnDefinition::isFile).toList();
        return List.of();
    }

    private Object getBySnakeOrCamelKey(Map<?, ?> map, String snakeKey) {
        Object val = map.get(toCamelCase(snakeKey));
        return val != null ? val : map.get(snakeKey);
    }

    private File mapToFile(Map<?, ?> map) {
        Object id = map.get("id");
        if (id == null) return null;
        var file = new File();
        file.setId(id.toString());
        Object checksum = map.get("checksum");
        if (checksum != null) file.setChecksum(checksum.toString());
        return file;
    }

    private String normalizeSegment(String segment) {
        return segment.replace('-', '_');
    }

    private String extractInstanceId(Object[] args) {
        RequestContext ctx = findArg(args, RequestContext.class);
        return ctx != null ? ctx.getRootBusinessProcessInstanceId() : null;
    }

    @SuppressWarnings("unchecked")
    private <T> T findArg(Object[] args, Class<T> type) {
        for (Object arg : args) {
            if (type.isInstance(arg)) return (T) arg;
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> cast(Map<?, ?> m) {
        return (Map<String, Object>) m;
    }

    private String toCamelCase(String snakeCase) {
        if (snakeCase == null || !snakeCase.contains("_")) return snakeCase;
        var sb = new StringBuilder();
        boolean cap = false;
        for (char c : snakeCase.toCharArray()) {
            if (c == '_') { cap = true; }
            else { sb.append(cap ? Character.toUpperCase(c) : c); cap = false; }
        }
        return sb.toString();
    }
}
