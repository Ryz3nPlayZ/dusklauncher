package dev.dusk.client.render.nametag;

import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;

/** The duskclient:badge bitmap font the Dusk mark is drawn in (a version seam for NametagHooks). */
public final class NametagFont {
    public static final FontDescription BADGE = new FontDescription.Resource(Identifier.fromNamespaceAndPath("duskclient", "badge"));

    private NametagFont() {}
}
