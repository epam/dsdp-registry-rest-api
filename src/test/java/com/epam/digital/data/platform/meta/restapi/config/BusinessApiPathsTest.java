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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class BusinessApiPathsTest {

  @Test
  void shouldNormalizeBasePath() {
    assertEquals("/api/data-factory", new BusinessApiPaths("api/data-factory/").basePath());
    assertEquals("", new BusinessApiPaths(" / ").basePath());
    assertEquals("", new BusinessApiPaths(null).basePath());
  }

  @Test
  void shouldResolvePathBelowBasePath() {
    var paths = new BusinessApiPaths("/api/data-factory");

    assertEquals("/search/view", paths.relativePath(request("/api/data-factory/search/view")));
    assertEquals("/", paths.relativePath(request("/api/data-factory")));
    assertEquals("/api/data-factory/person", paths.path("/person"));
  }

  @Test
  void shouldNotResolvePathOutsideBasePath() {
    var paths = new BusinessApiPaths("/api/data-factory");

    assertNull(paths.relativePath(request("/search/view")));
    assertNull(paths.relativePath(request("/api/data-factoryX/person")));
    assertNull(paths.relativePath(request("/actuator/health")));
  }

  @Test
  void shouldKeepRootPathsWithoutBasePath() {
    var paths = new BusinessApiPaths("");

    assertEquals("/search/view", paths.relativePath(request("/search/view")));
    assertEquals("/person", paths.path("/person"));
  }

  private static MockHttpServletRequest request(String path) {
    var request = new MockHttpServletRequest("GET", path);
    request.setServletPath(path);
    return request;
  }
}
