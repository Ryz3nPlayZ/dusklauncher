package dev.dusk.client.modules.render;

import dev.dusk.client.mixin.FoodItemAccessor;
import dev.dusk.client.mixin.HungerManagerAccessor;
import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.ChoiceSetting;
import dev.dusk.client.module.setting.IntSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.gui.GuiElement;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.entity.living.effect.StatusEffect;
import net.minecraft.entity.living.player.HungerManager;
import net.minecraft.item.FoodItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.resource.Identifier;
import net.minecraft.server.entity.living.player.ServerPlayerEntity;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.world.Difficulty;

import java.util.List;
import java.util.Random;

/**
 * AppleSkin (Unlicense, squeek502 — see NOTICE), ported to 1.8.9: saturation
 * drawn over the hunger bar, a flashing preview of the hunger, saturation and
 * health the held food restores, the exhaustion underlay behind the hunger
 * bar, and food values in food tooltips. Same options as the modern module,
 * minus the off-hand one (1.8.9 has no off hand); tooltips get a text line
 * instead of icons.
 *
 * <p>1.8.9 servers send saturation with every health update, so that overlay
 * works anywhere; exhaustion is never sent, so it is only read off the
 * integrated server in singleplayer.
 */
public class HungerInfo extends Module {
    private static final Identifier ICONS = new Identifier("duskclient", "textures/hud/appleskin_icons.png");
    private static final String ALWAYS = "Always", SHIFT = "Holding Shift", NEVER = "Never";
    private static final float MAX_EXHAUSTION = 4.0F;
    // 1.8.9 heals one point per 80 ticks at 18+ food and charges 3 exhaustion for it; no fast regen yet
    private static final float REGEN_EXHAUSTION_INCREMENT = 3.0F;
    private static final int ICON = 9;
    private static final int[] ORIGIN = {0, 0};

    private static HungerInfo instance;

    private final ChoiceSetting tooltip = add(new ChoiceSetting("tooltip", "Food values in tooltips", ALWAYS, ALWAYS, SHIFT, NEVER));
    private final BoolSetting saturationOverlay = add(new BoolSetting("saturationOverlay", "Saturation overlay", true));
    private final BoolSetting foodValuesOverlay = add(new BoolSetting("foodValuesOverlay", "Held food preview", true));
    private final BoolSetting exhaustionUnderlay = add(new BoolSetting("exhaustionUnderlay", "Exhaustion underlay", true));
    private final BoolSetting healthOverlay = add(new BoolSetting("healthOverlay", "Health restored preview", true));
    private final BoolSetting vanillaAnimations = add(new BoolSetting("vanillaAnimations", "Follow vanilla icon shake", true));
    private final IntSetting maxFlashAlpha = add(new IntSetting("maxFlashAlpha", "Preview flash opacity", 65, 0, 100, 5, "%"));

    private float unclampedFlashAlpha;
    private float flashAlpha;
    private byte alphaDir = 1;

    private final Random random = new Random();
    private int[][] food = new int[10][2];
    private int[][] health = new int[0][];

    public HungerInfo() {
        super("hungerinfo", "Hunger & Food Saturation", Category.RENDER,
                "AppleSkin: your food saturation and exhaustion on the hunger bar, what held food restores, and food values in tooltips.");
        instance = this;
        setEnabled(true);
    }

    private static HungerInfo active() {
        HungerInfo m = instance;
        return m != null && m.enabled() ? m : null;
    }

    @Override
    public void tick() {
        unclampedFlashAlpha += alphaDir * 0.125F;
        if (unclampedFlashAlpha >= 1.5F) {
            alphaDir = -1;
        } else if (unclampedFlashAlpha <= -0.5F) {
            alphaDir = 1;
        }
        flashAlpha = Math.max(0F, Math.min(1F, unclampedFlashAlpha)) * Math.max(0F, Math.min(1F, maxFlashAlpha.get() / 100F));
        syncFromIntegratedServer();
    }

    /** Singleplayer: exhaustion is only known server side, so read it where the server keeps it. */
    private static void syncFromIntegratedServer() {
        Minecraft mc = Minecraft.getInstance();
        IntegratedServer server = mc.getServer();
        if (server == null || mc.player == null || server.getPlayerManager() == null) return;
        ServerPlayerEntity serverPlayer = server.getPlayerManager().get(mc.player.getUuid());
        if (serverPlayer == null) return;
        HungerManager food = serverPlayer.getHungerManager();
        mc.player.getHungerManager().setSaturationLevel(food.getSaturationLevel());
        exhaustion(mc.player.getHungerManager(), exhaustion(food));
    }

