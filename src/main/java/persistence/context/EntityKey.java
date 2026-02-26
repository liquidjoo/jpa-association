package persistence.context;

public record EntityKey(Class<?> entityType, Object id) {

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof EntityKey(Class<?> type, Object id1))) return false;
        return entityType.equals(type) && id.equals(id1);
    }

    @Override
    public String toString() {
        return "EntityKey{" +
                "entityType=" + entityType.getSimpleName() +
                ", id=" + id +
                '}';
    }
}
