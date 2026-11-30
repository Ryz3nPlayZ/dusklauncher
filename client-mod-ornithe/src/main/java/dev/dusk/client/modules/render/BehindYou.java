package dev.dusk.client.modules.render;

import dev.dusk.client.compat.Input;
import dev.dusk.client.module.Category;
import dev.dusk.client.module.Module;
import dev.dusk.client.module.setting.BoolSetting;
import dev.dusk.client.module.setting.ChoiceSetting;
import dev.dusk.client.module.setting.IntSetting;
import dev.dusk.client.module.setting.KeySetting;
import net.minecraft.client.Minecraft;

/**
 * Port of Polyfrost's BehindYouV3 (SnapLook): keys that flip the camera to
 * the back or front view and back, with an eased zoom-out and an FOV of its
 * own for each third-person view. 1.8.9 port: views are vanilla's
 * perspective ints (0 first person, 1 back, 2 front); the camera mixins read
 * {@link #level} and {@link #fov}, and an eased return to first person keeps
 * the third-person view on until the zoom lands.
 */
public class BehindYou extends Module {
    private static final String HOLD = "Hold", TOGGLE = "Toggle";
    private static final String OFF = "Off", ENTER = "Enter", RETURN = "Return", BOTH = "Both";
    private static final int FIRST = 0, BACK = 1, FRONT = 2, NONE = -1;

    // blocks from the target at which the eased zoom counts as arrived for the first-person switch
    private static final float ARRIVAL_EPSILON = 0.5F;
    private static final float VANILLA_DISTANCE = 4F;

    private static BehindYou instance;

    private final KeySetting backKey = add(new KeySetting("behindyou_back", "Back view key", Input.UNKNOWN), "Keybinds");
    private final KeySetting frontKey = add(new KeySetting("behindyou_front", "Front view key", Input.UNKNOWN), "Keybinds");
    private final ChoiceSetting backMode = add(new ChoiceSetting("backKeyMode", "Back view key mode", HOLD, HOLD, TOGGLE), "Keybinds");
    private final ChoiceSetting frontMode = add(new ChoiceSetting("frontKeyMode", "Front view key mode", HOLD, HOLD, TOGGLE), "Keybinds");
    private final BoolSetting enableF5 = add(new BoolSetting("enableF5", "Animate the F5 key", false), "Keybinds");

    private final BoolSetting animate = add(new BoolSetting("animation", "Animation", true), "Animation");
    private final IntSetting speed = add(new IntSetting("animationSpeed", "Animation time", 4, 1, 20, 1, "s").decimals(1), "Animation");
    private final ChoiceSetting backAnim = add(new ChoiceSetting("backAnimation", "Back view animation", BOTH, OFF, ENTER, RETURN, BOTH), "Animation");
    private final ChoiceSetting frontAnim = add(new ChoiceSetting("frontAnimation", "Front view animation", BOTH, OFF, ENTER, RETURN, BOTH), "Animation");

    private final BoolSetting fovEnabled = add(new BoolSetting("fov", "Change FOV", true), "FOV");
    private final IntSetting backFov = add(new IntSetting("backFov", "Back view FOV", 90, 30, 110, 1, ""), "FOV");
    private final IntSetting frontFov = add(new IntSetting("frontFov", "Front view FOV", 90, 30, 110, 1, ""), "FOV");

    private final IntSetting backDistance = add(new IntSetting("backDistance", "Back view distance", 40, 10, 40, 1, "").decimals(1), "Distance");
    private final IntSetting frontDistance = add(new IntSetting("frontDistance", "Front view distance", 40, 10, 40, 1, "").decimals(1), "Distance");

    private final Animation zAnimation = new Animation();
    private final Animation fovAnimation = new Animation();
    private boolean animationsReady;
    private int managedPerspective = NONE;
    /** Easing back to first person: vanilla's view stays at {@link #returnFrom} until the zoom arrives. */
    private boolean returning;
    private int returnFrom;

