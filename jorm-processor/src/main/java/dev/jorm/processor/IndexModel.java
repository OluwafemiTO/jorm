// IndexModel.java
package dev.jorm.processor;

import javax.lang.model.element.Element;
import java.util.List;

/** An @Index. `fields` are Java field names; the resolver fills `columns` with database column names. */
record IndexModel(String name, List<String> fields, List<String> columns, boolean unique, Element element) {}