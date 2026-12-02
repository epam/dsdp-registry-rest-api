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

import com.epam.digital.data.platform.starter.audit.model.AuditEvent;
import com.epam.digital.data.platform.starter.audit.service.AuditService;
import tools.jackson.databind.json.JsonMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Profile("local")
@Configuration
public class LocalConfig {

    @Bean
    public OncePerRequestFilter localJwtFilter(JsonMapper objectMapper) {
        return new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request,
                                            HttpServletResponse response,
                                            FilterChain chain) throws ServletException, IOException {
                String token = request.getHeader("X-Access-Token");
                if (token != null && token.contains(".")) {
                    try {
                        String[] parts = token.split("\\.");
                        if (parts.length >= 2) {
                            byte[] decoded = Base64.getUrlDecoder().decode(pad(parts[1]));
                            @SuppressWarnings("unchecked")
                            Map<String, Object> payload = objectMapper.readValue(decoded, Map.class);
                            List<SimpleGrantedAuthority> authorities = extractRoles(payload).stream()
                                    .map(SimpleGrantedAuthority::new)
                                    .collect(Collectors.toList());
                            Object sub = payload.getOrDefault("sub", "local-user");
                            SecurityContextHolder.getContext().setAuthentication(
                                    new UsernamePasswordAuthenticationToken(sub, null, authorities));
                        }
                    } catch (Exception ignored) {}
                }
                chain.doFilter(request, response);
            }

            @SuppressWarnings("unchecked")
            private List<String> extractRoles(Map<String, Object> payload) {
                Object ra = payload.get("realm_access");
                if (ra instanceof Map) {
                    Object roles = ((Map<?, ?>) ra).get("roles");
                    if (roles instanceof List) {
                        return ((List<?>) roles).stream().map(Object::toString).collect(Collectors.toList());
                    }
                }
                return Collections.emptyList();
            }

            private String pad(String s) {
                int r = s.length() % 4;
                return r == 0 ? s : s + "=".repeat(4 - r);
            }
        };
    }

    @Bean
    @Primary
    public AuditService auditService() {
        return new AuditService(null, null) {
            @Override
            public void sendAudit(AuditEvent event) {
            }

            @Override
            public Map<String, Object> createContext(
                    String action, String step, String tableName,
                    String rowId, Set<String> fields, String result) {
                return Collections.emptyMap();
            }
        };
    }
}