    private boolean backWasDown, frontWasDown;
    private int seenBackFov, seenFrontFov, seenBackDistance, seenFrontDistance;

    public BehindYou() {
        super("behindyou", "Behind You", Category.RENDER,
                "Keys that flip the camera behind or in front of you, with a smooth zoom and their own FOV.");
        instance = this;
    }

    public static BehindYou active() {
        BehindYou m = instance;
        return m != null && m.enabled() ? m : null;
    }

    @Override
    protected void onEnable() {
        backWasDown = frontWasDown = false;
    }

    @Override
    protected void onDisable() {
        managedPerspective = NONE;
        if (returning) mc().options.perspective = FIRST;
        returning = false;
    }

    private static Minecraft mc() { return Minecraft.getInstance(); }

    private static float vanillaFov() { return mc().options.fov; }

    /** The view BehindYou counts as current: first person once a return has begun. */
    private int view() { return returning ? FIRST : mc().options.perspective; }

    /* ── keys (polled every client tick, so a held key sees its release) ── */

    @Override
    public void tick() {
        Minecraft mc = mc();
        if (returning) {
            // F5 or a world change took the camera over mid-return
            if (mc.options.perspective != returnFrom || mc.player == null) returning = false;
            else if (isFinished()) {
                returning = false;
                mc.options.perspective = FIRST;
            }
        }
        boolean back = mc.screen == null && backKey.held(), front = mc.screen == null && frontKey.held();
        if (back != backWasDown) onKey(back, backMode, BACK);
        if (front != frontWasDown) onKey(front, frontMode, FRONT);
        backWasDown = back;
        frontWasDown = front;
        syncChangedSettings();
    }

    private void onKey(boolean down, ChoiceSetting mode, int view) {
        if (mc().player == null) return;
        if (mode.is(TOGGLE) && !down) return;
        int target;
        if (mode.is(HOLD) && !down) target = FIRST;
        else if (view() == view) target = FIRST;
        else target = view;
        updatePerspective(target);
    }

    /** BehindYou reacts to its sliders live: the active view snaps to the new distance or FOV. */
    private void syncChangedSettings() {
        if (seenBackFov != backFov.get() || seenBackDistance != backDistance.get())
            syncActivePerspective(BACK);
        if (seenFrontFov != frontFov.get() || seenFrontDistance != frontDistance.get())
            syncActivePerspective(FRONT);
        seenBackFov = backFov.get();
        seenFrontFov = frontFov.get();
        seenBackDistance = backDistance.get();
        seenFrontDistance = frontDistance.get();
    }

    /* ── camera state ── */

    public boolean capturesF5() { return enabled() && enableF5.get(); }

    /** F5 with "Animate the F5 key" on: vanilla's cycle, eased. */
    public void cyclePerspective() { updatePerspective((view() + 1) % 3); }

    public boolean isManagingPerspective() {
        int managed = managedPerspective;
        if (managed == NONE) return false;
        if (view() != managed) {
            managedPerspective = NONE;
            return false;
        }
        if (managed == FIRST && !returning && isFinished()
                && (!fovEnabled.get() || fovAnimation.finished)) {
            managedPerspective = NONE;
            return false;
        }
        return true;
    }

    public boolean isFinished() {
        setupAnimations();
        if (zAnimation.finished) return true;
        return Math.abs(zAnimation.value - zAnimation.to) <= ARRIVAL_EPSILON;
    }

    /** The third-person camera distance, eased toward the managed view's target. */
    public float level(float zIn) {
        if (!isManagingPerspective()) return zIn;
        setupAnimations();
        return Math.min(zAnimation.update(), zIn);
    }

    public float fov(float fovIn) {
        if (!fovEnabled.get() || !isManagingPerspective()) return fovIn;
        setupAnimations();
        if (view() == FIRST && fovAnimation.finished && fovAnimation.to != fovIn) {
            fovAnimation.from = fovIn;
            fovAnimation.to = fovIn;
            fovAnimation.finishNow();
        }
        return fovAnimation.update();
    }

