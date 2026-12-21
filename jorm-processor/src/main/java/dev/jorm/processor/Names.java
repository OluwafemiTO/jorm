package dev.jorm.processor;
import java.util.Locale;

final class Names {
    private Names() {}
    static String snake(String s) {
        return s.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
    }
    static String decap(String s) {
        return Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }
}
