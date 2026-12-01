package dev.dusk.client.render.nametag;

import net.minecraft.resources.ResourceLocation;

/** The duskclient:badge bitmap font; before 1.21.9 a Style takes the font's id directly. */
public final class NametagFont {
    public static final ResourceLocation BADGE = ResourceLocation.fromNamespaceAndPath("duskclient", "badge");

    private NametagFont() {}
}
