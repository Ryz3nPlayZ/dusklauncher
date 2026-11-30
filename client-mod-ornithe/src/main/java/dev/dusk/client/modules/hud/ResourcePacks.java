package dev.dusk.client.modules.hud;

import dev.dusk.client.hud.HudContext;
import dev.dusk.client.hud.TextHud;
import dev.dusk.client.module.setting.BoolSetting;
import net.minecraft.client.resource.pack.ResourcePacks.UnopenedPack;

import java.util.ArrayList;
import java.util.List;

/** The resource packs you have turned on, highest priority first. */
public class ResourcePacks extends TextHud {
    private final BoolSetting topOnly = add(new BoolSetting("topOnly", "Only the top pack", false));

    public ResourcePacks() {
        super("resourcepacks", "Resource Packs", "The resource packs you have turned on.");
        setPosition(150, 110);
    }

    @Override
    protected String text(HudContext ctx) {
        // 1.8.9 lists only the user's packs, lowest priority first
        List<String> names = new ArrayList<>();
        for (UnopenedPack p : ctx.mc().getResourcePacks().getSelectedPacks()) {
            String name = p.getName();
            names.add(0, name.endsWith(".zip") ? name.substring(0, name.length() - 4) : name);
        }
        if (names.isEmpty()) return null;
        if (topOnly.get() && names.size() > 1) return names.get(0) + " +" + (names.size() - 1);
        return String.join(", ", names);
    }

    @Override
    protected String sample() {
        return "Faithful 32x";
    }
}
