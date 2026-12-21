// SortKey.java
package dev.jorm.runtime;

import java.util.List;

public final class SortKey<P> {
    private final String column;
    private final List<Sort> sink;
    private final P parent;

    public SortKey(String column, List<Sort> sink, P parent) {
        this.column = column;
        this.sink = sink;
        this.parent = parent;
    }

    public P asc()  { sink.add(new Sort(column, false)); return parent; }
    public P desc() { sink.add(new Sort(column, true));  return parent; }
}