    private static float exhaustion(HungerManager food) {
        return ((HungerManagerAccessor) food).dusk$getExhaustion();
    }

    private static void exhaustion(HungerManager food, float value) {
        ((HungerManagerAccessor) food).dusk$setExhaustion(value);
    }

    // ---- HUD, called from HungerHudMixin inside GameGui.renderStatusBars ----

    /** Before vanilla draws the shanks, so the exhaustion bar sits behind them. */
    public static void onPreRenderFood(int right, int top) {
        HungerInfo m = active();
        LocalClientPlayerEntity player = Minecraft.getInstance().player;
        if (m == null || player == null || !m.exhaustionUnderlay.get()) return;
        float ratio = Math.min(1, Math.max(0, exhaustion(player.getHungerManager()) / MAX_EXHAUSTION));
        int width = (int) (ratio * 81);
        blit(ICONS, right - width, top, 81 - width, 18, width, ICON, 0.75F);
        restore();
    }

    /** After vanilla drew hearts and shanks: saturation, then the held-food previews. */
    public static void onRenderBars(int left, int right, int top, int ticks) {
        HungerInfo m = active();
        LocalClientPlayerEntity player = Minecraft.getInstance().player;
        if (m == null || player == null || !m.shouldRenderAnyOverlays()) return;
        m.offsets(player, ticks);
        HungerManager stats = player.getHungerManager();
        boolean drawFood = player.vehicle == null;
        boolean saturation = m.saturationOverlay.get();

        if (drawFood && saturation) m.drawSaturationOverlay(0, stats.getSaturationLevel(), right, top, 1F);

        ItemStack held = player.getItemInHand();
        FoodItem food = held != null && held.getItem() instanceof FoodItem f
                && player.canEat(((FoodItemAccessor) f).dusk$alwaysEdible()) ? f : null;
        if (food == null) {
            m.resetFlash();
            restore();
            return;
        }
        int foodHunger = food.getHungerPoints(held);
        float foodSaturationIncrement = foodHunger * food.getSaturation(held) * 2.0F;

        if (drawFood && m.foodValuesOverlay.get()) {
            m.drawHungerOverlay(foodHunger, stats.getFoodLevel(), right, top, m.flashAlpha, rotten(food));
            int newFoodValue = stats.getFoodLevel() + foodHunger;
            float newSaturationValue = stats.getSaturationLevel() + foodSaturationIncrement;
            if (saturation) {
                float saturationGained = newSaturationValue > newFoodValue
                        ? newFoodValue - stats.getSaturationLevel() : foodSaturationIncrement;
                m.drawSaturationOverlay(saturationGained, stats.getSaturationLevel(), right, top, m.flashAlpha);
            }
        }

        if (m.shouldShowEstimatedHealth(player)) {
            float currentHealth = player.getHealth();
            float modifiedHealth = Math.min(currentHealth + estimatedHealthIncrement(player, held, food, foodHunger,
                    foodSaturationIncrement), player.getMaxHealth());
            if (currentHealth < modifiedHealth) m.drawHealthOverlay(player, currentHealth, modifiedHealth, left, top, m.flashAlpha);
        }
        restore();
    }

    private void drawSaturationOverlay(float saturationGained, float saturationLevel, int right, int top, float alpha) {
        if (saturationLevel + saturationGained < 0) return;
        float modifiedSaturation = Math.max(0, Math.min(saturationLevel + saturationGained, 20));
        int startSaturationBar = 0;
        int endSaturationBar = (int) Math.ceil(modifiedSaturation / 2.0F);
        // when drawing the gained saturation, start from the tail of the current saturation
        if (saturationGained != 0) startSaturationBar = (int) Math.max(saturationLevel / 2.0F, 0);

        for (int i = startSaturationBar; i < endSaturationBar; ++i) {
            int[] offset = i < food.length ? food[i] : ORIGIN;
            float effectiveSaturationOfBar = (modifiedSaturation / 2.0F) - i;
            int u = 0;
            if (effectiveSaturationOfBar >= 1) u = 3 * ICON;
            else if (effectiveSaturationOfBar > .5) u = 2 * ICON;
            else if (effectiveSaturationOfBar > .25) u = ICON;
            blit(ICONS, right + offset[0], top + offset[1], u, 0, ICON, ICON, alpha);
        }
    }

