// ManyToOne.java
package dev.jorm.annotations;
import java.lang.annotation.*;

/** The owning side of a relation: this entity's table gets a foreign key column. */
@Retention(RetentionPolicy.SOURCE) @Target(ElementType.FIELD)
public @interface ManyToOne { OnDelete onDelete() default OnDelete.RESTRICT; }