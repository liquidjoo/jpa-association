package persistence.persister;

import persistence.annotation.CascadeType;
import persistence.annotation.Id;
import persistence.metadata.AssociationMetadata;
import persistence.metadata.EntityMetadata;
import persistence.proxy.ProxyFactory;
import query.DeleteQueryBuilder;
import query.InsertQueryBuilder;
import query.UpdateQueryBuilder;

import java.lang.reflect.Field;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.*;

public class SimpleEntityPersister {

    private final Set<Object> visitedEntities = new HashSet<>();

    public void insert(Object entity, Connection connection) throws Exception {
        insertSelf(entity, connection);

        EntityMetadata metadata = EntityMetadata.of(entity.getClass());
        for (AssociationMetadata association : metadata.getOneToManyAssociations()) {
            if (association.hasCascade(CascadeType.PERSIST)) {
                cascadePersist(entity, association, connection);
            }
        }
    }

    private void insertSelf(Object entity, Connection connection) throws Exception {
        if (visitedEntities.contains(entity)) {
            return;
        }
        visitedEntities.add(entity);

        EntityMetadata metadata = EntityMetadata.of(entity.getClass());

        Map<String, Object> values = new LinkedHashMap<>();
        for (Field field : metadata.getColumnFields()) {
            if (field.isAnnotationPresent(Id.class)) continue;

            field.setAccessible(true);
            String columnName = metadata.getColumnName(field);
            Object value = field.get(entity);
            values.put(columnName, value);
        }

        for (AssociationMetadata association : metadata.getManyToOneAssociations()) {
            Field field = association.getField();
            field.setAccessible(true);
            Object associatedEntity = field.get(entity);

            if (associatedEntity != null) {

                EntityMetadata associatedMetadata = EntityMetadata.of(association.getTargetType());
                Field idField = associatedMetadata.getIdField();
                idField.setAccessible(true);
                Long fkValue = (Long) idField.get(associatedEntity);

                values.put(association.getJoinColumn(), fkValue);
            } else {
                values.put(association.getJoinColumn(), null);
            }
        }

        InsertQueryBuilder builder = new InsertQueryBuilder()
                .into(metadata.getTableName());

        for (String column : values.keySet()) {
            builder.value(column, "?");
        }

        String sql = builder.build();

        PreparedStatement pstmt = connection.prepareStatement(
                sql, Statement.RETURN_GENERATED_KEYS
        );

        int index = 1;
        for (Object value : values.values()) {
            pstmt.setObject(index++, value);
        }

        pstmt.executeUpdate();

        ResultSet generatedKeys = pstmt.getGeneratedKeys();
        if (generatedKeys.next()) {
            Field idField = metadata.getIdField();
            idField.setAccessible(true);
            idField.set(entity, generatedKeys.getLong(1));
        }

        System.out.println("[INSERT] " + sql);
    }

    private void cascadePersist(Object entity, AssociationMetadata association, Connection connection) throws Exception {
        Field field = association.getField();
        field.setAccessible(true);
        Object value = field.get(entity);

        if (value instanceof Collection<?> collection) {
            for (Object child : collection) {
                insert(child, connection);
            }
        }
    }

