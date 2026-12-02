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

package com.epam.digital.data.platform.meta.restapi.handler;

import com.epam.digital.data.platform.meta.restapi.registry.ColumnDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.meta.restapi.registry.RlsRule;
import com.epam.digital.data.platform.model.core.dto.Request;
import com.epam.digital.data.platform.restapi.core.queryhandler.AbstractQueryHandler;
import com.epam.digital.data.platform.restapi.core.service.JwtInfoProvider;
import com.epam.digital.data.platform.restapi.core.utils.JooqDataTypes;
import com.epam.digital.data.platform.restapi.core.utils.JwtClaimsUtils;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.SelectFieldOrAsterisk;
import org.jooq.impl.DSL;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public class DynamicQueryHandler extends AbstractQueryHandler<UUID, Map<String, Object>> {

    private final EntityDefinition entity;
    private final EntityRegistry registry;
    private final RowConverter rowConverter;

    public DynamicQueryHandler(EntityDefinition entity, EntityRegistry registry,
                               JwtInfoProvider jwtInfoProvider, DSLContext dslContext,
                               RowConverter rowConverter) {
        super(entity);
        this.context = dslContext;
        this.jwtInfoProvider = jwtInfoProvider;
        this.entity = entity;
        this.registry = registry;
        this.rowConverter = rowConverter;
    }

    @Override
    @SuppressWarnings("unchecked")
    public Class<Map<String, Object>> entityType() {
        return (Class) Map.class;
    }

    @Override
    public List<SelectFieldOrAsterisk> selectFields() {
        List<SelectFieldOrAsterisk> fields = new ArrayList<>();

        for (ColumnDefinition col : entity.getColumns()) {
            if (col.isFile() && col.isArray()) {
                fields.add(DSL.field(col.getName(), JooqDataTypes.FILE_ARRAY_DATA_TYPE));
            } else if (col.isFile()) {
                fields.add(DSL.field(col.getName(), JooqDataTypes.FILE_DATA_TYPE));
            } else if (col.isArray()) {
                fields.add(DSL.field(col.getName(), JooqDataTypes.ARRAY_DATA_TYPE));
            } else {
                fields.add(DSL.field(col.getName()));
            }
        }
        return fields;
    }

    @Override
    public Optional<Map<String, Object>> findById(Request<UUID> input) {
        try {
            UUID id = input.getPayload();
            Map<String, Object> row = context
                    .select(selectFields())
                    .from(DSL.table(entity.tableName()))
                    .where(DSL.field(entity.pkColumnName()).eq(id))
                    .and(getCommonCondition(input))
                    .fetchOneMap();
            return Optional.ofNullable(row).map(rowConverter::convertKeys);
        } catch (Exception e) {
            throw new com.epam.digital.data.platform.restapi.core.exception.SqlErrorException(
                    "Can not read from DB", e);
        }
    }

    @Override
    public Condition getCommonCondition(Request<UUID> input) {
        RlsRule rls = entity.getReadRlsRule();
        if (rls == null) return DSL.noCondition();
        return buildRlsCondition(rls, input);
    }

    private Condition buildRlsCondition(RlsRule rls, Request<UUID> input) {
        Condition condition = DSL.falseCondition();
        for (String val : JwtClaimsUtils.getAttributeValueAsStringList(
                jwtInfoProvider.getUserClaims(input), rls.getJwtAttribute())) {
            if (val.isEmpty()) continue;
            condition = condition.or(DSL.field(rls.getCheckColumn()).startsWith(val));
        }
        return condition;
    }

}
