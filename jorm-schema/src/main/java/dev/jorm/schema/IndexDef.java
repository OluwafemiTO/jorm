// IndexDef.java
package dev.jorm.schema;
import java.util.List;

public record IndexDef(String name, List<String> columns, boolean unique) {}