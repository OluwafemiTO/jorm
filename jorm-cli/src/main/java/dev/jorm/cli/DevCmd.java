// jorm-cli/src/main/java/dev/jorm/cli/DevCmd.java
package dev.jorm.cli;

import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.nio.file.Path;
import java.util.concurrent.Callable;

@Command(name = "dev", description = "Migrate, then apply: the everyday command while developing.")
class DevCmd implements Callable<Integer> {
    @Option(names = "--name", required = true, description = "Short description, e.g. add_bio")
    String name;

    @Option(names = "--classes", defaultValue = "example-app/target/classes")
    Path classes;

    @Option(names = "--dir", defaultValue = "migrations")
    Path dir;

    @Option(names = "--accept-drops")
    boolean acceptDrops;

    @Option(names = "--url", defaultValue = "${env:JORM_URL:-jdbc:postgresql://localhost:5432/jorm}")
    String url;

    @Option(names = "--user", defaultValue = "${env:JORM_USER:-postgres}")
    String user;

    @Option(names = "--password", defaultValue = "${env:JORM_PASSWORD:-postgres}")
    String password;

    @Override
    public Integer call() throws Exception {
        MigrateCmd migrate = new MigrateCmd();
        migrate.name = name;
        migrate.classes = classes;
        migrate.dir = dir;
        migrate.acceptDrops = acceptDrops;
        int code = migrate.call();
        if (code != 0) return code;

        ApplyCmd apply = new ApplyCmd();
        apply.url = url;
        apply.user = user;
        apply.password = password;
        apply.dir = dir;
        return apply.call();
    }
}