package dev.jorm.maven;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/** migrate, then apply: the everyday command while developing. */
@Mojo(name = "dev")
public class DevMojo extends JormMojo {
    @Parameter(property = "jorm.name", required = true)
    private String name;

    @Parameter(property = "jorm.acceptDrops", defaultValue = "false")
    private boolean acceptDrops;

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        runMigrate(name, acceptDrops);
        runApply();
    }
}