// Main.java
package dev.jorm.cli;

import picocli.CommandLine;
import picocli.CommandLine.Command;

@Command(name = "jorm", mixinStandardHelpOptions = true, version = "jorm 0.1.0",
         subcommands = {MigrateCmd.class, ApplyCmd.class, DevCmd.class})
public class Main implements Runnable {
    @Override public void run() { CommandLine.usage(this, System.out); }

    public static void main(String[] args) {
        int code = new CommandLine(new Main()).execute(args);
        // Only exit on failure, so `mvn exec:java` isn't killed on success.
        if (code != 0) System.exit(code);
    }
}