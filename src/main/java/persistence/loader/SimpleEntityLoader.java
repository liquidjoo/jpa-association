package persistence.loader;


import persistence.annotation.FetchType;
import persistence.context.CollectionKey;
import persistence.context.EntityKey;
import persistence.context.SimplePersistenceContext;
import persistence.metadata.AssociationMetadata;
import persistence.metadata.EntityMetadata;
import persistence.proxy.ProxyCollection;
import persistence.proxy.ProxyFactory;
import query.ResultSetMapper;
import query.SelectQueryBuilder;

import java.lang.reflect.Field;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;


public class SimpleEntityLoader {
    private final Connection connection;
    private final ResultSetMapper mapper;
    private SimplePersistenceContext persistenceContext;  // Nullable (초기에는 없을 수 있음)
    private CollectionLoader collectionLoader;            // Nullable

    public SimpleEntityLoader(Connection connection, ResultSetMapper mapper) {
        this.connection = connection;
        this.mapper = mapper;
    }

    public void setPersistenceContext(SimplePersistenceContext persistenceContext) {
        this.persistenceContext = persistenceContext;
    }

    public void setCollectionLoader(CollectionLoader collectionLoader) {
        this.collectionLoader = collectionLoader;
    }

    public <T> T load(Class<T> entityClass, Object id) throws Exception {
        EntityMetadata metadata = EntityMetadata.of(entityClass);

        String sql = new SelectQueryBuilder()
                .select("*")
                .from(metadata.getTableName())
                .where(metadata.getIdColumnName() + " = ?")
                .build();

        PreparedStatement pstmt = connection.prepareStatement(sql);
        pstmt.setObject(1, id);
        ResultSet rs = pstmt.executeQuery();

        if (!rs.next()) {
            return null;
        }

        T entity = mapper.mapRow(rs, entityClass);

        setupAssociations(entity, rs, metadata);

        return entity;
    }

    private void setupAssociations(Object entity, ResultSet rs, EntityMetadata metadata) throws Exception {
        // @ManyToOne 필드 설정
        for (AssociationMetadata association : metadata.getManyToOneAssociations()) {
            setupManyToOneProxy(entity, rs, association);
        }

        // @OneToMany 필드 설정
        for (AssociationMetadata association : metadata.getOneToManyAssociations()) {
            setupOneToManyProxy(entity, association);
        }
    }

    private void setupManyToOneProxy(Object entity, ResultSet rs, AssociationMetadata association) throws Exception {
        Field field = association.getField();
        String joinColumn = association.getJoinColumn();

        Long fkValue = rs.getLong(joinColumn);
        if (rs.wasNull()) {
            field.set(entity, null);
            return;
        }

        EntityKey key = new EntityKey(association.getTargetType(), fkValue);
        if (persistenceContext != null) {
            Object cached = persistenceContext.getEntityFromCache(key);
            if (cached != null) {
                field.set(entity, cached);
                return;
            }
        }

        if (association.getFetchType() == FetchType.LAZY) {
            Object proxy = ProxyFactory.createProxy(
                    association.getTargetType(),
                    fkValue,
                    this,
                    persistenceContext
            );

            if (persistenceContext != null) {
                persistenceContext.putEntityInCache(key, proxy);
            }

            field.set(entity, proxy);
        } else {
            Object target = load(association.getTargetType(), fkValue);
            field.set(entity, target);
        }
    }


    private void setupOneToManyProxy(Object entity, AssociationMetadata association) throws Exception {
        Field field = association.getField();

        Long entityId = (Long) EntityMetadata.of(entity.getClass())
                .getIdField()
                .get(entity);
        EntityKey entityKey = new EntityKey(entity.getClass(), entityId);

        CollectionKey collectionKey = new CollectionKey(entityKey, field.getName());

        if (association.getFetchType() == FetchType.LAZY) {
            if (collectionLoader != null) {
                ProxyCollection<?> proxyCollection = new ProxyCollection<>(collectionKey, collectionLoader);
                field.set(entity, proxyCollection);
            } else {
                field.set(entity, new ArrayList<>());
            }
        } else {
            if (collectionLoader != null) {
                List<?> collection = collectionLoader.loadCollection(collectionKey);
                field.set(entity, collection);
            } else {
                field.set(entity, new ArrayList<>());
            }
        }
    }

    public <T> List<T> loadAllWithFetchJoin(Class<T> ownerType, String collectionProperty) throws Exception {
        return loadAllWithCollection(ownerType, collectionProperty);
    }

    public <T> List<T> loadAllWithCollection(Class<T> ownerType, String collectionProperty) throws Exception {
        List<T> owners = loadAll(ownerType);

        if (owners.isEmpty()) {
            return owners;
        }

        if (collectionLoader != null) {
            collectionLoader.loadBatch(owners, collectionProperty);
        }

        return owners;
    }


    public <T> List<T> loadAll(Class<T> entityClass) throws Exception {
        EntityMetadata metadata = EntityMetadata.of(entityClass);

        String sql = new SelectQueryBuilder()
                .select("*")
                .from(metadata.getTableName())
                .build();

        List<T> result = new ArrayList<>();

        try (PreparedStatement stmt = connection.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {

            while (rs.next()) {
                T entity = mapper.mapRow(rs, entityClass);
                setupAssociations(entity, rs, metadata);
                result.add(entity);
            }
        }

        return result;
    }
}
