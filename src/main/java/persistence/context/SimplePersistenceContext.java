package persistence.context;

import persistence.loader.SimpleEntityLoader;
import persistence.metadata.AssociationMetadata;
import persistence.metadata.EntityMetadata;
import persistence.persister.SimpleEntityPersister;

import java.lang.reflect.Field;
import java.sql.Connection;
import java.util.*;


public class SimplePersistenceContext {
    private final Map<EntityKey, Object> entities = new HashMap<>();
    private final Map<Object, EntityEntry> entries = new HashMap<>();
    private final Map<CollectionKey, List<?>> collectionCache = new HashMap<>();
    private final ActionQueue actionQueue = new ActionQueue();

    public <T> T find(Class<T> entityClass, Object id, SimpleEntityLoader loader) throws Exception {
        EntityKey key = new EntityKey(entityClass, id);

        Object cached = entities.get(key);
        if (cached != null) {
            System.out.println("[Cache Hit] " + key);
            return (T) cached;
        }

        System.out.println("[Cache Miss] Loading from DB...");
        T entity = loader.load(entityClass, id);

        if (entity != null) {
            entities.put(key, entity);
            Object[] snapshot = extractState(entity);
            EntityEntry entry = new EntityEntry(entity, snapshot);
            entries.put(entity, entry);
        }

        return entity;
    }

    public Object getEntityFromCache(EntityKey key) {
        return entities.get(key);
    }

    public void putEntityInCache(EntityKey key, Object entity) throws Exception {
        entities.put(key, entity);

        if (entity instanceof persistence.proxy.LazyLoadingProxy) {
            return;
        }

        if (!entries.containsKey(entity)) {
            Object[] snapshot = extractState(entity);
            EntityEntry entry = new EntityEntry(entity, snapshot);
            entries.put(entity, entry);
        }
    }

    public List<?> getCollection(CollectionKey collectionKey) {
        List<?> cached = collectionCache.get(collectionKey);
        if (cached != null) {
            System.out.println("[Collection Cache Hit] " + collectionKey);
        }
        return cached;
    }

    public void putCollection(CollectionKey collectionKey, List<?> collection) {
        collectionCache.put(collectionKey, collection);
        System.out.println("[Collection Cached] " + collectionKey);
    }

    public void persist(Object entity) throws Exception {
        EntityMetadata metadata = EntityMetadata.of(entity.getClass());
        Field idField = metadata.getIdField();
        idField.setAccessible(true);
        Object id = idField.get(entity);

        if (id != null) {
            throw new IllegalStateException("이미 영속화된 Entity입니다: " + entity);
        }

        actionQueue.addInsertAction(entity);

        System.out.println("[Persist] Entity 영속화 예약: " + entity.getClass().getSimpleName());
    }

    public void remove(Object entity) throws Exception {
        if (!entries.containsKey(entity)) {
            throw new IllegalStateException("영속 상태가 아닌 Entity입니다: " + entity);
        }

        actionQueue.addDeleteAction(entity);

        EntityEntry entry = entries.get(entity);
        entry.setStatus(EntityEntry.EntityStatus.DELETED);

        System.out.println("[Remove] Entity 삭제 예약: " + entity.getClass().getSimpleName());
    }

    public void flush(Connection connection, SimpleEntityPersister persister) throws Exception {
        handleOrphanRemoval(connection, persister);

        for (Map.Entry<Object, EntityEntry> entry : entries.entrySet()) {
            Object entity = entry.getKey();
            EntityEntry entityEntry = entry.getValue();

            if (entityEntry.getStatus() == EntityEntry.EntityStatus.DELETED) {
                continue;
            }

            Object[] currentState = extractState(entity);

            if (entityEntry.isDirty(currentState)) {
                int[] dirtyFields = entityEntry.findModified(currentState);
                int[] columnDirtyFields = filterColumnFields(entity, dirtyFields);

                if (columnDirtyFields.length > 0) {
                    actionQueue.addUpdateAction(entity, columnDirtyFields);

                    System.out.println("[Dirty Check] 변경 감지: " + entity.getClass().getSimpleName());
                }
            }
        }

        persister.clearVisited();
        actionQueue.executeActions(persister, connection);

        for (Map.Entry<Object, EntityEntry> entry : entries.entrySet()) {
            Object entity = entry.getKey();
            EntityEntry entityEntry = entry.getValue();

            if (entityEntry.getStatus() == EntityEntry.EntityStatus.MANAGED) {
                Object[] currentState = extractState(entity);
                entityEntry.updateSnapshot(currentState);
            }
        }
    }