    private void drawHungerOverlay(int hungerRestored, int foodLevel, int right, int top, float alpha, boolean rotten) {
        if (hungerRestored <= 0) return;
        int modifiedFood = Math.max(0, Math.min(20, foodLevel + hungerRestored));
        int startFoodBars = Math.max(0, foodLevel / 2);
        int endFoodBars = (int) Math.ceil(modifiedFood / 2.0F);
        // vanilla icons.png: shank background at u=16 (133 when hungry), full at 52 (88), half at 61 (97)
        int effect = rotten ? 36 : 0;
        for (int i = startFoodBars; i < endFoodBars; ++i) {
            int[] offset = i < food.length ? food[i] : ORIGIN;
            int x = right + offset[0];
            int y = top + offset[1];
            blit(GuiElement.ICONS_LOCATION, x, y, rotten ? 133 : 16, 27, ICON, ICON, alpha * 0.25F);
            boolean isHalf = i * 2 + 1 == modifiedFood;
            blit(GuiElement.ICONS_LOCATION, x, y, (isHalf ? 61 : 52) + effect, 27, ICON, ICON, alpha);
        }
    }

    private void drawHealthOverlay(LocalClientPlayerEntity player, float health, float modifiedHealth, int left, int top, float alpha) {
        if (modifiedHealth <= health) return;
        int fixedModifiedHealth = (int) Math.ceil(modifiedHealth);
        int v = player.world.getData().isHardcore() ? 45 : 0;
        int startHealthBars = (int) Math.max(0, (Math.ceil(health) / 2.0F));
        int endHealthBars = (int) Math.max(0, Math.ceil(modifiedHealth / 2.0F));
        for (int i = startHealthBars; i < endHealthBars; ++i) {
            int[] offset = i < this.health.length ? this.health[i] : ORIGIN;
            int x = left + offset[0];
            int y = top + offset[1];
            blit(GuiElement.ICONS_LOCATION, x, y, 16, v, ICON, ICON, alpha * 0.25F);
            boolean isHalf = i * 2 + 1 == fixedModifiedHealth;
            blit(GuiElement.ICONS_LOCATION, x, y, isHalf ? 61 : 52, v, ICON, ICON, alpha);
        }
    }

    private boolean shouldRenderAnyOverlays() {
        return foodValuesOverlay.get() || saturationOverlay.get() || healthOverlay.get();
    }

    private void resetFlash() {
        unclampedFlashAlpha = flashAlpha = 0;
        alphaDir = 1;
    }

    private boolean shouldShowEstimatedHealth(LocalClientPlayerEntity player) {
        if (!healthOverlay.get()) return false;
        // no offsets means health is too large to draw
        if (health.length == 0) return false;
        // health comes back faster on peaceful
        if (player.world.getDifficulty() == Difficulty.PEACEFUL) return false;
        // anything else changing health would make the estimate confusing
        if (player.getHungerManager().getFoodLevel() >= 18) return false;
        if (player.hasStatusEffect(StatusEffect.POISON)) return false;
        if (player.hasStatusEffect(StatusEffect.WITHER)) return false;
        if (player.hasStatusEffect(StatusEffect.REGENERATION)) return false;
        return true;
    }

    // ---- food math (AppleSkin's FoodHelper, with 1.8.9's regen rules) ----

    private static boolean rotten(FoodItem food) {
        return ((FoodItemAccessor) food).dusk$effect() == StatusEffect.HUNGER.id;
    }

    private static float estimatedHealthIncrement(LocalClientPlayerEntity player, ItemStack stack, FoodItem item,
                                                  int nutrition, float saturation) {
        if (!player.needsHealing()) return 0;
        HungerManager stats = player.getHungerManager();
        int foodLevel = Math.min(stats.getFoodLevel() + nutrition, 20);
        float healthIncrement = 0;
        if (foodLevel >= 18) {
            float saturationLevel = Math.min(stats.getSaturationLevel() + saturation, (float) foodLevel);
            healthIncrement = naturalRegen(foodLevel, saturationLevel, exhaustion(stats));
        }
        return healthIncrement + regenerationHealth(stack, item);
    }

