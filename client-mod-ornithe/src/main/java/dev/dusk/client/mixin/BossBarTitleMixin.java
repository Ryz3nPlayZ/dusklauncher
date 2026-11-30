package dev.dusk.client.mixin;

import dev.dusk.client.modules.render.BossBarTweaks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GameGui;
import net.minecraft.client.render.Window;
import net.minecraft.client.render.platform.GlStateManager;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Boss Bar Tweaks: hide, scale and move the boss bar and the title/subtitle. */
@Mixin(GameGui.class)
public abstract class BossBarTitleMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow private int titleTime;

    @Unique private boolean dusk$bossPushed;

    @Inject(method = "renderBossBars", at = @At("HEAD"), cancellable = true)
    private void dusk$bossBefore(CallbackInfo ci) {
        if (BossBarTweaks.bossHidden()) {
            ci.cancel();
            return;
        }
        float scale = BossBarTweaks.bossScale();
        int y = BossBarTweaks.bossY();
        dusk$bossPushed = scale != 1.0F || y != 0;
        if (!dusk$bossPushed) return;
        float half = new Window(minecraft).getWidth() / 2.0F;
        GlStateManager.pushMatrix();
        GlStateManager.translatef(half, y, 0.0F);
        GlStateManager.scalef(scale, scale, 1.0F);
        GlStateManager.translatef(-half, 0.0F, 0.0F);
    }

    @Inject(method = "renderBossBars", at = @At("RETURN"))
    private void dusk$bossAfter(CallbackInfo ci) {
        if (dusk$bossPushed) GlStateManager.popMatrix();
        dusk$bossPushed = false;
    }

    /** The "is a title showing" check: a hidden title never draws. */
    @Redirect(method = "render(F)V", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lnet/minecraft/client/gui/GameGui;titleTime:I", ordinal = 0), require = 0)
    private int dusk$titleShown(GameGui self) {
        return BossBarTweaks.titleHidden() ? 0 : titleTime;
    }

    /** The title's centre: moved and scaled around it. */
    @Redirect(method = "render(F)V", slice = @Slice(from = @At(value = "CONSTANT", args = "stringValue=titleAndSubtitle")),
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/platform/GlStateManager;translatef(FFF)V", ordinal = 0),
            require = 0)
    private void dusk$titlePlace(float x, float y, float z) {
        GlStateManager.translatef(x, y + BossBarTweaks.titleY(), z);
        float scale = BossBarTweaks.titleScale();
        if (scale != 1.0F) GlStateManager.scalef(scale, scale, 1.0F);
    }
}