    public void updatePerspective(int perspective) {
        int current = view();
        if (current == perspective) return;
        if (!isManagingPerspective()) resetAnimationsToVanilla(current);

        float z = 0.3F, targetFov = vanillaFov();
        if (perspective != FIRST) {
            z = distance(perspective);
            targetFov = viewFov(perspective);
        }
        boolean animated = shouldAnimate(current, perspective);

        setTargetLevel(z, targetFov, animated);
        if (animated && current != FIRST && perspective != FIRST) {
            zAnimation.from = 0.3F;
            zAnimation.reset(durationNanos());
        }

        managedPerspective = perspective;
        if (perspective == FIRST && animated) {
            returning = true;
            returnFrom = mc().options.perspective;
        } else {
            returning = false;
            mc().options.perspective = perspective;
        }
    }

    private boolean shouldAnimate(int from, int to) {
        if (!animate.get()) return false;
        boolean back = to == FIRST;
        int view = back ? from : to;
        ChoiceSetting mode;
        if (view == FRONT) mode = frontAnim;
        else if (view == BACK) mode = backAnim;
        else return false;
        return back ? mode.is(RETURN) || mode.is(BOTH) : mode.is(ENTER) || mode.is(BOTH);
    }

    private void resetAnimationsToVanilla(int perspective) {
        setupAnimations();
        zAnimation.to = perspective == FIRST ? 0F : VANILLA_DISTANCE;
        zAnimation.finishNow();
        fovAnimation.to = vanillaFov();
        fovAnimation.finishNow();
    }

    private void setTargetLevel(float z, float targetFov, boolean animated) {
        setupAnimations();
        zAnimation.to = z;
        if (animated) {
            zAnimation.from = zAnimation.value;
            zAnimation.reset(durationNanos());
        } else {
            zAnimation.finishNow();
        }

        if (!fovEnabled.get()) return;
        fovAnimation.to = targetFov;
        if (animated) {
            fovAnimation.from = fovAnimation.value;
            fovAnimation.reset(durationNanos());
        } else {
            fovAnimation.finishNow();
        }
    }

    private void setupAnimations() {
        if (animationsReady) return;
        animationsReady = true;
        int type = mc().options.perspective;
        float z = type != FIRST ? distance(type) : 0F;
        float f = type != FIRST ? viewFov(type) : vanillaFov();
        zAnimation.from = zAnimation.to = z;
        zAnimation.finishNow();
        fovAnimation.from = fovAnimation.to = f;
        fovAnimation.finishNow();
    }

    private void syncActivePerspective(int perspective) {
        if (!isManagingPerspective() || view() != perspective) return;
        setupAnimations();
        zAnimation.to = distance(perspective);
        zAnimation.finishNow();
        fovAnimation.to = viewFov(perspective);
        fovAnimation.finishNow();
    }

    private float distance(int view) {
        return (view == FRONT ? frontDistance : backDistance).get() / 10F;
    }

    private float viewFov(int view) {
        return (view == FRONT ? frontFov : backFov).get();
    }

    private long durationNanos() { return speed.get() * 100_000_000L; }

    /** easeOutQuart over wall-clock time, so the length never depends on framerate. */
    private static final class Animation {
        float from, to, value;
        boolean finished = true;
        private long startNanos, durationNanos = 1;

        float update() {
            if (finished) return value;
            double t = Math.clamp((System.nanoTime() - startNanos) / (double) durationNanos, 0.0, 1.0);
            double inv = 1.0 - t;
            value = (float) (1.0 - inv * inv * inv * inv) * (to - from) + from;
            if (t >= 1.0) finished = true;
            return value;
        }

        void reset(long duration) {
            durationNanos = Math.max(1, duration);
            startNanos = System.nanoTime();
            finished = false;
            value = from;
        }

        void finishNow() {
            finished = true;
            value = to;
        }
    }
}
