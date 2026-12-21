package dev.jorm.processor;

import dev.jorm.annotations.Entity;
import dev.jorm.schema.Snapshot;
import javax.annotation.processing.*;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.TypeElement;
import javax.tools.Diagnostic;
import javax.tools.FileObject;
import javax.tools.JavaFileObject;
import javax.tools.StandardLocation;
import java.io.IOException;
import java.io.Writer;
import java.util.*;

@SupportedAnnotationTypes("dev.jorm.annotations.Entity")
public final class JormProcessor extends AbstractProcessor {

    @Override
    public SourceVersion getSupportedSourceVersion() { return SourceVersion.latestSupported(); }

    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment round) {
        Set<? extends Element> entities = round.getElementsAnnotatedWith(Entity.class);
        if (entities.isEmpty()) return false;

        EntityReader reader = new EntityReader(
            processingEnv.getTypeUtils(), processingEnv.getElementUtils(), processingEnv.getMessager());

        List<EntityModel> models = new ArrayList<>();
        for (Element el : entities) {
            if (el.getKind() != ElementKind.CLASS) {
                reader.error(el, "@Entity can only be placed on classes");
                continue;
            }
            EntityModel m = reader.read((TypeElement) el);
            if (m != null) models.add(m);
        }
        
        if (reader.failed()) return true;
        models = RelationResolver.resolve(models, reader);
        if (reader.failed()) return true;

        Set<String> tables = new HashSet<>();
        for (EntityModel m : models) {
            if (!tables.add(m.table())) {
                processingEnv.getMessager().printMessage(Diagnostic.Kind.ERROR,
                    "jorm: more than one @Entity maps to table '" + m.table() + "'");
                return true;
            }
        }

        models.sort(Comparator.comparing(EntityModel::table));   // deterministic output
        try {
            write(models, entities.toArray(new Element[0]));
        } catch (IOException e) {
            processingEnv.getMessager().printMessage(Diagnostic.Kind.ERROR, "jorm: " + e);
        }
        return true;
    }

    private void write(List<EntityModel> models, Element[] origins) throws IOException {
        for (EntityModel m : models) {
            String base = m.pkg() + "." + m.name();
            source(base + "Record", Generator.record(m), origins);
            source(base + "CreateInput", Generator.createInput(m), origins);
            source(base + "Delegate", Generator.delegate(m), origins);
            source(base + "UpdateInput", Generator.updateInput(m), origins);
            source(base + "Where", Generator.where(m), origins);
            source(base + "OrderBy", Generator.orderBy(m), origins);
            source(base + "Query", Generator.query(m), origins);
            source(base + "Include", Generator.include(m), origins);
            source(base + "Select", Generator.select(m), origins);
        }
        String clientPkg = processingEnv.getOptions().getOrDefault("jorm.package", "jorm.generated");
        source(clientPkg + ".JormClient", Generator.client(clientPkg, models), origins);

        FileObject snapshot = processingEnv.getFiler()
            .createResource(StandardLocation.CLASS_OUTPUT, "", "jorm/snapshot.json", origins);
        try (Writer w = snapshot.openWriter()) {
            w.write(Snapshot.toJson(SchemaBuilder.build(models)));
        }
    }

    private void source(String fqn, String code, Element[] origins) throws IOException {
        JavaFileObject f = processingEnv.getFiler().createSourceFile(fqn, origins);
        try (Writer w = f.openWriter()) { w.write(code); }
    }
}