package dev.jorm.maven;

import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;

/** Applies pending migrations to the database. */
@Mojo(name = "apply")
public class ApplyMojo extends JormMojo {
    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        runApply();
    }
}