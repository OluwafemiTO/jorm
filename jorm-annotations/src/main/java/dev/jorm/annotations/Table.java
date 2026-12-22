// Table.java  (replace)
package dev.jorm.annotations;
import java.lang.annotation.*;

@Retention(RetentionPolicy.SOURCE) @Target(ElementType.TYPE)
public @interface Table {
    String name() default "";
    Index[] indexes() default {};
}