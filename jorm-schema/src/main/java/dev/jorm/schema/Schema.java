// Schema.java
package dev.jorm.schema;
import java.util.List;

public record Schema(List<TableDef> tables) {
    public static Schema empty() { return new Schema(List.of()); }
}