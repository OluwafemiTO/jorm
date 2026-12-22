package dev.jorm.cli;

import dev.jorm.schema.MigrateService;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.nio.file.Path;
import java.util.concurrent.Callable;

@Command(name = "migrate",
         description = "Diff the compiled entities against the last snapshot and write a migration file.")
class MigrateCmd implements Callable<Integer> {
    @Option(names = "--name", required = true, description = "Short description, e.g. add_bio")
    String name;

    @Option(names = "--classes", defaultValue = "example-app/target/classes",
            description = "Compiled output containing jorm/snapshot.json (default: ${DEFAULT-VALUE})")
    Path classes;

    @Option(names = "--dir", defaultValue = "migrations",
            description = "Migrations folder (default: ${DEFAULT-VALUE})")
    Path dir;

    @Option(names = "--accept-drops",
            description = "Write the migration even if a dropped and an added column look like a rename")
    boolean acceptDrops;

    @Override
    public Integer call() throws Exception {
        try {
            MigrateService.Result r = MigrateService.migrate(classes, dir, name, acceptDrops);
            if (r.file() == null) {
                System.out.println("No schema changes.");
                return 0;
            }
            System.out.println("Wrote " + r.file() + " (" + r.changes() + " change" + (r.changes() == 1 ? "" : "s") + ")");
            r.warnings().forEach(System.out::println);
            System.out.println("Review it, then run: apply");
            return 0;
        } catch (MigrateService.MigrateException e) {
            System.err.println("jorm: " + e.getMessage());
            return 1;
        }
    }
}