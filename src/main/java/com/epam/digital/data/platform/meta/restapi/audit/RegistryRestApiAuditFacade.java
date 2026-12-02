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

package com.epam.digital.data.platform.meta.restapi.audit;

import static com.epam.digital.data.platform.meta.restapi.audit.RegistryRestApiAuditEventName.DATABASE_ERROR;
import static com.epam.digital.data.platform.meta.restapi.audit.RegistryRestApiAuditEventName.ENTITY_NOT_FOUND;
import static com.epam.digital.data.platform.meta.restapi.audit.RegistryRestApiAuditEventName.JWT_PARSE_ERROR;
import static com.epam.digital.data.platform.meta.restapi.audit.RegistryRestApiAuditEventName.OPERATION_NOT_FOUND;
import static com.epam.digital.data.platform.meta.restapi.audit.RegistryRestApiAuditEventName.REQUEST_VALIDATION_ERROR;
import static com.epam.digital.data.platform.meta.restapi.audit.RegistryRestApiAuditEventName.VIEW_NOT_FOUND;

import com.epam.digital.data.platform.starter.audit.model.AuditSourceInfo;
import com.epam.digital.data.platform.starter.audit.model.EventType;
import com.epam.digital.data.platform.starter.audit.model.Status;
import com.epam.digital.data.platform.starter.audit.model.Step;
import com.epam.digital.data.platform.starter.audit.service.AbstractAuditFacade;
import com.epam.digital.data.platform.starter.audit.service.AuditService;
import java.time.Clock;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

/**
 * Registry REST API audit facade for logging audit events related to REST operations and errors.
 */
public class RegistryRestApiAuditFacade extends AbstractAuditFacade {

  private static final Logger log = LoggerFactory.getLogger(RegistryRestApiAuditFacade.class);

  private static final String MDC_TRACE_ID_HEADER = "traceId";
  private static final String KEY_FAILURE_REASON = "failureReason";
  private static final String KEY_ENTITY_NAME = "entityName";
  private static final String KEY_VIEW_NAME = "viewName";
  private static final String KEY_OPERATION_NAME = "operationName";
  private static final String KEY_ENTITY_ID = "entityId";
  private static final String KEY_EXCEPTION_TYPE = "exceptionType";

  private final String sourceSystem;

  public RegistryRestApiAuditFacade(AuditService auditService, String appName, Clock clock) {
    super(auditService, appName, clock);
    this.sourceSystem = appName;
  }

  /**
   * Audit view not found error.
   */
  public void sendViewNotFound(String viewName) {
    doSend(EventType.SECURITY_EVENT, VIEW_NOT_FOUND, Step.BEFORE,
        Status.FAILURE.name(),
        Map.of(
            KEY_VIEW_NAME, viewName,
            KEY_FAILURE_REASON, "View not found"));
  }

  /**
   * Audit operation not found error.
   */
  public void sendOperationNotFound(String entityName, String operationName) {
    doSend(EventType.SECURITY_EVENT, OPERATION_NOT_FOUND, Step.BEFORE,
        Status.FAILURE.name(),
        Map.of(
            KEY_ENTITY_NAME, entityName,
            KEY_OPERATION_NAME, operationName,
            KEY_FAILURE_REASON, "Operation is not available"));
  }

  /**
   * Audit request validation error.
   */
  public void sendRequestValidationError(String validationError) {
    doSend(EventType.SECURITY_EVENT, REQUEST_VALIDATION_ERROR, Step.BEFORE,
        Status.FAILURE.name(),
        Map.of(KEY_FAILURE_REASON, validationError));
  }

  /**
   * Audit JWT parsing error.
   */
  public void sendJwtParseError(String errorMessage) {
    doSend(EventType.SECURITY_EVENT, JWT_PARSE_ERROR, Step.BEFORE,
        Status.FAILURE.name(),
        Map.of(KEY_FAILURE_REASON, errorMessage));
  }

  /**
   * Audit entity not found error.
   */
  public void sendEntityNotFound(String entityName, String entityId) {
    doSend(EventType.SECURITY_EVENT, ENTITY_NOT_FOUND, Step.AFTER,
        Status.FAILURE.name(),
        Map.of(
            KEY_ENTITY_NAME, entityName,
            KEY_ENTITY_ID, entityId,
            KEY_FAILURE_REASON, "Entity not found"));
  }

  /**
   * Audit database error.
   */
  public void sendDatabaseError(String operationType, String errorMessage, String exceptionType) {
    doSend(EventType.SYSTEM_EVENT, DATABASE_ERROR, Step.AFTER,
        Status.FAILURE.name(),
        Map.of(
            "operationType", operationType,
            KEY_EXCEPTION_TYPE, exceptionType,
            KEY_FAILURE_REASON, errorMessage));
  }

  /**
   * Internal method to send audit event.
   */
  private void doSend(EventType eventType, String eventName, Step step, String status,
                      Map<String, String> details) {
    try {
      var context = auditService.createContext(
          eventName,
          step.name(),
          null, null, null,
          status);
      context.putAll(details);

      var sourceInfo = AuditSourceInfo.AuditSourceInfoBuilder
          .anAuditSourceInfo()
          .system(sourceSystem)
          .build();

      var auditEvent = createBaseAuditEvent(
          eventType, eventName, Objects.requireNonNullElse(MDC.get(MDC_TRACE_ID_HEADER), "unknown"))
          .setSourceInfo(sourceInfo)
          .setContext(context)
          .build();

      auditService.sendAudit(auditEvent);

      log.debug("Audit event sent: type={}, name={}, status={}", eventType, eventName, status);
    } catch (Exception e) {
      log.error("Failed to send audit event: {} — {}", eventName, e.getMessage(), e);
    }
  }
}