    public void update(Object entity, int[] dirtyFields, Connection connection) throws Exception {
        EntityMetadata metadata = EntityMetadata.of(entity.getClass());
        List<Field> allFields = metadata.getFields();

        UpdateQueryBuilder builder = new UpdateQueryBuilder()
                .table(metadata.getTableName());

        for (int index : dirtyFields) {
            Field field = allFields.get(index);

            AssociationMetadata association = metadata.getAssociation(field);
            if (association != null) {
                if (association.isManyToOne()) {
                    String columnName = association.getJoinColumn();
                    builder.set(columnName, "?");
                } else {
                    continue;
                }
            } else {
                String columnName = metadata.getColumnName(field);
                builder.set(columnName, "?");
            }
        }

        builder.where(metadata.getIdColumnName() + " = ?");

        String sql = builder.build();

        PreparedStatement pstmt = connection.prepareStatement(sql);

        int paramIndex = 1;
        for (int index : dirtyFields) {
            Field field = allFields.get(index);
            field.setAccessible(true);

            AssociationMetadata association = metadata.getAssociation(field);
            if (association != null && association.isManyToOne()) {
                Object associatedEntity = field.get(entity);
                if (associatedEntity != null) {
                    EntityMetadata associatedMetadata = EntityMetadata.of(association.getTargetType());
                    Field idField = associatedMetadata.getIdField();
                    idField.setAccessible(true);
                    pstmt.setObject(paramIndex++, idField.get(associatedEntity));
                } else {
                    pstmt.setObject(paramIndex++, null);
                }
            } else if (association != null && association.isOneToMany()) {
                continue;
            } else {
                pstmt.setObject(paramIndex++, field.get(entity));
            }
        }

        Field idField = metadata.getIdField();
        idField.setAccessible(true);
        pstmt.setObject(paramIndex, idField.get(entity));

        pstmt.executeUpdate();

        System.out.println("[UPDATE] " + sql);
    }

    public void delete(Object entity, Connection connection) throws Exception {
        EntityMetadata metadata = EntityMetadata.of(entity.getClass());

        for (AssociationMetadata association : metadata.getOneToManyAssociations()) {
            if (association.hasCascade(CascadeType.REMOVE)) {
                cascadeRemove(entity, association, connection);
            }
        }

        deleteSelf(entity, connection);
    }

    private void deleteSelf(Object entity, Connection connection) throws Exception {
        EntityMetadata metadata = EntityMetadata.of(entity.getClass());

        String sql = new DeleteQueryBuilder()
                .from(metadata.getTableName())
                .where(metadata.getIdColumnName() + " = ?")
                .build();

        PreparedStatement pstmt = connection.prepareStatement(sql);

        Field idField = metadata.getIdField();
        idField.setAccessible(true);
        pstmt.setObject(1, idField.get(entity));

        pstmt.executeUpdate();

        System.out.println("[DELETE] " + sql);
    }

    private void cascadeRemove(Object entity, AssociationMetadata association, Connection connection) throws Exception {
        Field field = association.getField();
        field.setAccessible(true);
        Object value = field.get(entity);

        if (value instanceof Collection<?> collection) {
            for (Object child : collection) {
                delete(child, connection);
            }
        }
    }

    public void deleteOrphans(Object entity, AssociationMetadata association,
                              List<?> originalCollection, Connection connection) throws Exception {
        if (!association.isOrphanRemoval()) {
            return;
        }

        Field field = association.getField();
        field.setAccessible(true);
        Object value = field.get(entity);

        if (!(value instanceof Collection<?> currentCollection)) {
            return;
        }

        // 고아 객체 찾기: original에는 있지만 current에는 없는 Entity
        List<Object> orphans = new ArrayList<>();
        for (Object original : originalCollection) {
            if (!containsEntity(currentCollection, original)) {
                orphans.add(original);
            }
        }

        for (Object orphan : orphans) {
            deleteSelf(orphan, connection);
        }

        if (!orphans.isEmpty()) {
            System.out.println("[ORPHAN REMOVAL] Deleted " + orphans.size() + " orphans");
        }
    }

    private boolean containsEntity(Collection<?> collection, Object entity) {
        try {
            EntityMetadata metadata = EntityMetadata.of(entity.getClass());
            Field idField = metadata.getIdField();
            idField.setAccessible(true);
            Long entityId = (Long) idField.get(entity);

            for (Object item : collection) {
                if (ProxyFactory.isProxy(item)) {
                    ProxyFactory.initializeProxy(item);
                }

                Long itemId = (Long) idField.get(item);
                if (entityId.equals(itemId)) {
                    return true;
                }
            }

            return false;
        } catch (Exception e) {
            throw new RuntimeException("Failed to check entity containment", e);
        }
    }

    public void clearVisited() {
        visitedEntities.clear();
    }
}
