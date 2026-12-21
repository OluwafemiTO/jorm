package dev.jorm.annotations;
import java.lang.annotation.*;
/** A raw SQL default expression, e.g. "now()". */
@Retention(RetentionPolicy.SOURCE) @Target(ElementType.FIELD)
public @interface Default { String value(); }
