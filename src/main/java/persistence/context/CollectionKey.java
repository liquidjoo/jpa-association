package persistence.context;


public record CollectionKey(EntityKey ownerKey, String propertyName) {

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CollectionKey(EntityKey key, String name))) return false;
        return ownerKey.equals(key) &&
                propertyName.equals(name);
    }

    @Override
    public String toString() {
        return "CollectionKey{" +
                "owner=" + ownerKey +
                ", property='" + propertyName + '\'' +
                '}';
    }
}
