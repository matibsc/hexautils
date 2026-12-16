package dev.matibsc.hexautils.client.control;

import net.minecraft.text.Text;
import net.minecraft.text.MutableText;
import net.minecraft.util.Language;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Buttons use English; panel labels and feedback use Spanish independently of the client language. */
final class PanelText {
    private static final Map<String, String> ENGLISH = load("en_us");
    private static final Map<String, String> SPANISH = load("es_es");

    private static Map<String, String> load(String locale) {
        try (var input = PanelText.class.getResourceAsStream("/assets/hexautils/lang/"+locale+".json")) {
            if (input == null) throw new IllegalStateException("Missing panel translations: "+locale);
            Map<String, String> translations = new HashMap<>();
            Language.load(input, translations::put);
            return Map.copyOf(translations);
        } catch (IOException error) {
            throw new UncheckedIOException("Cannot load panel translations: "+locale, error);
        }
    }

    static MutableText text(String value) {
        if (!value.startsWith("hexautils.ui.") && !value.startsWith("hexautils.message.")) return Text.literal(value);
        String[] parts = value.split("\\|", -1);
        return text(parts[0], (Object[])Arrays.copyOfRange(parts, 1, parts.length));
    }
    static MutableText text(String key, Object... args) {
        return format(SPANISH, key, args);
    }
    static MutableText button(String key, Object... args) {
        return format(ENGLISH, key, args);
    }
    private static MutableText format(Map<String, String> translations, String key, Object... args) {
        String template = translations.getOrDefault(key, key);
        if (args.length == 0) return Text.literal(template);
        Object[] values = Arrays.stream(args).map(value -> value instanceof Text text ? text.getString() : value).toArray();
        return Text.literal(String.format(Locale.ROOT, template, values));
    }
}