    private void handleOrphanRemoval(Connection connection, SimpleEntityPersister persister) throws Exception {
        for (Map.Entry<Object, EntityEntry> entry : entries.entrySet()) {
            Object entity = entry.getKey();
            EntityEntry entityEntry = entry.getValue();

            if (entityEntry.getStatus() == EntityEntry.EntityStatus.DELETED) {
                continue;
            }

            EntityMetadata metadata = EntityMetadata.of(entity.getClass());

            for (AssociationMetadata association : metadata.getOneToManyAssociations()) {
                if (!association.isOrphanRemoval()) {
                    continue;
                }

                // 스냅샷에서 원래 컬렉션 추출
                List<?> originalCollection = extractOriginalCollection(entity, entityEntry, association);

                // orphanRemoval 실행
                persister.deleteOrphans(entity, association, originalCollection, connection);
            }
        }
    }

    private List<?> extractOriginalCollection(Object entity, EntityEntry entityEntry,
                                              AssociationMetadata association) throws Exception {
        Object[] snapshot = entityEntry.getLoadedState();
        EntityMetadata metadata = EntityMetadata.of(entity.getClass());
        List<Field> allFields = metadata.getFields();

        int fieldIndex = -1;
        for (int i = 0; i < allFields.size(); i++) {
            if (allFields.get(i).equals(association.getField())) {
                fieldIndex = i;
                break;
            }
        }

        if (fieldIndex == -1) {
            return Collections.emptyList();
        }

        Object snapshotValue = snapshot[fieldIndex];
        if (snapshotValue instanceof Collection) {
            // ProxyCollection이면 초기 스냅샷 사용 (orphanRemoval 비교용)
            if (snapshotValue instanceof persistence.proxy.ProxyCollection<?> proxyCollection) {
                if (!proxyCollection.isInitialized()) {
                    proxyCollection.initialize();
                }
                return proxyCollection.getOriginalSnapshot();
            }
            return new ArrayList<>((Collection<?>) snapshotValue);
        }

        return Collections.emptyList();
    }

    private int[] filterColumnFields(Object entity, int[] dirtyFields) throws Exception {
        EntityMetadata metadata = EntityMetadata.of(entity.getClass());
        List<Field> allFields = metadata.getFields();
        List<Integer> columnFieldIndices = new ArrayList<>();

        for (int index : dirtyFields) {
            Field field = allFields.get(index);
            AssociationMetadata association = metadata.getAssociation(field);

            if (association == null || !association.isOneToMany()) {
                columnFieldIndices.add(index);
            }
        }

        return columnFieldIndices.stream().mapToInt(Integer::intValue).toArray();
    }

    public void clear() {
        entities.clear();
        entries.clear();
        collectionCache.clear();
        actionQueue.clear();
    }

    private Object[] extractState(Object entity) throws Exception {
        EntityMetadata metadata = EntityMetadata.of(entity.getClass());
        List<Field> fields = metadata.getFields();

        Object[] state = new Object[fields.size()];
        for (int i = 0; i < fields.size(); i++) {
            Field field = fields.get(i);
            field.setAccessible(true);
            Object value = field.get(entity);

            if (value instanceof Collection<?> collection) {
                if (value instanceof persistence.proxy.LazyLoadingProxy proxy) {
                    if (proxy.isInitialized()) {
                        state[i] = new ArrayList<>(collection);
                    } else {
                        state[i] = value;
                    }
                } else {
                    state[i] = new ArrayList<>(collection);
                }
            } else {
                state[i] = value;
            }
        }

        return state;
    }
}
