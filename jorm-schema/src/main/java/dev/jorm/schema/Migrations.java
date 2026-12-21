// Migrations.java
package dev.jorm.schema;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Reading and writing the migrations/ folder. */
public final class Migrations {
    private static final Pattern FILE = Pattern.compile("^(\\d+)_.*\\.sql$");
    private Migrations() {}

    /** All *.sql files in the folder, in filename order. */
    public static List<Migration> list(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) return List.of();
        List<Path> files;
        try (Stream<Path> s = Files.list(dir)) {
            files = s.filter(p -> p.getFileName().toString().endsWith(".sql")).sorted().toList();
        }
        List<Migration> out = new ArrayList<>();
        for (Path p : files) {
            // Normalise line endings so git autocrlf on Windows can't change the checksum.
            String sql = Files.readString(p).replace("\r\n", "\n");
            String file = p.getFileName().toString();
            out.add(new Migration(file.substring(0, file.length() - 4), sql, sha256(sql)));
        }
        return out;
    }

    /** Writes the next numbered file, e.g. 0002_add_bio.sql, and returns its path. */
    public static Path create(Path dir, String name, String sql) throws IOException {
        Files.createDirectories(dir);
        int max = 0;
        try (Stream<Path> s = Files.list(dir)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                Matcher m = FILE.matcher(p.getFileName().toString());
                if (m.matches()) max = Math.max(max, Integer.parseInt(m.group(1)));
            }
        }
        String slug = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (slug.isEmpty()) slug = "migration";
        Path file = dir.resolve(String.format("%04d_%s.sql", max + 1, slug));
        Files.writeString(file, sql);
        return file;
    }

    static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}