    private static float naturalRegen(int foodLevel, float saturationLevel, float exhaustionLevel) {
        if (!Float.isFinite(exhaustionLevel) || !Float.isFinite(saturationLevel)) return 0;
        float health = 0;
        while (foodLevel >= 18) {
            while (exhaustionLevel > MAX_EXHAUSTION) {
                exhaustionLevel -= MAX_EXHAUSTION;
                if (saturationLevel > 0) saturationLevel = Math.max(saturationLevel - 1, 0);
                else foodLevel -= 1;
            }
            if (foodLevel >= 18) {
                health += 1;
                exhaustionLevel += REGEN_EXHAUSTION_INCREMENT;
            }
        }
        return health;
    }

    /** Regeneration from the food itself: golden apples (the enchanted one hard-codes Regen V for 30 s). */
    private static float regenerationHealth(ItemStack stack, FoodItem item) {
        int duration, amplifier;
        if (item == Items.GOLDEN_APPLE && stack.getMetadata() > 0) {
            duration = 600;
            amplifier = 4;
        } else {
            FoodItemAccessor a = (FoodItemAccessor) item;
            if (a.dusk$effect() != StatusEffect.REGENERATION.id) return 0;
            duration = a.dusk$duration() * 20;
            amplifier = a.dusk$multiplier();
        }
        return (float) Math.floor(duration / Math.max(50 >> amplifier, 1));
    }

    // ---- tooltip, called from FoodTooltipMixin ----

    public static void addTooltip(ItemStack stack, List<String> lines) {
        HungerInfo m = active();
        if (m == null || stack == null || !(stack.getItem() instanceof FoodItem food)) return;
        if (!(m.tooltip.is(ALWAYS) || m.tooltip.is(SHIFT) && Screen.isShiftDown())) return;
        int hunger = food.getHungerPoints(stack);
        float saturation = hunger * food.getSaturation(stack) * 2.0F;
        if (hunger == 0 && saturation == 0) return;
        lines.add((rotten(food) ? "§2" : "§6") + "Hunger " + hunger
                + " §7| §eSaturation " + String.format(java.util.Locale.ROOT, "%.1f", saturation));
    }

    // ---- helpers ----

    private static void blit(Identifier tex, int x, int y, int u, int v, int w, int h, float alpha) {
        Minecraft.getInstance().getTextureManager().bind(tex);
        GlStateManager.enableBlend();
        GlStateManager.color4f(1, 1, 1, alpha);
        GuiElement.drawTexture(x, y, u, v, w, h, 256, 256);
    }

    /** Vanilla goes on to draw air bubbles from icons.png without rebinding it. */
    private static void restore() {
        GlStateManager.color4f(1, 1, 1, 1);
        Minecraft.getInstance().getTextureManager().bind(GuiElement.ICONS_LOCATION);
    }

    /**
     * Where each heart and shank sits, shake included, from vanilla's seed
     * in the order 1.8.9 draws them, so the shake matches vanilla's.
     */
    private void offsets(LocalClientPlayerEntity player, int ticks) {
        float absorption = (float) Math.ceil(player.getAbsorption());
        int healthBars = (int) Math.ceil((player.getMaxHealth() + absorption) / 2.0F);
        if (healthBars < 0 || healthBars > 1000) healthBars = 0;
        int healthRows = (int) Math.ceil(healthBars / 10.0F);
        int healthRowHeight = Math.max(10 - (healthRows - 2), 3);

        boolean shakeHealth = false, shakeFood = false;
        if (vanillaAnimations.get()) {
            HungerManager hunger = player.getHungerManager();
            shakeFood = hunger.getSaturationLevel() <= 0.0F && ticks % (hunger.getFoodLevel() * 3 + 1) == 0;
            shakeHealth = Math.ceil(player.getHealth()) <= 4;
        }
        random.setSeed((long) (ticks * 312871)); // vanilla multiplies as int
        if (health.length != healthBars) health = new int[healthBars][2];

        // left aligned, multiple rows, last heart first
        for (int i = healthBars - 1; i >= 0; --i) {
            int row = (int) Math.ceil((i + 1) / 10.0F) - 1;
            health[i][0] = i % 10 * 8;
            health[i][1] = -(row * healthRowHeight) + (shakeHealth ? random.nextInt(2) : 0);
        }
        // right aligned, one row
        for (int i = 0; i < 10; ++i) {
            food[i][0] = -(i * 8) - 9;
            food[i][1] = shakeFood ? random.nextInt(3) - 1 : 0;
        }
    }
}
