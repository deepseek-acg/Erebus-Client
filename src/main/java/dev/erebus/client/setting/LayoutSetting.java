package dev.erebus.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.erebus.client.module.player.layout.Layout;
import dev.erebus.client.module.player.layout.LayoutPlan;
import dev.erebus.client.module.player.layout.SavedStack;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/** A saved inventory, filled from the one there is. It is the player's own, so shared settings leave it out. */
public final class LayoutSetting extends Setting<Layout> {
    private final Supplier<Layout> current;

    /** @param current the inventory there is right now, or null while there is none to read */
    public LayoutSetting(String name, String description, Supplier<Layout> current) {
        super(name, description, Layout.EMPTY);
        this.current = current;
        this.personal = true;
    }

    /** Saves the inventory there is now. False while there is none. */
    public boolean capture() {
        Layout now = current.get();
        if (now == null) return false;
        set(now);
        return true;
    }

    @Override
    public JsonElement toJson() {
        JsonObject out = new JsonObject();
        value.stacks().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> {
            JsonObject stack = new JsonObject();
            stack.addProperty("item", e.getValue().item());
            if (!e.getValue().variant().isEmpty()) stack.addProperty("variant", e.getValue().variant());
            out.add(String.valueOf(e.getKey()), stack);
        });
        return out;
    }

    @Override
    public void fromJson(JsonElement json) {
        if (json == null || !json.isJsonObject()) return;
        Map<Integer, SavedStack> stacks = new HashMap<>();
        for (Map.Entry<String, JsonElement> e : json.getAsJsonObject().entrySet()) {
            if (!e.getKey().matches("\\d{1,2}") || !e.getValue().isJsonObject()) continue;
            int place = Integer.parseInt(e.getKey());
            String item = text(e.getValue().getAsJsonObject(), "item");
            if (!LayoutPlan.isPlace(place) || item.isEmpty()) continue;
            stacks.put(place, new SavedStack(item, text(e.getValue().getAsJsonObject(), "variant")));
        }
        set(new Layout(stacks));
    }

    private static String text(JsonObject from, String key) {
        return from.get(key) instanceof JsonPrimitive p ? p.getAsString() : "";
    }
}
