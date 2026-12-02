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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.epam.digital.data.platform.meta.restapi.controller.PathPrefixProbeController;
import com.epam.digital.data.platform.meta.restapi.security.DynamicPermissionInterceptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

/** The real WebMvcConfig wiring: base path on business controllers only, interceptor on it. */
@SpringJUnitWebConfig(WebMvcConfigTest.Config.class)
class WebMvcConfigTest {

  @Autowired
  private WebApplicationContext context;
  @Autowired
  private DynamicPermissionInterceptor interceptor;

  private MockMvc mockMvc;

  @BeforeEach
  void setUp() throws Exception {
    reset(interceptor);
    when(interceptor.preHandle(any(), any(), any())).thenReturn(true);
    mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
  }

  @Test
  void businessControllerIsServedUnderBasePathOnly() throws Exception {
    mockMvc.perform(get("/api/data-factory/search/probe"))
        .andExpect(status().isOk())
        .andExpect(content().string("business"));
    mockMvc.perform(get("/search/probe")).andExpect(status().isNotFound());
  }

  @Test
  void permissionInterceptorRunsOnBusinessEndpoints() throws Exception {
    mockMvc.perform(get("/api/data-factory/search/probe")).andExpect(status().isOk());

    verify(interceptor).preHandle(any(), any(), any());
  }

  @Test
  void otherControllersStayAtRootWithoutPermissionInterceptor() throws Exception {
    mockMvc.perform(get("/actuator/probe"))
        .andExpect(status().isOk())
        .andExpect(content().string("root"));
    mockMvc.perform(get("/api/data-factory/actuator/probe")).andExpect(status().isNotFound());

    verify(interceptor, never()).preHandle(any(), any(), any());
  }

  @Configuration
  @EnableWebMvc
  @Import(WebMvcConfig.class)
  static class Config {

    @Bean
    BusinessApiPaths businessApiPaths() {
      return new BusinessApiPaths("/api/data-factory");
    }

    @Bean
    DynamicPermissionInterceptor dynamicPermissionInterceptor() {
      return mock(DynamicPermissionInterceptor.class);
    }

    @Bean
    PathPrefixProbeController pathPrefixProbeController() {
      return new PathPrefixProbeController();
    }

    @Bean
    RootProbeController rootProbeController() {
      return new RootProbeController();
    }
  }

  /** Outside the business controller package, like actuator or springdoc. */
  @RestController
  static class RootProbeController {

    @GetMapping("/actuator/probe")
    String probe() {
      return "root";
    }
  }
}
