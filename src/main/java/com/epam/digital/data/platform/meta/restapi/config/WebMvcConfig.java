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

import com.epam.digital.data.platform.meta.restapi.security.DynamicPermissionInterceptor;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerTypePredicate;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final BusinessApiPaths apiPaths;
    @Nullable
    private final DynamicPermissionInterceptor permissionInterceptor;

    public WebMvcConfig(BusinessApiPaths apiPaths,
            @Autowired(required = false) DynamicPermissionInterceptor permissionInterceptor) {
        this.apiPaths = apiPaths;
        this.permissionInterceptor = permissionInterceptor;
    }

    @Override
    public void configurePathMatch(PathMatchConfigurer configurer) {
        if (!apiPaths.basePath().isEmpty()) {
            configurer.addPathPrefix(apiPaths.basePath(),
                    HandlerTypePredicate.forBasePackage(BusinessApiPaths.CONTROLLER_PACKAGE));
        }
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        if (permissionInterceptor != null) {
            registry.addInterceptor(permissionInterceptor)
                    .addPathPatterns(apiPaths.path("/**"))
                    .excludePathPatterns("/actuator/**", "/openapi/**", "/swagger-ui/**",
                            "/v3/api-docs/**");
        }
    }
}
