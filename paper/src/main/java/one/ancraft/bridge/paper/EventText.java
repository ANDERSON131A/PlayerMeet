package one.ancraft.bridge.paper;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Properties;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/** Localize event components before their translation keys are flattened by Paper. */
final class EventText {
    private static final Properties TEXT = load();
    private static final Pattern SLOT = Pattern.compile("%%|%(?:([0-9]{1,9})\\$)?s");

    private EventText() {}

    private static Properties load() {
        var text = new Properties();
        var stream = EventText.class.getResourceAsStream("event-zh_TW.properties");
        if (stream == null) return text;
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            text.load(reader);
        } catch (IOException | IllegalArgumentException ex) {
            // Keep plugin-provided fallback messages usable with a damaged resource.
            text.clear();
        }
        return text;
    }

    static String render(Component c) {
        if (c == null) return "";
        var out = new StringBuilder();
        if (c instanceof TranslatableComponent message) {
            var args = message.arguments().stream().map(arg -> {
                Object value = arg.value();
                return value instanceof Component child ? render(child) : String.valueOf(value);
            }).toList();
            String template = TEXT.getProperty(message.key(), message.fallback());
            if (template == null) {
                String key = message.key();
                out.append(key.substring(key.lastIndexOf('.') + 1).replace('_', ' '));
                if (!args.isEmpty()) out.append(": ").append(String.join("、", args));
            } else {
                format(out, template, args);
            }
        } else if (c instanceof TextComponent text) {
            out.append(text.content());
        } else {
            out.append(PlainTextComponentSerializer.plainText().serialize(c.children(List.of())));
        }
        for (Component child : c.children()) out.append(render(child));
        return out.toString();
    }

    // Only scan the template: player names and custom item text are literal data.
    private static void format(StringBuilder out, String template, List<String> args) {
        var matcher = SLOT.matcher(template);
        int next = 0, start = 0;
        while (matcher.find()) {
            out.append(template, start, matcher.start());
            if (matcher.group().equals("%%")) {
                out.append('%');
            } else {
                int index = matcher.group(1) == null ? next++ : Integer.parseInt(matcher.group(1)) - 1;
                out.append(index >= 0 && index < args.size() ? args.get(index) : "?");
            }
            start = matcher.end();
        }
        out.append(template, start, template.length());
    }
}
