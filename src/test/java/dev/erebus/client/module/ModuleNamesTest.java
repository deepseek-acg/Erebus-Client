package dev.erebus.client.module;

import dev.erebus.client.render.font.Icon;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Module names, current and former, across the whole client. Saved settings, module sets and macros refer to modules by
 * name, so a name two modules claim would load one's settings into the other. The modules need a running game to be
 * built, so this reads their sources.
 */
class ModuleNamesTest {
    private static final Path MODULES = Path.of("src/main/java/dev/erebus/client/module");
    private static final Pattern NAME = Pattern.compile("super\\(\\s*\"([^\"]+)\"\\s*,\\s*\"");
    private static final Pattern FORMER = Pattern.compile("formerNames\\(\\)\\s*\\{\\s*return new String\\[]\\{([^}]*)}");
    private static final Pattern PRESETS = Pattern.compile("List\\.of\\(((?:\\s*\"[^\"]*\"\\s*,?)+)\\)");
    private static final Pattern QUOTED = Pattern.compile("\"([^\"]+)\"");

    /** Every module file's current name, then its former ones. */
    private static Map<Path, List<String>> names() throws IOException {
        Map<Path, List<String>> out = new HashMap<>();
        try (Stream<Path> files = Files.walk(MODULES)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file);
                Matcher name = NAME.matcher(source);
                if (!source.contains("extends") || !name.find()) continue;
                List<String> all = new ArrayList<>(List.of(name.group(1)));
                Matcher former = FORMER.matcher(source);
                if (former.find()) {
                    Matcher each = QUOTED.matcher(former.group(1));
                    while (each.find()) all.add(each.group(1));
                }
                out.put(file, all);
            }
        }
        return out;
    }

    @Test
    void noNameBelongsToTwoModules() throws IOException {
        Map<Path, List<String>> names = names();
        assertTrue(names.size() > 50, "found only " + names.size() + " modules");
        Map<String, Path> owners = new HashMap<>();
        for (Map.Entry<Path, List<String>> module : names.entrySet()) {
            for (String name : module.getValue()) {
                Path other = owners.put(name.toLowerCase(Locale.ROOT), module.getKey());
                assertNull(other, name + " is claimed by " + other + " and " + module.getKey());
            }
        }
    }

    @Test
    void theDefaultSetsUseCurrentNames() throws IOException {
        List<String> current = names().values().stream().map(all -> all.get(0)).toList();
        String source = Files.readString(Path.of("src/main/java/dev/erebus/client/sets/SetPresets.java"));
        List<String> unknown = new ArrayList<>();
        Matcher lists = PRESETS.matcher(source);
        while (lists.find()) {
            Matcher each = QUOTED.matcher(lists.group(1));
            while (each.find()) if (!current.contains(each.group(1))) unknown.add(each.group(1));
        }
        assertEquals(List.of(), unknown);
    }

    /** Every module has a symbol no other module has, and every Combat module a group to be listed under. */
    @Test
    void everyModuleHasItsOwnSymbol() throws IOException {
        Map<Icon, String> seen = new HashMap<>();
        for (Map.Entry<Path, List<String>> module : names().entrySet()) {
            String name = module.getValue().get(0);
            if (name.equals("Auto Clicker (1.8)")) continue; // shown as the 1.8 side's Auto Clicker, symbol included
            Icon icon = ModuleCatalog.icon(name);
            assertNotNull(icon, name + " has no symbol in ModuleCatalog");
            assertNull(seen.put(icon, name), name + " shares its symbol with another module");
            boolean combat = Files.readString(module.getKey()).contains("Category.COMBAT")
                    || Files.readString(module.getKey()).contains("extends LegacyModule");
            assertEquals(combat, ModuleCatalog.group(name) != null, name + "'s group");
        }
    }
}
