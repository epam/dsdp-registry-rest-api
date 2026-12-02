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

import com.epam.digital.data.platform.meta.restapi.config.BusinessApiPaths;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.epam.digital.data.platform.restapi.core.config.JwtProperties;
import com.epam.digital.data.platform.restapi.core.exception.MandatoryAccessTokenClaimMissingException;
import com.epam.digital.data.platform.restapi.core.exception.MandatoryHeaderMissingException;
import com.epam.digital.data.platform.restapi.core.utils.Header;
import com.epam.digital.data.platform.starter.audit.service.AuditService;
import com.epam.digital.data.platform.starter.security.dto.JwtClaimsDto;
import com.epam.digital.data.platform.starter.security.exception.JwtParsingException;
import com.epam.digital.data.platform.starter.security.jwt.TokenParser;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.Clock;
import java.util.List;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import com.epam.digital.data.platform.meta.restapi.audit.RegistryRestApiAuditFacade;

@ExtendWith(MockitoExtension.class)
class DynamicHeaderValidationFilterTest {

  private static final String ACCESS_TOKEN = "valid-token";
  private static final String INVALID_TOKEN = "invalid-token";

  @Mock
  private TokenParser tokenParser;

  @Mock
  private JwtProperties jwtProperties;

  @Mock
  private AuditService auditService;

  @Mock
  private Clock clock;

  private DynamicHeaderValidationFilter filter;

  private MockHttpServletResponse response;
  private FilterChain filterChain;

  @BeforeEach
  void setUp() {
    RegistryRestApiAuditFacade auditFacade = new RegistryRestApiAuditFacade(auditService, "test-filter", clock);
    filter = new DynamicHeaderValidationFilter(tokenParser, JsonMapper.builder().build(), jwtProperties, auditFacade, true, new BusinessApiPaths(""));
    response = new MockHttpServletResponse();
    filterChain = mock(FilterChain.class);
  }

  private MockHttpServletRequest buildRequest(String method, String uri) {
    MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
    request.setServletPath(uri);
    request.addHeader(Header.X_ACCESS_TOKEN.getHeaderName(), ACCESS_TOKEN);
    return request;
  }

  private void addModifyingHeaders(MockHttpServletRequest request) {
    request.addHeader("X-Digital-Signature", "signature");
    request.addHeader("X-Digital-Signature-Derived", "derived");
    request.addHeader("X-Source-System", "system");
    request.addHeader("X-Source-Application", "app");
    request.addHeader("X-Source-Business-Process", "process");
  }

  private void mockValidTokenWithoutMandatoryClaims() {
    when(tokenParser.parseClaims(ACCESS_TOKEN)).thenReturn(mock(JwtClaimsDto.class));
    when(jwtProperties.getMandatoryClaims()).thenReturn(List.of());
  }

