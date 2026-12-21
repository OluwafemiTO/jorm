// RenamedFrom.java
package dev.jorm.annotations;
import java.lang.annotation.*;

/** The previous database name of this table or column. Makes a rename a RENAME instead of drop + add. */
@Retention(RetentionPolicy.SOURCE) @Target({ElementType.TYPE, ElementType.FIELD})
public @interface RenamedFrom { String value(); }