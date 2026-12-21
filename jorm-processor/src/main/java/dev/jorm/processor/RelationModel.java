// RelationModel.java
package dev.jorm.processor;

import javax.lang.model.element.Element;

/**
 * A relation field. The reader fills the first nine components; the resolver fills the last three:
 *  - fkField:  @ManyToOne = the generated FK field on this entity; @OneToMany = the FK field on the target
 *  - keyField: @ManyToOne = the target's primary key field;       @OneToMany = this entity's primary key field
 *  - keyType:  Java type of that key
 */
record RelationModel(String field, boolean many, String targetQualified, String targetPkg, String targetName,
                     boolean nullable, String onDelete, String joinColumn, String mappedBy,
                     String fkField, String keyField, String keyType, Element element) {

    RelationModel resolved(String fkField, String keyField, String keyType) {
        return new RelationModel(field, many, targetQualified, targetPkg, targetName, nullable, onDelete,
            joinColumn, mappedBy, fkField, keyField, keyType, element);
    }
}