package persistence.metadata;

import persistence.annotation.*;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;


public class EntityMetadata {
    private static final Map<Class<?>, EntityMetadata> CACHE = new ConcurrentHashMap<>();

    private final Class<?> entityClass;
    private final String tableName;
    private final Field idField;
    private final String idColumnName;
    private final List<Field> fields;
    private final List<Field> columnFields;
    private final Map<Field, String> columnNames;
    private final List<AssociationMetadata> associations;

    public static EntityMetadata of(Class<?> entityClass) {
        return CACHE.computeIfAbsent(entityClass, EntityMetadata::new);
    }

    private EntityMetadata(Class<?> entityClass) {
        this.entityClass = entityClass;
        this.tableName = extractTableName(entityClass);
        this.idField = extractIdField(entityClass);
        this.idColumnName = extractColumnName(idField);
        this.fields = extractFields(entityClass);
        this.associations = extractAssociations(fields);  // NEW! 연관관계 추출
        this.columnFields = extractColumnFields(fields, associations);  // 컬럼 필드만
        this.columnNames = extractColumnNames(columnFields);
    }

    private String extractTableName(Class<?> entityClass) {
        if (entityClass.isAnnotationPresent(Table.class)) {
            return entityClass.getAnnotation(Table.class).name();
        }
        return entityClass.getSimpleName().toLowerCase();
    }

    private Field extractIdField(Class<?> entityClass) {
        for (Field field : entityClass.getDeclaredFields()) {
            if (field.isAnnotationPresent(Id.class)) {
                field.setAccessible(true);
                return field;
            }
        }
        throw new IllegalArgumentException("@Id 필드가 없습니다: " + entityClass.getName());
    }


    private String extractColumnName(Field field) {
        if (field.isAnnotationPresent(Column.class)) {
            return field.getAnnotation(Column.class).name();
        }
        return field.getName().toLowerCase();
    }

    private List<Field> extractFields(Class<?> entityClass) {
        List<Field> result = new ArrayList<>();
        for (Field field : entityClass.getDeclaredFields()) {
            field.setAccessible(true);
            result.add(field);
        }
        return result;
    }

    private List<AssociationMetadata> extractAssociations(List<Field> fields) {
        List<AssociationMetadata> result = new ArrayList<>();

        for (Field field : fields) {
            if (field.isAnnotationPresent(ManyToOne.class)) {
                result.add(AssociationMetadata.createManyToOne(field));
            } else if (field.isAnnotationPresent(OneToMany.class)) {
                result.add(AssociationMetadata.createOneToMany(field));
            }
        }

        return result;
    }

    private List<Field> extractColumnFields(List<Field> allFields,
                                            List<AssociationMetadata> associations) {
        List<Field> associationFields = associations.stream()
                .map(AssociationMetadata::getField)
                .collect(Collectors.toList());

        return allFields.stream()
                .filter(field -> !associationFields.contains(field))
                .collect(Collectors.toList());
    }

    private Map<Field, String> extractColumnNames(List<Field> columnFields) {
        Map<Field, String> result = new HashMap<>();
        for (Field field : columnFields) {
            result.put(field, extractColumnName(field));
        }
        return result;
    }


    public Class<?> getEntityClass() {
        return entityClass;
    }

    public String getTableName() {
        return tableName;
    }

    public Field getIdField() {
        return idField;
    }

    public String getIdColumnName() {
        return idColumnName;
    }

    public List<Field> getFields() {
        return fields;
    }

    public List<Field> getColumnFields() {
        return columnFields;
    }

    public String getColumnName(Field field) {
        return columnNames.get(field);
    }

    public Map<Field, String> getColumnNames() {
        return columnNames;
    }

    public List<AssociationMetadata> getAssociations() {
        return associations;
    }

    public AssociationMetadata getAssociation(Field field) {
        return associations.stream()
                .filter(a -> a.getField().equals(field))
                .findFirst()
                .orElse(null);
    }

    public AssociationMetadata getAssociation(String fieldName) {
        return associations.stream()
                .filter(a -> a.getField().getName().equals(fieldName))
                .findFirst()
                .orElse(null);
    }

    public List<AssociationMetadata> getManyToOneAssociations() {
        return associations.stream()
                .filter(AssociationMetadata::isManyToOne)
                .collect(Collectors.toList());
    }

    public List<AssociationMetadata> getOneToManyAssociations() {
        return associations.stream()
                .filter(AssociationMetadata::isOneToMany)
                .collect(Collectors.toList());
    }
}
