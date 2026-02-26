package persistence.metadata;

import persistence.annotation.*;

import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.List;

public class AssociationMetadata {
    private final Field field;
    private final AssociationType type;
    private final Class<?> targetType;
    private final String joinColumn;
    private final FetchType fetchType;
    private final List<CascadeType> cascadeTypes;
    private final String mappedBy;
    private final boolean orphanRemoval;

    public enum AssociationType {
        MANY_TO_ONE,
        ONE_TO_MANY
    }

    private AssociationMetadata(Field field, AssociationType type, Class<?> targetType,
                                String joinColumn, FetchType fetchType,
                                List<CascadeType> cascadeTypes, String mappedBy,
                                boolean orphanRemoval) {
        this.field = field;
        this.type = type;
        this.targetType = targetType;
        this.joinColumn = joinColumn;
        this.fetchType = fetchType;
        this.cascadeTypes = cascadeTypes;
        this.mappedBy = mappedBy;
        this.orphanRemoval = orphanRemoval;
    }

    public static AssociationMetadata createManyToOne(Field field) {
        ManyToOne manyToOne = field.getAnnotation(ManyToOne.class);
        JoinColumn joinColumn = field.getAnnotation(JoinColumn.class);

        String columnName;
        if (joinColumn != null) {
            columnName = joinColumn.name();
        } else {
            columnName = field.getName() + "_id";
        }

        List<CascadeType> cascadeTypes = Arrays.asList(manyToOne.cascade());

        return new AssociationMetadata(
                field,
                AssociationType.MANY_TO_ONE,
                field.getType(),
                columnName,
                manyToOne.fetch(),
                cascadeTypes,
                null,
                false
        );
    }

    public static AssociationMetadata createOneToMany(Field field) {
        OneToMany oneToMany = field.getAnnotation(OneToMany.class);

        String mappedBy = oneToMany.mappedBy();
        if (mappedBy == null || mappedBy.isEmpty()) {
            throw new IllegalArgumentException(
                    "@OneToMany must have mappedBy attribute. Field: " + field.getName()
            );
        }

        Class<?> targetType = extractCollectionElementType(field);

        List<CascadeType> cascadeTypes = Arrays.asList(oneToMany.cascade());

        return new AssociationMetadata(
                field,
                AssociationType.ONE_TO_MANY,
                targetType,
                null,
                oneToMany.fetch(),
                cascadeTypes,
                mappedBy,
                oneToMany.orphanRemoval()
        );
    }

    private static Class<?> extractCollectionElementType(Field field) {
        Type genericType = field.getGenericType();
        if (genericType instanceof ParameterizedType parameterizedType) {
            Type[] typeArguments = parameterizedType.getActualTypeArguments();
            if (typeArguments.length > 0) {
                return (Class<?>) typeArguments[0];
            }
        }
        throw new IllegalArgumentException(
                "Cannot extract element type from collection field: " + field.getName()
        );
    }

    public Field getField() {
        return field;
    }

    public AssociationType getType() {
        return type;
    }

    public Class<?> getTargetType() {
        return targetType;
    }

    public String getJoinColumn() {
        return joinColumn;
    }

    public FetchType getFetchType() {
        return fetchType;
    }

    public List<CascadeType> getCascadeTypes() {
        return cascadeTypes;
    }

    public boolean hasCascade(CascadeType cascadeType) {
        return cascadeTypes.contains(cascadeType) || cascadeTypes.contains(CascadeType.ALL);
    }

    public String getMappedBy() {
        return mappedBy;
    }

    public boolean isOrphanRemoval() {
        return orphanRemoval;
    }

    public boolean isManyToOne() {
        return type == AssociationType.MANY_TO_ONE;
    }

    public boolean isOneToMany() {
        return type == AssociationType.ONE_TO_MANY;
    }

    @Override
    public String toString() {
        return "AssociationMetadata{" +
                "field=" + field.getName() +
                ", type=" + type +
                ", targetType=" + targetType.getSimpleName() +
                ", joinColumn='" + joinColumn + '\'' +
                ", fetchType=" + fetchType +
                ", mappedBy='" + mappedBy + '\'' +
                '}';
    }
}
