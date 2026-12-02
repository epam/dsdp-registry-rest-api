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

package com.epam.digital.data.platform.meta.restapi.filter;

import com.epam.digital.data.platform.meta.restapi.audit.RegistryRestApiAuditFacade;
import com.epam.digital.data.platform.meta.restapi.config.BusinessApiPaths;
import com.epam.digital.data.platform.restapi.core.config.JwtProperties;
import com.epam.digital.data.platform.restapi.core.exception.MandatoryAccessTokenClaimMissingException;
import com.epam.digital.data.platform.restapi.core.exception.MandatoryHeaderMissingException;
import com.epam.digital.data.platform.restapi.core.filter.FiltersOrder;
import com.epam.digital.data.platform.restapi.core.utils.Header;
import com.epam.digital.data.platform.starter.security.dto.JwtClaimsDto;
import com.epam.digital.data.platform.starter.security.exception.JwtParsingException;
import com.epam.digital.data.platform.starter.security.jwt.TokenParser;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Enforces mandatory platform headers for all entity endpoints.
 *
 * Generated rest-api uses an include-list (data-platform.web.filters.include) because entity paths
 * are known at build time. Here paths are discovered at runtime, so we invert the logic: validate
 * all paths except known infrastructure endpoints (actuator, OpenAPI, Swagger UI).
 *
 * Not active under the local profile — developers can call the API without headers.
 */
@Component
@Profile("!local")
@Order(FiltersOrder.HEADER_VALIDATION_FILTER)
public class DynamicHeaderValidationFilter extends OncePerRequestFilter {

  private static final List<String> MODIFYING_METHODS = List.of("POST", "PUT", "DELETE");

  private static final List<String> MANDATORY_MODIFYING_HEADERS = List.of(
      Header.X_SOURCE_SYSTEM.getHeaderName(),
      Header.X_SOURCE_APPLICATION.getHeaderName(),
      Header.X_SOURCE_BUSINESS_PROCESS.getHeaderName()
  );

  private static final List<String> SIGNATURE_HEADERS = List.of(
      Header.X_DIGITAL_SIGNATURE.getHeaderName(),
      Header.X_DIGITAL_SIGNATURE_DERIVED.getHeaderName()
  );

  private static final AntPathMatcher ANT_PATH_MATCHER = new AntPathMatcher();

  private static final List<String> EXCLUDED_PATHS = List.of(
      "/actuator/**",
      "/openapi",
      "/v3/api-docs/**",
      "/swagger-ui/**",
      "/webjars/**"
  );

  private static final List<String> SEARCH_PATHS = List.of(
      "/search/**"
  );

  private final TokenParser tokenParser;
  private final JsonMapper objectMapper;
  private final JwtProperties jwtProperties;
  private final RegistryRestApiAuditFacade auditFacade;
  private final boolean signatureValidationEnabled;
  private final BusinessApiPaths apiPaths;

  public DynamicHeaderValidationFilter(TokenParser tokenParser, JsonMapper objectMapper,
      JwtProperties jwtProperties, RegistryRestApiAuditFacade auditFacade,
      @Value("${data-platform.signature.validation.enabled}") boolean signatureValidationEnabled,
      BusinessApiPaths apiPaths) {
    this.tokenParser = tokenParser;
    this.objectMapper = objectMapper;
    this.jwtProperties = jwtProperties;
    this.auditFacade = auditFacade;
    this.signatureValidationEnabled = signatureValidationEnabled;
    this.apiPaths = apiPaths;
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    String path = BusinessApiPaths.requestPath(request);
    return EXCLUDED_PATHS.stream().anyMatch(pattern -> ANT_PATH_MATCHER.match(pattern, path));
  }

  @Override
  protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
      FilterChain filterChain) throws ServletException, IOException {
    validateModifyingHeaders(request);
    validateAccessTokenClaims(request);
    filterChain.doFilter(request, response);
  }

  private void validateModifyingHeaders(HttpServletRequest request) {
    if (!MODIFYING_METHODS.contains(request.getMethod().toUpperCase())) {
      return;
    }
    // SEARCH_PATHS are business paths: matched below the base path.
    String path = apiPaths.relativePath(request);
    if (path != null && SEARCH_PATHS.stream().anyMatch(pattern -> ANT_PATH_MATCHER.match(pattern, path))) {
      return;
    }
    var missed = Stream.concat(
            MANDATORY_MODIFYING_HEADERS.stream(),
            signatureValidationEnabled ? SIGNATURE_HEADERS.stream() : Stream.empty()
        )
        .filter(header -> request.getHeader(header) == null)
        .toList();
    if (!missed.isEmpty()) {
      auditFacade.sendRequestValidationError("Missing mandatory headers: " + String.join(", ", missed));
      throw new MandatoryHeaderMissingException(missed);
    }
  }

  private void validateAccessTokenClaims(HttpServletRequest request) {
    JwtClaimsDto claims;
    try {
      claims = tokenParser.parseClaims(request.getHeader(Header.X_ACCESS_TOKEN.getHeaderName()));
    } catch (JwtParsingException e) {
      auditFacade.sendJwtParseError("Failed to parse JWT: " + e.getMessage());
      claims = new JwtClaimsDto();
    }
    Map<String, Object> claimsMap = objectMapper.convertValue(claims, new TypeReference<>() {});
    var missed = jwtProperties.getMandatoryClaims().stream()
        .filter(claim -> {
          Object value = claimsMap.get(claim);
          return value == null || StringUtils.isBlank(Objects.toString(value, null));
        })
        .toList();
    if (!missed.isEmpty()) {
      auditFacade.sendRequestValidationError("Missing mandatory JWT claims: " + String.join(", ", missed));
      throw new MandatoryAccessTokenClaimMissingException(missed);
    }
  }
}