  @Test
  void testPostRequestMissingMandatoryHeaders() throws ServletException, IOException {
    MockHttpServletRequest request = buildRequest("POST", "/test-entity");

    assertThrows(MandatoryHeaderMissingException.class,
        () -> filter.doFilterInternal(request, response, filterChain));

    verify(filterChain, never()).doFilter(any(), any());
    verify(auditService).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService).sendAudit(any());
  }

  @Test
  void testPostRequestWithAllMandatoryHeaders() throws ServletException, IOException {
    MockHttpServletRequest request = buildRequest("POST", "/test-entity");
    addModifyingHeaders(request);
    mockValidTokenWithoutMandatoryClaims();

    filter.doFilterInternal(request, response, filterChain);

    verify(filterChain, times(1)).doFilter(request, response);
  }

  @Test
  void testGetRequestDoesNotRequireMandatoryHeaders() throws ServletException, IOException {
    MockHttpServletRequest request = buildRequest("GET", "/test-entity/123");
    mockValidTokenWithoutMandatoryClaims();

    filter.doFilterInternal(request, response, filterChain);

    verify(filterChain, times(1)).doFilter(request, response);
  }

  @Test
  void testSearchPathsExemptFromMandatoryHeaders() throws ServletException, IOException {
    MockHttpServletRequest request = buildRequest("POST", "/search/view-name");
    mockValidTokenWithoutMandatoryClaims();

    filter.doFilterInternal(request, response, filterChain);

    verify(filterChain, times(1)).doFilter(request, response);
  }

  @Test
  void testSearchPathsUnderBasePathExemptFromMandatoryHeaders() throws ServletException, IOException {
    var prefixed = new DynamicHeaderValidationFilter(tokenParser, JsonMapper.builder().build(),
        jwtProperties, new RegistryRestApiAuditFacade(auditService, "test-filter", clock), true,
        new BusinessApiPaths("/api/data-factory"));
    MockHttpServletRequest request = buildRequest("POST", "/api/data-factory/search/view-name");
    mockValidTokenWithoutMandatoryClaims();

    prefixed.doFilterInternal(request, response, filterChain);

    verify(filterChain, times(1)).doFilter(request, response);
  }

  @Test
  void testPostUnderBasePathStillRequiresMandatoryHeaders() {
    var prefixed = new DynamicHeaderValidationFilter(tokenParser, JsonMapper.builder().build(),
        jwtProperties, new RegistryRestApiAuditFacade(auditService, "test-filter", clock), true,
        new BusinessApiPaths("/api/data-factory"));
    MockHttpServletRequest request = buildRequest("POST", "/api/data-factory/test-entity");

    assertThrows(MandatoryHeaderMissingException.class,
        () -> prefixed.doFilterInternal(request, response, filterChain));
  }

  @Test
  void testMissingMandatoryAccessTokenClaim() throws ServletException, IOException {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/test-entity/123");
    request.setServletPath("/test-entity/123");
    request.addHeader(Header.X_ACCESS_TOKEN.getHeaderName(), INVALID_TOKEN);

    when(tokenParser.parseClaims(INVALID_TOKEN)).thenThrow(new JwtParsingException("Invalid token"));
    when(jwtProperties.getMandatoryClaims()).thenReturn(List.of("sub"));

    assertThrows(MandatoryAccessTokenClaimMissingException.class,
        () -> filter.doFilterInternal(request, response, filterChain));

    verify(filterChain, never()).doFilter(any(), any());
    verify(auditService, times(2)).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService, times(2)).sendAudit(any());
  }

  @Test
  void testDeleteRequestMissingMandatoryHeaders() throws ServletException, IOException {
    MockHttpServletRequest request = buildRequest("DELETE", "/test-entity/123");

    assertThrows(MandatoryHeaderMissingException.class,
        () -> filter.doFilterInternal(request, response, filterChain));

    verify(filterChain, never()).doFilter(any(), any());
    verify(auditService).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService).sendAudit(any());
  }

  @Test
  void testPutRequestMissingMandatoryHeaders() throws ServletException, IOException {
    MockHttpServletRequest request = buildRequest("PUT", "/test-entity/123");

    assertThrows(MandatoryHeaderMissingException.class,
        () -> filter.doFilterInternal(request, response, filterChain));

    verify(filterChain, never()).doFilter(any(), any());
    verify(auditService).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService).sendAudit(any());
  }

  @Test
  void testPostRequestWithSignatureValidationDisabledDoesNotRequireSignatureHeaders()
      throws ServletException, IOException {
    RegistryRestApiAuditFacade auditFacade = new RegistryRestApiAuditFacade(auditService, "test-filter", clock);
    DynamicHeaderValidationFilter filterNoSig =
        new DynamicHeaderValidationFilter(tokenParser, JsonMapper.builder().build(), jwtProperties, auditFacade, false, new BusinessApiPaths(""));

    MockHttpServletRequest request = buildRequest("POST", "/test-entity");
    request.addHeader("X-Source-System", "system");
    request.addHeader("X-Source-Application", "app");
    request.addHeader("X-Source-Business-Process", "process");
    mockValidTokenWithoutMandatoryClaims();

    filterNoSig.doFilterInternal(request, response, filterChain);

    verify(filterChain, times(1)).doFilter(request, response);
  }

  @Test
  void testPatchRequestDoesNotRequireMandatoryHeaders() throws ServletException, IOException {
    MockHttpServletRequest request = buildRequest("PATCH", "/partial/operation/123");
    mockValidTokenWithoutMandatoryClaims();

    filter.doFilterInternal(request, response, filterChain);

    verify(filterChain, times(1)).doFilter(request, response);
  }
}