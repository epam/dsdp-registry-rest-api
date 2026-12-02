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

import com.epam.digital.data.platform.meta.restapi.exception.MissingRequiredColumnsException;
import com.epam.digital.data.platform.meta.restapi.registry.ColumnDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.EntityRegistry;
import com.epam.digital.data.platform.meta.restapi.registry.FilterColumn;
import com.epam.digital.data.platform.meta.restapi.registry.FilterColumn.FilterType;
import com.epam.digital.data.platform.restapi.core.utils.JooqDataTypes;
import com.epam.digital.data.platform.meta.restapi.registry.RlsRule;
import com.epam.digital.data.platform.meta.restapi.registry.SearchConditionDefinition;
import com.epam.digital.data.platform.meta.restapi.registry.SearchConditionDefinition.PaginationType;
import com.epam.digital.data.platform.model.core.dto.Request;
import com.epam.digital.data.platform.model.core.search.SearchConditionPage;
import com.epam.digital.data.platform.restapi.core.exception.SqlErrorException;
import com.epam.digital.data.platform.restapi.core.searchhandler.AbstractSearchHandler;
import com.epam.digital.data.platform.restapi.core.service.JwtInfoProvider;
import com.epam.digital.data.platform.restapi.core.utils.JwtClaimsUtils;
import com.epam.digital.data.platform.restapi.core.utils.PageableUtils;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.SelectFieldOrAsterisk;
import org.jooq.impl.DSL;
import org.jooq.impl.SQLDataType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public class DynamicSearchHandler extends AbstractSearchHandler<Map<String, Object>, Map<String, Object>> {

    private final SearchConditionDefinition def;
    private final JwtInfoProvider jwtInfoProvider;
    private final EntityRegistry registry;
    private final RowConverter rowConverter;

    public DynamicSearchHandler(SearchConditionDefinition def, JwtInfoProvider jwtInfoProvider,
                               DSLContext dslContext, EntityRegistry registry, RowConverter rowConverter) {
        this.def = def;
        this.jwtInfoProvider = jwtInfoProvider;
        this.context = dslContext;
        this.registry = registry;
        this.rowConverter = rowConverter;
    }

    @Override
    @SuppressWarnings("unchecked")
    protected Class<Map<String, Object>> entityType() {
        return (Class) Map.class;
    }

    @Override
    protected String tableName() {
        return def.getViewName();
    }

    @Override
    protected List<SelectFieldOrAsterisk> selectFields() {
        return buildSelectFields();
    }

    private List<SelectFieldOrAsterisk> buildSelectFields() {
        List<ColumnDefinition> cols = def.getColumns();
        if (cols == null || cols.isEmpty()) {
            return List.of(DSL.asterisk());
        }
        Map<String, String> nested = def.getNestedReadColumns();
        Set<String> nestedCols = (nested != null) ? nested.keySet() : Set.of();
        List<SelectFieldOrAsterisk> fields = new ArrayList<>();
        for (ColumnDefinition col : cols) {
            String colName = col.getName();
            if (nestedCols.contains(colName)) {
                String refTable = nested.get(colName);
                EntityDefinition refEntity = registry.getEntity(refTable);
                if (refEntity != null) {
                    fields.add(buildNestedField(colName, refTable, refEntity));
                } else {
                    fields.add(DSL.field(colName));
                }
            } else if (col.isFile() && col.isArray()) {
                fields.add(DSL.field(colName, JooqDataTypes.FILE_ARRAY_DATA_TYPE));
            } else if (col.isFile()) {
                fields.add(DSL.field(colName, JooqDataTypes.FILE_DATA_TYPE));
            } else {
                fields.add(DSL.field(colName));
            }
        }
        return fields.isEmpty() ? List.of(DSL.asterisk()) : fields;
    }

    private SelectFieldOrAsterisk buildNestedField(String colAlias, String refTable,
                                                   EntityDefinition refEntity) {
        List<String> refCols = refEntity.getColumns().stream()
                .filter(c -> !c.isFile())
                .filter(c -> !c.getName().startsWith("ddm_"))
                .map(ColumnDefinition::getName)
                .toList();
        String innerSelect = "select " + String.join(", ", refCols) + " from " + refTable;
        String pkCol = refEntity.pkColumnName();
        return DSL.field(
                DSL.select(DSL.field("row_to_json({0})", SQLDataType.JSON, DSL.table("row")))
                        .from("(" + innerSelect + ") row")
                        .where(DSL.field(pkCol).eq(DSL.field(def.getViewName() + "." + colAlias)))
        ).as(colAlias);
    }

    @Override
    @SuppressWarnings("unchecked")
    protected List<Map<String, Object>> getContent(Request<Map<String, Object>> input) {
        var searchCriteria = input.getPayload();
        try {
            return context
                    .select(buildSelectFields())
                    .from(DSL.table(def.getViewName()))
                    .where(whereClause(searchCriteria))
                    .and(getCommonCondition(input))
                    .limit(offset(searchCriteria), limit(searchCriteria))
                    .fetchMaps()
                    .stream()
                    .map(m -> rowConverter.convertKeys((Map<String, Object>) m))
                    .toList();
        } catch (Exception e) {
            throw new SqlErrorException("Can not read from DB", e);
        }
    }

    @Override
    protected Condition whereClause(Map<String, Object> params) {
        Condition main = DSL.noCondition();
        for (FilterColumn fc : def.getFilterColumns()) {
            String col = fc.getName();          // DB column (snake_case)
            String camel = RowConverter.snakeToCamel(col);   // request param name (camelCase)
            if (fc.getFilterType() == FilterType.BETWEEN) {
                Object from = params.get(camel + "From");
                Object to   = params.get(camel + "To");
                if (from == null && to == null) continue;
                main = main.and(applyBetween(col, from, to));
            } else {
                Object val = params.get(camel);
                if (val == null) continue;
                main = main.and(applyFilter(fc, val));
            }
        }
        return main;
    }

    @Override
    protected Integer limit(Map<String, Object> params) {
        return switch (def.getPaginationType()) {
            case PAGE -> {
                int pageSize = toInt(params.get("pageSize"), PageableUtils.DEFAULT_PAGE_SIZE);
                yield def.getDefaultLimit() != null ? Math.min(pageSize, def.getDefaultLimit()) : pageSize;
            }
            case OFFSET -> {
                int lim = toInt(params.get("limit"),
                        def.getDefaultLimit() != null ? def.getDefaultLimit() : Integer.MAX_VALUE);
                yield def.getDefaultLimit() != null ? Math.min(lim, def.getDefaultLimit()) : lim;
            }
            case NONE -> def.getDefaultLimit();
        };
    }

    @Override
    protected Integer offset(Map<String, Object> params) {
        return switch (def.getPaginationType()) {
            case PAGE -> {
                int pageNo = toInt(params.get("pageNo"), PageableUtils.DEFAULT_PAGE_NUMBER);
                yield Optional.ofNullable(limit(params)).orElse(0) * pageNo;
            }
            case OFFSET -> {
                Object offsetVal = params.get("offset");
                yield offsetVal != null ? toInt(offsetVal, 0) : null;
            }
            case NONE -> null;
        };
    }

    @Override
    public SearchConditionPage<Map<String, Object>> search(Request<Map<String, Object>> input) {
        Map<String, Object> params = input.getPayload();
        validateRequiredColumns(params);
        
        var response = super.search(input);
        if (def.getPaginationType() == PaginationType.PAGE) {
            response.setTotalElements(count(input));
            Integer lim = limit(params);
            response.setPageSize(lim);
            response.setTotalPages(PageableUtils.getTotalPages(lim, response.getTotalElements()));
            response.setPageNo(toInt(params.get("pageNo"), PageableUtils.DEFAULT_PAGE_NUMBER));
        }
        return response;
    }

    @Override
    protected Condition getCommonCondition(Request<Map<String, Object>> input) {
        RlsRule rls = def.getReadRlsRule();
        if (rls == null) return DSL.noCondition();
        Condition condition = DSL.falseCondition();
        for (String val : JwtClaimsUtils.getAttributeValueAsStringList(
                jwtInfoProvider.getUserClaims(input), rls.getJwtAttribute())) {
            if (val.isEmpty()) continue;
            condition = condition.or(DSL.field(rls.getCheckColumn()).startsWith(val));
        }
        return condition;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Condition applyFilter(FilterColumn fc, Object val) {
        String col = fc.getName();
        return switch (fc.getFilterType()) {
            case EQUAL -> DSL.field(col).equalIgnoreCase(val.toString());
            case NOT_EQUAL -> DSL.field(col).notEqualIgnoreCase(val.toString());
            case STARTS_WITH -> DSL.field(col).startsWithIgnoreCase(val.toString());
            case CONTAINS -> DSL.field(col).containsIgnoreCase(val.toString());
            case IN -> {
                List<?> inList = val instanceof Collection ? (List<?>) List.copyOf((Collection) val)
                        : Arrays.asList(val.toString().split(","));
                yield DSL.field(col).in(inList);
            }
            case NOT_IN -> {
                List<?> notInList = val instanceof Collection ? (List<?>) List.copyOf((Collection) val)
                        : Arrays.asList(val.toString().split(","));
                yield DSL.field(col).notIn(notInList);
            }
            case BETWEEN -> throw new IllegalStateException("BETWEEN must be handled in whereClause");
            case STARTS_WITH_ARRAY -> {
                String[] parts = val.toString().split(",");
                Condition inner = DSL.noCondition();
                for (String p : parts) inner = inner.or(DSL.field(col).startsWithIgnoreCase(p.trim()));
                yield inner;
            }
        };
    }

    @SuppressWarnings("unchecked")
    private Condition applyBetween(String col, Object from, Object to) {
        if (from != null && to != null) return DSL.field(col).between(from.toString(), to.toString());
        if (from != null) return DSL.field(col).ge(from.toString());
        return DSL.field(col).le(to.toString());
    }

    private int toInt(Object val, int defaultVal) {
        if (val == null) return defaultVal;
        try { return Integer.parseInt(val.toString()); } catch (NumberFormatException e) { return defaultVal; }
    }

    private void validateRequiredColumns(Map<String, Object> params) {
        Set<String> required = def.getRequiredColumns();
        if (required == null || required.isEmpty()) {
            return;
        }
        Set<String> missing = new LinkedHashSet<>();
        for (String col : required) {
            String camel = RowConverter.snakeToCamel(col);
            Object val = params.get(camel);
            if (val == null) {
                val = params.get(col);
            }
            if (val == null || val.toString().isBlank()) {
                missing.add(camel);
            }
        }
        if (!missing.isEmpty()) {
            throw new MissingRequiredColumnsException(
                "Mandatory search condition field(s) are missing: " + missing);
        }
    }
}
