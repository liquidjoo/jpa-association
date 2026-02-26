package query;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;


public class SelectQueryBuilder {

    private final List<String> columns;
    private String table;
    private final List<String> joins;  // JOIN 절들
    private String whereClause;
    private String orderByColumn;
    private String orderByDirection;
    private Integer limit;
    private Integer offset;
    private boolean built = false;  // 재사용 방지용 (선택적)

    public SelectQueryBuilder() {
        this.columns = new ArrayList<>();
        this.joins = new ArrayList<>();
    }


    public SelectQueryBuilder select(String... columns) {
        if (columns == null || columns.length == 0) {
            throw new IllegalArgumentException("Columns cannot be null or empty");
        }

        this.columns.addAll(Arrays.asList(columns));
        return this;
    }


    public SelectQueryBuilder from(String table) {
        if (table == null || table.trim().isEmpty()) {
            throw new IllegalArgumentException("Table name cannot be null or empty");
        }

        this.table = table.trim();
        return this;
    }

    public SelectQueryBuilder join(String joinClause) {
        if (joinClause == null || joinClause.trim().isEmpty()) {
            throw new IllegalArgumentException("JOIN clause cannot be null or empty");
        }

        this.joins.add("JOIN " + joinClause.trim());
        return this;
    }

    public SelectQueryBuilder leftJoin(String joinClause) {
        if (joinClause == null || joinClause.trim().isEmpty()) {
            throw new IllegalArgumentException("LEFT JOIN clause cannot be null or empty");
        }

        this.joins.add("LEFT JOIN " + joinClause.trim());
        return this;
    }

    public SelectQueryBuilder where(String condition) {
        if (condition == null || condition.trim().isEmpty()) {
            throw new IllegalArgumentException("WHERE condition cannot be null or empty");
        }

        this.whereClause = condition.trim();
        return this;
    }

    public SelectQueryBuilder orderBy(String column, String direction) {
        if (column == null || column.trim().isEmpty()) {
            throw new IllegalArgumentException("Order by column cannot be null or empty");
        }

        if (direction == null ||
                (!direction.equalsIgnoreCase("ASC") && !direction.equalsIgnoreCase("DESC"))) {
            throw new IllegalArgumentException("Direction must be 'ASC' or 'DESC'");
        }

        this.orderByColumn = column.trim();
        this.orderByDirection = direction.toUpperCase();
        return this;
    }

    public SelectQueryBuilder limit(int limit) {
        if (limit <= 0) {
            throw new IllegalArgumentException("Limit must be positive, but was: " + limit);
        }

        this.limit = limit;
        return this;
    }

    public SelectQueryBuilder offset(int offset) {
        if (offset < 0) {
            throw new IllegalArgumentException("Offset must be non-negative, but was: " + offset);
        }

        this.offset = offset;
        return this;
    }

    public String build() {
        if (built) {
            throw new IllegalStateException("Builder has already been used. Create a new instance.");
        }

        if (table == null) {
            throw new IllegalStateException("FROM clause is required");
        }

        StringBuilder sql = new StringBuilder();

        sql.append("SELECT ");
        if (columns.isEmpty()) {
            sql.append("*");
        } else {
            sql.append(String.join(", ", columns));
        }

        sql.append(" FROM ").append(table);

        for (String join : joins) {
            sql.append(" ").append(join);
        }

        if (whereClause != null) {
            sql.append(" WHERE ").append(whereClause);
        }

        if (orderByColumn != null) {
            sql.append(" ORDER BY ")
                    .append(orderByColumn)
                    .append(" ")
                    .append(orderByDirection);
        }

        if (limit != null) {
            sql.append(" LIMIT ").append(limit);
        }

        if (offset != null) {
            sql.append(" OFFSET ").append(offset);
        }

        built = true;
        return sql.toString();
    }

    public SelectQueryBuilder reset() {
        this.columns.clear();
        this.table = null;
        this.joins.clear();
        this.whereClause = null;
        this.orderByColumn = null;
        this.orderByDirection = null;
        this.limit = null;
        this.offset = null;
        this.built = false;
        return this;
    }
}
