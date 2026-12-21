package dev.jorm.annotations;
import java.lang.annotation.*;
@Retention(RetentionPolicy.SOURCE) @Target(ElementType.FIELD)
public @interface Column {
    String name() default "";
    int length() default 255;   // only used for String -> varchar(length)
}
