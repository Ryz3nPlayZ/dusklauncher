package dev.dusk.client.mixin;

import dev.dusk.client.config.DuskConfig;
import dev.dusk.client.gui.DuskTitleScreen;
import dev.dusk.client.util.Guard;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.menu.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * The vanilla title screen becomes DuskTitleScreen, as the Forge build's GuiOpenEvent did. Like
 * the modern builds, it's left to Dusk+ when Dusk+ is loaded, since Dusk+ brings its own menu.
 */
@Mixin(Minecraft.class)
public abstract class TitleRouteMixin {
    @Shadow public net.minecraft.client.world.ClientWorld world;

    @Unique
    private static final boolean dusk$DUSK_PLUS = FabricLoader.getInstance().isModLoaded("polyplus");

    @ModifyVariable(method = "openScreen", at = @At("HEAD"), argsOnly = true)
    private Screen dusk$routeTitle(Screen screen) {
        // openScreen(null) with no world opens a vanilla TitleScreen further down
        boolean title = screen == null ? world == null : screen.getClass() == TitleScreen.class;
        if (!title || dusk$DUSK_PLUS || !DuskConfig.get().duskTitle) return screen;
        Screen[] out = {screen};
        Guard.run("Dusk title screen", null, () -> out[0] = new DuskTitleScreen());
        return out[0];
    }
}
