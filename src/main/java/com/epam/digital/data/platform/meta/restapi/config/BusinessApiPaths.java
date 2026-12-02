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

import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Base path of the business endpoints (the controllers of {@link #CONTROLLER_PACKAGE}), from
 * {@code data-platform.api.base-path}. Actuator, OpenAPI and Swagger UI stay at the root, so only
 * the base path has to be published. Empty = business endpoints at the root.
 *
 * <p>Code that interprets a business request path (permissions, header rules, OpenAPI paths) must
 * work on {@link #relativePath} -- the path below the base path -- not on the raw servlet path.
 */
@Component
public class BusinessApiPaths {

    public static final String CONTROLLER_PACKAGE =
            "com.epam.digital.data.platform.meta.restapi.controller";

    private final String basePath;

    public BusinessApiPaths(@Value("${data-platform.api.base-path:}") String basePath) {
        this.basePath = normalize(basePath);
    }

    public String basePath() {
        return basePath;
    }

    /** {@code relative} (starting with "/") below the base path. */
    public String path(String relative) {
        return basePath + relative;
    }

    /** Path of the request below the base path, or null when the request is outside of it. */
    @Nullable
    public String relativePath(HttpServletRequest request) {
        String path = requestPath(request);
        if (basePath.isEmpty()) return path;
        if (path.equals(basePath)) return "/";
        return path.startsWith(basePath + "/") ? path.substring(basePath.length()) : null;
    }

    public static String requestPath(HttpServletRequest request) {
        String servletPath = request.getServletPath();
        String pathInfo = request.getPathInfo();
        if (pathInfo != null) {
            return (servletPath != null && !servletPath.isEmpty()) ? servletPath + pathInfo : pathInfo;
        }
        return servletPath != null ? servletPath : "";
    }

    private static String normalize(String path) {
        String trimmed = path == null ? "" : path.trim();
        while (trimmed.endsWith("/")) trimmed = trimmed.substring(0, trimmed.length() - 1);
        if (trimmed.isEmpty()) return "";
        return trimmed.startsWith("/") ? trimmed : "/" + trimmed;
    }
}
