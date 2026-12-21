// JoinColumn.java
package dev.jorm.annotations;
import java.lang.annotation.*;

/** Optional: overrides the foreign key column name on a @ManyToOne field. */
@Retention(RetentionPolicy.SOURCE) @Target(ElementType.FIELD)
public @interface JoinColumn { String name(); }