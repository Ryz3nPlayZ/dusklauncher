package dev.dusk.client.render.nametag;

import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.ResourceLocation;

/** The duskclient:badge bitmap font; 1.21.9–1.21.10 still name it with a ResourceLocation. */
public final class NametagFont {
    public static final FontDescription BADGE = new FontDescription.Resource(ResourceLocation.fromNamespaceAndPath("duskclient", "badge"));

    private NametagFont() {}
}
