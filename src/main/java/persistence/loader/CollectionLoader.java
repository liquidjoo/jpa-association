package persistence.loader;


import persistence.context.CollectionKey;
import persistence.context.EntityKey;
import persistence.context.SimplePersistenceContext;
import persistence.metadata.AssociationMetadata;
import persistence.metadata.EntityMetadata;
import query.SelectQueryBuilder;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;


public class CollectionLoader {
    private final Connection connection;
    private final SimpleEntityLoader entityLoader;
    private final SimplePersistenceContext persistenceContext;

    public CollectionLoader(Connection connection,
                            SimpleEntityLoader entityLoader,
                            SimplePersistenceContext persistenceContext) {
        this.connection = connection;
        this.entityLoader = entityLoader;
        this.persistenceContext = persistenceContext;
    }

    public List<?> loadCollection(CollectionKey collectionKey) throws Exception {
        List<?> cached = persistenceContext.getCollection(collectionKey);
        if (cached != null) {
            return cached;
        }

        List<?> loaded = loadCollectionFromDatabase(collectionKey);

        persistenceContext.putCollection(collectionKey, loaded);

        return loaded;
    }

    private List<?> loadCollectionFromDatabase(CollectionKey collectionKey) throws Exception {
        EntityKey ownerKey = collectionKey.ownerKey();
        String propertyName = collectionKey.propertyName();

        EntityMetadata ownerMetadata = EntityMetadata.of(ownerKey.entityType());

        AssociationMetadata association = ownerMetadata.getAssociation(propertyName);
        if (association == null || !association.isOneToMany()) {
            throw new IllegalArgumentException(
                    "Not a OneToMany association: " + ownerKey.entityType().getSimpleName() + "." + propertyName
            );
        }

        Class<?> elementType = association.getTargetType();

        String mappedBy = association.getMappedBy();
        EntityMetadata elementMetadata = EntityMetadata.of(elementType);
        AssociationMetadata reverseAssociation = elementMetadata.getAssociation(mappedBy);
        if (reverseAssociation == null) {
            throw new IllegalArgumentException(
                    "mappedBy field not found: " + elementType.getSimpleName() + "." + mappedBy
            );
        }

        String joinColumn = reverseAssociation.getJoinColumn();

        return loadByForeignKey(elementType, joinColumn, (Long) ownerKey.id());
    }

    private List<?> loadByForeignKey(Class<?> elementType, String joinColumn, Long ownerId) throws Exception {
        EntityMetadata metadata = EntityMetadata.of(elementType);

        String sql = new SelectQueryBuilder()
                .select("*")
                .from(metadata.getTableName())
                .where(joinColumn + " = ?")
                .build();

        List<Object> result = new ArrayList<>();

        try (PreparedStatement stmt = connection.prepareStatement(sql)) {
            stmt.setLong(1, ownerId);

            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    Long id = rs.getLong(metadata.getIdColumnName());

                    Object entity = persistenceContext.find(elementType, id, entityLoader);

                    result.add(entity);
                }
            }
        }

        return result;
    }

    public List<?> batchLoad(Class<?> elementType, String joinColumn, List<Long> ownerIds) throws Exception {
        if (ownerIds.isEmpty()) {
            return new ArrayList<>();
        }

        EntityMetadata metadata = EntityMetadata.of(elementType);

        String placeholders = ownerIds.stream()
                .map(id -> "?")
                .collect(Collectors.joining(", "));

        String sql = new SelectQueryBuilder()
                .select("*")
                .from(metadata.getTableName())
                .where(joinColumn + " IN (" + placeholders + ")")
                .build();

        List<Object> result = new ArrayList<>();

        try (PreparedStatement stmt = connection.prepareStatement(sql)) {
            for (int i = 0; i < ownerIds.size(); i++) {
                stmt.setLong(i + 1, ownerIds.get(i));
            }

            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    Long id = rs.getLong(metadata.getIdColumnName());

                    Object entity = persistenceContext.find(elementType, id, entityLoader);

                    result.add(entity);
                }
            }
        }

        return result;
    }

    public List<?> batchLoadWithLimit(Class<?> elementType, String joinColumn,
                                      List<Long> ownerIds, int batchSize) throws Exception {
        List<Object> result = new ArrayList<>();

        for (int i = 0; i < ownerIds.size(); i += batchSize) {
            int end = Math.min(i + batchSize, ownerIds.size());
            List<Long> batch = ownerIds.subList(i, end);

            List<?> batchResult = batchLoad(elementType, joinColumn, batch);
            result.addAll(batchResult);
        }

        return result;
    }

    public <T> void loadBatch(List<T> owners, String propertyName) throws Exception {
        if (owners.isEmpty()) {
            return;
        }

        Class<?> ownerType = owners.get(0).getClass();
        EntityMetadata ownerMetadata = EntityMetadata.of(ownerType);
        AssociationMetadata association = ownerMetadata.getAssociation(propertyName);

        if (association == null || !association.isOneToMany()) {
            throw new IllegalArgumentException("Not a OneToMany association: " + propertyName);
        }

        List<Long> ownerIds = new ArrayList<>();
        for (T owner : owners) {
            Long id = (Long) ownerMetadata.getIdField().get(owner);
            ownerIds.add(id);
        }


        String mappedBy = association.getMappedBy();
        Class<?> elementType = association.getTargetType();
        EntityMetadata elementMetadata = EntityMetadata.of(elementType);
        AssociationMetadata reverseAssociation = elementMetadata.getAssociation(mappedBy);
        String joinColumn = reverseAssociation.getJoinColumn();

        // Batch Load
        List<?> allElements = batchLoad(elementType, joinColumn, ownerIds);

        // Owner별로 분배
        Map<Long, List<Object>> elementsByOwnerId = ((List<Object>) allElements).stream()
                .collect(Collectors.groupingBy(element -> {
                    try {
                        Object ownerRef = reverseAssociation.getField().get(element);
                        if (ownerRef == null) {
                            return -1L;
                        }
                        return (Long) ownerMetadata.getIdField().get(ownerRef);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                }));

        // 각 Owner에 설정
        for (T owner : owners) {
            Long ownerId = (Long) ownerMetadata.getIdField().get(owner);
            List<Object> elements = elementsByOwnerId.getOrDefault(ownerId, new ArrayList<>());
            association.getField().set(owner, elements);

            // Collection Cache에 저장
            EntityKey entityKey = new EntityKey(ownerType, ownerId);
            CollectionKey collectionKey = new CollectionKey(entityKey, propertyName);
            persistenceContext.putCollection(collectionKey, elements);
        }
    }

    public <T> void loadBatch(List<T> owners, String propertyName, int batchSize) throws Exception {
        if (owners.isEmpty()) {
            return;
        }

        Class<?> ownerType = owners.get(0).getClass();
        EntityMetadata ownerMetadata = EntityMetadata.of(ownerType);

        // ID 추출
        List<Long> ownerIds = new ArrayList<>();
        for (T owner : owners) {
            Long id = (Long) ownerMetadata.getIdField().get(owner);
            ownerIds.add(id);
        }

        // batchSize씩 나눠서 처리
        for (int i = 0; i < ownerIds.size(); i += batchSize) {
            int end = Math.min(i + batchSize, ownerIds.size());
            List<T> batchOwners = owners.subList(i, end);
            loadBatch(batchOwners, propertyName);
        }
    }
}
