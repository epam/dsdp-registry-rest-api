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

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

  private static final String X_ACCESS_TOKEN = "X-Access-Token";

  private final BusinessApiPaths apiPaths;

  public OpenApiConfig(BusinessApiPaths apiPaths) {
    this.apiPaths = apiPaths;
  }

    @Bean
    public OpenAPI customOpenAPI() {
        return new OpenAPI()
            .addSecurityItem(new SecurityRequirement().addList(X_ACCESS_TOKEN))
            .components(new io.swagger.v3.oas.models.Components()
                .addSecuritySchemes(X_ACCESS_TOKEN,
                    new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER)
                        .name(X_ACCESS_TOKEN)));
    }

    @Bean
    public GroupedOpenApi allGroup() {
        return GroupedOpenApi.builder().group("all").pathsToMatch(apiPaths.path("/**")).build();
    }

    @Bean
    public GroupedOpenApi crudGroup() {
        return GroupedOpenApi.builder()
                .group("crud")
                .pathsToMatch(apiPaths.path("/**"))
                .pathsToExclude(apiPaths.path("/search/**"), apiPaths.path("/enum/**"),
                        apiPaths.path("/nested/**"), apiPaths.path("/partial/**"))
                .build();
    }

    @Bean
    public GroupedOpenApi searchGroup() {
        return GroupedOpenApi.builder().group("search").pathsToMatch(apiPaths.path("/search/**")).build();
    }

    @Bean
    public GroupedOpenApi enumGroup() {
        return GroupedOpenApi.builder().group("enum").pathsToMatch(apiPaths.path("/enum/**")).build();
    }

    @Bean
    public GroupedOpenApi nestedGroup() {
        return GroupedOpenApi.builder().group("nested").pathsToMatch(apiPaths.path("/nested/**")).build();
    }

    @Bean
    public GroupedOpenApi partialGroup() {
        return GroupedOpenApi.builder().group("partial").pathsToMatch(apiPaths.path("/partial/**")).build();
    }
}
