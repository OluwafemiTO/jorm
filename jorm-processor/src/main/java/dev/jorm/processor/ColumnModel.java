// ColumnModel.java  (replace)
package dev.jorm.processor;

record ColumnModel(String field, String column, String javaType, String sqlType,
                   boolean nullable, boolean id, boolean generated,
                   boolean unique, String defaultExpr, String renamedFrom) {

    /** Generated ids are never supplied by the caller. */
    boolean inCreateInput() { return !(id && generated); }

    /** Required = must be passed to builder(...). */
    boolean requiredOnCreate() { return inCreateInput() && !nullable && defaultExpr == null; }

    /** Only String and enums map to varchar, so any other Java type stored as varchar is an enum. */
    boolean enumeration() { return sqlType.startsWith("varchar") && !javaType.equals("java.lang.String"); }
}