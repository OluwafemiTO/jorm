// StringFilter.java
package dev.jorm.runtime;

import java.util.List;

/** Adds LIKE-based matching. The input is escaped, so "%" and "_" in user input are literal. */
public class StringFilter<P> extends ComparableFilter<String, P> {
    public StringFilter(String column, List<Cond> sink, P parent) { super(column, sink, parent); }

    public P contains(String s)   { return add(Cmp.LIKE, "%" + escape(s) + "%"); }
    public P startsWith(String s) { return add(Cmp.LIKE, escape(s) + "%"); }
    public P endsWith(String s)   { return add(Cmp.LIKE, "%" + escape(s)); }
    
    /** Case-insensitive equality. */
    public P iEq(String s)         { return add(Cmp.ILIKE, escape(s)); }

    public P iContains(String s)   { return add(Cmp.ILIKE, "%" + escape(s) + "%"); }
    public P iStartsWith(String s) { return add(Cmp.ILIKE, escape(s) + "%"); }
    public P iEndsWith(String s)   { return add(Cmp.ILIKE, "%" + escape(s)); }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}