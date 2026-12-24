// Text.java  (jorm-annotations)
package dev.jorm.annotations;
import java.lang.annotation.*;

/** Stores a String as an unbounded PostgreSQL text column. Any @Column length is ignored. */
@Retention(RetentionPolicy.SOURCE) @Target(ElementType.FIELD)
public @interface Text {}