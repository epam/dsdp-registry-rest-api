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

package com.epam.digital.data.platform.meta.restapi.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.mockito.ArgumentCaptor;
import com.epam.digital.data.platform.meta.restapi.audit.RegistryRestApiAuditFacade;
import com.epam.digital.data.platform.meta.restapi.registry.EntityDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.SequenceMapping;
import com.epam.digital.data.platform.model.core.dto.EntityId;
import com.epam.digital.data.platform.model.core.dto.Request;
import com.epam.digital.data.platform.restapi.core.commandhandler.model.DmlOperationArgs;
import com.epam.digital.data.platform.restapi.core.commandhandler.util.DmlOperationHandler;
import com.epam.digital.data.platform.restapi.core.converter.EntityConverter;
import com.epam.digital.data.platform.restapi.core.exception.NotFoundException;
import com.epam.digital.data.platform.restapi.core.exception.ProcedureErrorException;
import com.epam.digital.data.platform.restapi.core.service.JwtInfoProvider;
import com.epam.digital.data.platform.restapi.core.service.SequenceGenerator;
import com.epam.digital.data.platform.starter.audit.service.AuditService;
import com.epam.digital.data.platform.starter.security.dto.JwtClaimsDto;
import java.time.Clock;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DynamicWriteServiceTest {

  private static final String USER_ID = "user123";

  @Mock
  private DmlOperationHandler dmlOperationHandler;

  @Mock
  private EntityConverter<Map<String, Object>> entityConverter;

  @Mock
  private JwtInfoProvider jwtInfoProvider;

  @Mock
  private SequenceGenerator sequenceGenerator;

  @Mock
  private RegistryRestApiAuditFacade auditFacade;

  @Mock
  private AuditService auditService;

  @Mock
  private Clock clock;

  private DynamicWriteService writeService;

  private final Request<Map<String, Object>> request = new Request<>();
  private final JwtClaimsDto userClaims = mock(JwtClaimsDto.class);

  @BeforeEach
  void setUp() {
    RegistryRestApiAuditFacade auditFacadeInstance = new RegistryRestApiAuditFacade(auditService, "test-app", clock);
    writeService = new DynamicWriteService(
        dmlOperationHandler, entityConverter, jwtInfoProvider, sequenceGenerator, auditFacadeInstance);
  }

  private void mockJwtAndSysValues() {
    when(jwtInfoProvider.getUserClaims(request)).thenReturn(userClaims);
    when(jwtInfoProvider.resolveUserIdentifier(userClaims)).thenReturn(USER_ID);
    when(entityConverter.buildSysValues(USER_ID, request)).thenReturn(new HashMap<>());
  }

  private EntityDefinition mockEntity() {
    EntityDefinition entity = mock(EntityDefinition.class);
    when(entity.tableName()).thenReturn("test_table");
    return entity;
  }

  private Map<String, Object> payload(Object... keyValues) {
    Map<String, Object> map = new LinkedHashMap<>();
    for (int i = 0; i < keyValues.length; i += 2) {
      map.put((String) keyValues[i], keyValues[i + 1]);
    }
    return map;
  }

  @Test
  void testCreateConvertsKeysAndSimpleList() {
    EntityDefinition entity = mockEntity();
    when(entity.pkColumnName()).thenReturn("id");
    when(entity.getSequenceMappings()).thenReturn(List.of());
    mockJwtAndSysValues();
    when(dmlOperationHandler.save(any(DmlOperationArgs.class))).thenReturn(UUID.randomUUID().toString());

    writeService.create(entity, payload("firstName", "John", "tags", List.of("a", "b")), request);

    verify(dmlOperationHandler, times(1)).save(any(DmlOperationArgs.class));
  }

  @Test
  void testCreateConvertsCompositeList() {
    EntityDefinition entity = mockEntity();
    when(entity.pkColumnName()).thenReturn("id");
    when(entity.getSequenceMappings()).thenReturn(List.of());
    mockJwtAndSysValues();
    when(dmlOperationHandler.save(any(DmlOperationArgs.class))).thenReturn(UUID.randomUUID().toString());

    Map<String, Object> file = new LinkedHashMap<>();
    file.put("id", "f1");
    file.put("name", "doc.pdf");

    writeService.create(entity, payload("files", List.of(file)), request);

    verify(dmlOperationHandler, times(1)).save(any(DmlOperationArgs.class));
  }

  @Test
  void testCreateEntity() {
    UUID testId = UUID.randomUUID();
    EntityDefinition entity = mockEntity();
    when(entity.pkColumnName()).thenReturn("id");
    when(entity.getSequenceMappings()).thenReturn(List.of());
    mockJwtAndSysValues();
    when(dmlOperationHandler.save(any(DmlOperationArgs.class))).thenReturn(testId.toString());

    EntityId result = writeService.create(entity, payload("firstName", "John", "lastName", "Doe"), request);

    assertNotNull(result);
    assertEquals(testId, result.getId());
    verify(dmlOperationHandler, times(1)).save(any(DmlOperationArgs.class));
  }

  @Test
  void testCreateEntityDatabaseError() {
    EntityDefinition entity = mockEntity();
    when(entity.pkColumnName()).thenReturn("id");
    when(entity.getSequenceMappings()).thenReturn(List.of());
    mockJwtAndSysValues();
    doThrow(new RuntimeException("DB connection failed"))
        .when(dmlOperationHandler).save(any(DmlOperationArgs.class));

    assertThrows(RuntimeException.class, () -> 
        writeService.create(entity, payload("firstName", "John"), request));

    verify(auditService).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService).sendAudit(any());
  }

  @Test
  void testUpdateEntity() {
    UUID entityId = UUID.randomUUID();
    EntityDefinition entity = mockEntity();
    when(entity.pkColumnName()).thenReturn("id");
    mockJwtAndSysValues();

    writeService.update(entity, entityId, payload("firstName", "Jane"), request);

    verify(dmlOperationHandler, times(1)).update(any(DmlOperationArgs.class));
  }

  @Test
  void testUpdateEntityDatabaseError() {
    UUID entityId = UUID.randomUUID();
    EntityDefinition entity = mockEntity();
    when(entity.pkColumnName()).thenReturn("id");
    mockJwtAndSysValues();
    doThrow(new RuntimeException("Update failed"))
        .when(dmlOperationHandler).update(any(DmlOperationArgs.class));

    assertThrows(RuntimeException.class, () ->
        writeService.update(entity, entityId, payload("firstName", "Jane"), request));

    verify(auditService).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService).sendAudit(any());
  }

  @Test
  void testDeleteEntity() {
    UUID entityId = UUID.randomUUID();
    EntityDefinition entity = mockEntity();
    mockJwtAndSysValues();

    writeService.delete(entity, entityId, request);

    verify(dmlOperationHandler, times(1)).delete(any(DmlOperationArgs.class));
  }

  @Test
  void testDeleteEntityNotFound() {
    UUID entityId = UUID.randomUUID();
    EntityDefinition entity = mockEntity();
    mockJwtAndSysValues();
    doThrow(new ProcedureErrorException("There is no row in table"))
        .when(dmlOperationHandler).delete(any());

    assertThrows(NotFoundException.class, () -> writeService.delete(entity, entityId, request));

    verify(auditService).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService).sendAudit(any());
  }

  @Test
  void testDeleteRethrowsUnrelatedProcedureError() {
    UUID entityId = UUID.randomUUID();
    EntityDefinition entity = mockEntity();
    mockJwtAndSysValues();
    doThrow(new ProcedureErrorException("Some other DB error"))
        .when(dmlOperationHandler).delete(any());

    assertThrows(ProcedureErrorException.class, () -> writeService.delete(entity, entityId, request));

    verify(auditService).createContext(any(), any(), any(), any(), any(), any());
    verify(auditService).sendAudit(any());
  }

  @Test
  void testUpsertWithExistingId() {
    UUID entityId = UUID.randomUUID();
    EntityDefinition entity = mockEntity();
    when(entity.pkColumnName()).thenReturn("id");
    mockJwtAndSysValues();

    EntityId result = writeService.upsert(entity, payload("id", entityId, "name", "Updated"), request);

    assertEquals(entityId, result.getId());
    verify(dmlOperationHandler, times(1)).update(any(DmlOperationArgs.class));
  }

  @Test
  void testUpsertWithoutId() {
    UUID newId = UUID.randomUUID();
    EntityDefinition entity = mockEntity();
    when(entity.pkColumnName()).thenReturn("id");
    when(entity.getSequenceMappings()).thenReturn(List.of());
    mockJwtAndSysValues();
    when(dmlOperationHandler.save(any())).thenReturn(newId.toString());

    EntityId result = writeService.upsert(entity, payload("name", "New"), request);

    assertEquals(newId, result.getId());
    verify(dmlOperationHandler, times(1)).save(any(DmlOperationArgs.class));
  }

  @Test
  void testCreateWithSequenceMappingWithoutPattern() {
    UUID testId = UUID.randomUUID();
    EntityDefinition entity = mockEntity();
    when(entity.pkColumnName()).thenReturn("id");
    
    SequenceMapping seqMapping = new SequenceMapping("seq_column", "test_seq", null);
    when(entity.getSequenceMappings()).thenReturn(List.of(seqMapping));
    
    mockJwtAndSysValues();
    when(sequenceGenerator.nextValue("test_seq")).thenReturn(123L);
    when(dmlOperationHandler.save(any(DmlOperationArgs.class))).thenReturn(testId.toString());

    EntityId result = writeService.create(entity, payload("firstName", "John"), request);

    assertNotNull(result);
    assertEquals(testId, result.getId());
    verify(sequenceGenerator, times(1)).nextValue("test_seq");
    verify(dmlOperationHandler, times(1)).save(any(DmlOperationArgs.class));
  }

  @Test
  void testCreateWithSequenceMappingWithPattern() {
    UUID testId = UUID.randomUUID();
    EntityDefinition entity = mockEntity();
    when(entity.pkColumnName()).thenReturn("id");
    
    SequenceMapping seqMapping = new SequenceMapping("doc_number", "doc_seq", "{SEQ}");
    when(entity.getSequenceMappings()).thenReturn(List.of(seqMapping));
    
    mockJwtAndSysValues();
    when(sequenceGenerator.nextValue("doc_seq")).thenReturn(456L);
    when(dmlOperationHandler.save(any(DmlOperationArgs.class))).thenReturn(testId.toString());

    EntityId result = writeService.create(entity, payload("title", "Document"), request);

    assertNotNull(result);
    assertEquals(testId, result.getId());
    verify(sequenceGenerator, times(1)).nextValue("doc_seq");
    verify(dmlOperationHandler, times(1)).save(any(DmlOperationArgs.class));
  }

  @Test
  void testCreateWithMultipleSequenceMappings() {
    UUID testId = UUID.randomUUID();
    EntityDefinition entity = mockEntity();
    when(entity.pkColumnName()).thenReturn("id");
    
    SequenceMapping seqMapping1 = new SequenceMapping("column1", "seq1", null);
    SequenceMapping seqMapping2 = new SequenceMapping("column2", "seq2", "{SEQ}");
    when(entity.getSequenceMappings()).thenReturn(List.of(seqMapping1, seqMapping2));
    
    mockJwtAndSysValues();
    when(sequenceGenerator.nextValue("seq1")).thenReturn(100L);
    when(sequenceGenerator.nextValue("seq2")).thenReturn(200L);
    when(dmlOperationHandler.save(any(DmlOperationArgs.class))).thenReturn(testId.toString());

    EntityId result = writeService.create(entity, payload("name", "Test"), request);

    assertNotNull(result);
    assertEquals(testId, result.getId());
    verify(sequenceGenerator, times(1)).nextValue("seq1");
    verify(sequenceGenerator, times(1)).nextValue("seq2");
    verify(dmlOperationHandler, times(1)).save(any(DmlOperationArgs.class));
  }

  @Test
  void testCreateWithSequenceMappingPatternWithDateFormat() {
    UUID testId = UUID.randomUUID();
    EntityDefinition entity = mockEntity();
    when(entity.pkColumnName()).thenReturn("id");
    
    SequenceMapping seqMapping = new SequenceMapping("doc_code", "doc_seq", "{SEQ}-{yyyy-MM-dd}");
    when(entity.getSequenceMappings()).thenReturn(List.of(seqMapping));
    
    mockJwtAndSysValues();
    when(sequenceGenerator.nextValue("doc_seq")).thenReturn(789L);
    when(dmlOperationHandler.save(any(DmlOperationArgs.class))).thenReturn(testId.toString());

    EntityId result = writeService.create(entity, payload("name", "Doc"), request);

    assertNotNull(result);
    assertEquals(testId, result.getId());
    verify(sequenceGenerator, times(1)).nextValue("doc_seq");
    verify(dmlOperationHandler, times(1)).save(any(DmlOperationArgs.class));
  }

  @Test
  void testCreateWithSequenceMappingPatternWithInvalidDateFormat() {
    UUID testId = UUID.randomUUID();
    EntityDefinition entity = mockEntity();
    when(entity.pkColumnName()).thenReturn("id");
    
    SequenceMapping seqMapping = new SequenceMapping("code", "seq", "{SEQ}-{INVALID_FORMAT}");
    when(entity.getSequenceMappings()).thenReturn(List.of(seqMapping));
    
    mockJwtAndSysValues();
    when(sequenceGenerator.nextValue("seq")).thenReturn(555L);
    when(dmlOperationHandler.save(any(DmlOperationArgs.class))).thenReturn(testId.toString());

    EntityId result = writeService.create(entity, payload("name", "Test"), request);

    assertNotNull(result);
    assertEquals(testId, result.getId());
    verify(sequenceGenerator, times(1)).nextValue("seq");
    verify(dmlOperationHandler, times(1)).save(any(DmlOperationArgs.class));
  }

  @Test
  void testCreateConvertsSingleCompositeTypeToRecordLiteral() {
    EntityDefinition entity = mockEntity();
    when(entity.pkColumnName()).thenReturn("id");
    when(entity.getSequenceMappings()).thenReturn(List.of());
    mockJwtAndSysValues();
    when(dmlOperationHandler.save(any(DmlOperationArgs.class))).thenReturn(UUID.randomUUID().toString());

    Map<String, Object> fileMap = new LinkedHashMap<>();
    fileMap.put("id", "9cbc66ac-f43a-420d-bd51-f28cc1443ca7");
    fileMap.put("checksum", "abc123");

    writeService.create(entity, payload("statusChangeFile", fileMap), request);

    ArgumentCaptor<DmlOperationArgs> captor = ArgumentCaptor.forClass(DmlOperationArgs.class);
    verify(dmlOperationHandler).save(captor.capture());
    Object serialized = captor.getValue().getBusinessValues().get("status_change_file");
    assertEquals("(9cbc66ac-f43a-420d-bd51-f28cc1443ca7,abc123)", serialized);
  }

  @Test
  void testUpdateConvertsSingleCompositeTypeToRecordLiteral() {
    UUID entityId = UUID.randomUUID();
    EntityDefinition entity = mockEntity();
    when(entity.pkColumnName()).thenReturn("id");
    mockJwtAndSysValues();

    Map<String, Object> fileMap = new LinkedHashMap<>();
    fileMap.put("id", "201c8c2f-580c-4057-b63f-d4477e6cdf8e");
    fileMap.put("checksum", "9f2311d2");

    writeService.update(entity, entityId, payload("statusChangeFile", fileMap), request);

    ArgumentCaptor<DmlOperationArgs> captor = ArgumentCaptor.forClass(DmlOperationArgs.class);
    verify(dmlOperationHandler).update(captor.capture());
    Object serialized = captor.getValue().getBusinessValues().get("status_change_file");
    assertEquals("(201c8c2f-580c-4057-b63f-d4477e6cdf8e,9f2311d2)", serialized);
  }

  @Test
  void testCreateConvertsSingleCompositeTypeWithNullFieldToEmptyString() {
    EntityDefinition entity = mockEntity();
    when(entity.pkColumnName()).thenReturn("id");
    when(entity.getSequenceMappings()).thenReturn(List.of());
    mockJwtAndSysValues();
    when(dmlOperationHandler.save(any(DmlOperationArgs.class))).thenReturn(UUID.randomUUID().toString());

    Map<String, Object> fileMap = new LinkedHashMap<>();
    fileMap.put("id", "some-uuid");
    fileMap.put("checksum", null);

    writeService.create(entity, payload("attachedFile", fileMap), request);

    ArgumentCaptor<DmlOperationArgs> captor = ArgumentCaptor.forClass(DmlOperationArgs.class);
    verify(dmlOperationHandler).save(captor.capture());
    Object serialized = captor.getValue().getBusinessValues().get("attached_file");
    assertEquals("(some-uuid,)", serialized);
  }

  @Test
  void testCreateWithSequenceMappingPatternMultipleDateTokens() {
    UUID testId = UUID.randomUUID();
    EntityDefinition entity = mockEntity();
    when(entity.pkColumnName()).thenReturn("id");
    
   SequenceMapping seqMapping = new SequenceMapping("invoice_no", "inv_seq", "INV-{yyyy}-{MM}-{SEQ}");
    when(entity.getSequenceMappings()).thenReturn(List.of(seqMapping));
    
    mockJwtAndSysValues();
    when(sequenceGenerator.nextValue("inv_seq")).thenReturn(1001L);
    when(dmlOperationHandler.save(any(DmlOperationArgs.class))).thenReturn(testId.toString());

    EntityId result = writeService.create(entity, payload("amount", "100.00"), request);

    assertNotNull(result);
    assertEquals(testId, result.getId());
    verify(sequenceGenerator, times(1)).nextValue("inv_seq");
    verify(dmlOperationHandler, times(1)).save(any(DmlOperationArgs.class));
  }
}