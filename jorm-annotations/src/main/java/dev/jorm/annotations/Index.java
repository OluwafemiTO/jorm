// Index.java
package dev.jorm.annotations;
import java.lang.annotation.*;

/** A named index or unique constraint over several fields. Used only inside @Table(indexes = ...). */
@Retention(RetentionPolicy.SOURCE) @Target({})
public @interface Index {
    String name();
    String[] fields();
    boolean unique() default false;
}