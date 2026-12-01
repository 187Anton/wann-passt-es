package de.anton.wannpasstes;

import org.springframework.web.util.UriComponentsBuilder;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds relative links with query parameters. Parameters with a {@code null}
 * or blank value are left out; values are encoded strictly, so that reserved
 * characters such as "+" or "&" in user input survive.
 */
final class Links {

    private Links() {
    }

    /** Ordered parameter map that skips {@code null} and blank values. */
    static final class Params {
        private final Map<String, List<String>> values = new LinkedHashMap<>();

        Params add(String name, Object value) {
            if (value != null) {
                String text = value instanceof Enum<?> constant ? constant.name() : value.toString();
                if (!text.isBlank()) {
                    values.computeIfAbsent(name, ignored -> new ArrayList<>()).add(text);
                }
            }
            return this;
        }

        Params addAll(String name, List<?> list) {
            list.forEach(value -> add(name, value));
            return this;
        }

        Params copy() {
            Params copy = new Params();
            values.forEach((name, list) -> copy.values.put(name, new ArrayList<>(list)));
            return copy;
        }

        Params replace(String name, Object value) {
            values.remove(name);
            return add(name, value);
        }

        String toLink(String path) {
            UriComponentsBuilder builder = UriComponentsBuilder.fromPath(path);
            List<String> expanded = new ArrayList<>();
            values.forEach((name, list) -> list.forEach(value -> {
                builder.queryParam(name, "{v" + expanded.size() + "}");
                expanded.add(value);
            }));
            return builder.encode().buildAndExpand(expanded.toArray()).toUriString();
        }
    }

    static Params params() {
        return new Params();
    }
}
