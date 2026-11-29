package dev.dusk.client.module.setting;

import net.minecraft.client.Minecraft;
import net.minecraft.client.options.KeyBinding;
import net.fabricmc.loader.api.FabricLoader;
import net.ornithemc.osl.keybinds.api.KeybindRegistry;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * A module's key: a vanilla key binding (key.duskclient.id, also listed under
 * Controls), so options.txt keeps it rather than the module config.
 */
public class KeySetting extends Setting<Integer> {
    private final KeyBinding binding;

    public KeySetting(String id, String name, int defaultKey) {
        super(id, name, defaultKey);
        this.binding = KeybindRegistry.register(new KeyBinding("key.duskclient." + id, defaultKey, "Dusk Client"));
        ALL.add(binding);
    }

    private static final List<KeyBinding> ALL = new ArrayList<>();

    /**
     * Dusk's keys are added once the client is up, after options.txt was read,
     * so they start on their defaults: this gives every one made so far (and
     * {@code extra}) the code options.txt saved for it.
     */
    public static void applySaved(Minecraft mc, KeyBinding... extra) {
        List<KeyBinding> keys = new ArrayList<>(ALL);
        for (KeyBinding k : extra) if (k != null) keys.add(k);
        Path file = FabricLoader.getInstance().getGameDir().resolve("options.txt");
        try {
            if (!Files.isRegularFile(file)) return;
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                if (!line.startsWith("key_")) continue;
                int colon = line.lastIndexOf(':');
                if (colon < 0) continue;
                String name = line.substring(4, colon);
                for (KeyBinding k : keys) {
                    if (!k.getName().equals(name)) continue;
                    try {
                        k.setKeyCode(Integer.parseInt(line.substring(colon + 1).trim()));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        } catch (Exception ignored) {
            // unreadable options: the defaults stand
        }
        KeyBinding.resetMapping();
    }

    public KeyBinding binding() { return binding; }

    /** The modern build's name for {@link #binding}. */
    public KeyBinding mapping() { return binding; }

    @Override
    public Integer get() { return binding.getKeyCode(); }

    @Override
    public void set(Integer code) {
        binding.setKeyCode(code);
        KeyBinding.resetMapping();
        Minecraft.getInstance().options.save();
    }

    @Override
    public void reset() { set(binding.getDefaultKeyCode()); }

    /** Whether the key is physically held right now (works for mouse buttons too). */
    public boolean held() { return dev.dusk.client.util.Keys.isDown(binding.getKeyCode()); }

    @Override
    public Object save() { return null; }

    @Override
    public void load(Object raw) {}
}
