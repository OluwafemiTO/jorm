// OneToMany.java
package dev.jorm.annotations;
import java.lang.annotation.*;

/** The inverse side: a List of entities whose @ManyToOne field is named by mappedBy. No column is created. */
@Retention(RetentionPolicy.SOURCE) @Target(ElementType.FIELD)
public @interface OneToMany { String mappedBy(); }