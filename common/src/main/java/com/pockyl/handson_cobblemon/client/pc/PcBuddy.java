package com.pockyl.handson_cobblemon.client.pc;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.RenderablePokemon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;

import java.util.List;
import java.util.Random;

/**
 * The lead of the player's party living on the PC's desktop, as old desktops had a pet walking about: it stands on the
 * taskbar or on a window's title bar and rides along when that window is moved, walks to and fro, looks around, and falls
 * asleep when nobody touches the PC for a while. A click makes it hop with its cry and a heart; dragged, it hangs from the
 * cursor and, let go, falls onto whatever is below. Client only.
 */
final class PcBuddy {
    /** What it can stand on: a window's title bar, or the taskbar when {@code window} is null. */
    record Ground(PcWindow window, int left, int right, int top) {
    }

    private enum Mode {
        STAND, WALK, SLEEP, HELD, FALL
    }

    private static final float SIZE = 56.0F;
    /** Cobblemon's profile leaves this much of the box under the feet. */
    private static final float FEET = 0.16F;
    /** How tall it is taken to be, for clicks and what rises from it. */
    private static final float HEIGHT = SIZE * 0.6F;
    private static final float WALK_SPEED = 15.0F;
    private static final float GRAVITY = 900.0F;
    private static final double SLEEP_AFTER = 12.0;
    private static final double HOP = 0.45;
    private static final double HEART = 1.1;
    private static final float TURN_SPEED = 360.0F;
    private static final ResourceLocation HEART_SPRITE = ResourceLocation.withDefaultNamespace("hud/heart/full");

    private final RenderablePokemon pokemon;
    private final ResourceLocation cry;
    private final FloatingState state = new FloatingState();
    private final Random random = new Random();
    private float x;
    private float y;
    private float fallSpeed;
    private Mode mode = Mode.STAND;
    private double until;
    private boolean right;
    private float yaw = 35.0F;
    private PcWindow on;
    private int onLeft;
    private double hopAt = -10.0;
    private double heartAt = -10.0;
    private double lastFrame = PcDesktop.now();
    private boolean pressing;
    private double pressX;
    private double pressY;
    private float swing;

    private PcBuddy(Pokemon lead) {
        this.pokemon = lead.asRenderablePokemon();
        ResourceLocation species = lead.getSpecies().getResourceIdentifier();
        this.cry = ResourceLocation.fromNamespaceAndPath(species.getNamespace(), "pokemon." + species.getPath() + ".cry");
        this.x = PcDesktop.WIDTH - 70.0F;
        this.y = PcDesktop.TASKBAR_TOP;
        this.until = PcDesktop.now() + 2.0;
    }

    /** The party's lead, or null when the party is empty. */
    static PcBuddy lead() {
        for (Pokemon pokemon : CobblemonClient.INSTANCE.getStorage().getParty()) {
            if (pokemon != null) {
                return new PcBuddy(pokemon);
            }
        }
        return null;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Input, in the desktop's GUI pixels
    // ---------------------------------------------------------------------------------------------------------------

    boolean isAt(double px, double py) {
        return Math.abs(px - x) <= SIZE * 0.35F && py <= y + 1.0F && py >= y - HEIGHT - 4.0F - lift(PcDesktop.now());
    }

    /** True when {@code px, py} is on it: it takes the press. */
    boolean press(double px, double py) {
        if (!isAt(px, py)) {
            return false;
        }
        pressing = true;
        pressX = px;
        pressY = py;
        return true;
    }

    void drag(double px, double py) {
        if (!pressing) {
            return;
        }
        if (mode != Mode.HELD && Math.abs(px - pressX) + Math.abs(py - pressY) > 3.0) {
            mode = Mode.HELD;
            on = null;
        }
        if (mode == Mode.HELD) {
            swing = Mth.clamp(swing + (float) (px - x) * 2.0F, -25.0F, 25.0F);
            x = Mth.clamp((float) px, SIZE / 2.0F, PcDesktop.WIDTH - SIZE / 2.0F);
            y = Mth.clamp((float) py + HEIGHT * 0.7F, HEIGHT, PcDesktop.TASKBAR_TOP);
        }
    }

    void release() {
        if (!pressing) {
            return;
        }
        pressing = false;
        if (mode == Mode.HELD) {
            mode = Mode.FALL;
            fallSpeed = 0.0F;
        } else {
            poke();
        }
    }

    /** Clicked: a hop, its cry and a heart; a sleeping one wakes up. */
    private void poke() {
        double at = PcDesktop.now();
        if (at - hopAt < HOP) {
            return;
        }
        hopAt = at;
        heartAt = at;
        if (mode == Mode.SLEEP || mode == Mode.WALK) {
            stand(at);
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getSoundManager().getSoundEvent(cry) != null) {
            PcDesktop.sound(SoundEvent.createVariableRangeEvent(cry), 1.0F, 0.5F);
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Life
    // ---------------------------------------------------------------------------------------------------------------

    /**
     * One frame of its life: {@code grounds} is what it can stand on this frame, {@code idle} the seconds nobody touched the
     * PC.
     */
    void update(List<Ground> grounds, double idle) {
        double at = PcDesktop.now();
        float dt = (float) Math.min(0.1, at - lastFrame);
        lastFrame = at;
        swing *= (float) Math.pow(0.02, dt);
        switch (mode) {
            case HELD -> {
                return;
            }
            case FALL -> {
                fall(grounds, dt, at);
                return;
            }
            default -> {
            }
        }
        // Standing on something: ride along with a window, fall when it goes or moves away from under it.
        Ground ground = groundUnder(grounds);
        if (ground == null) {
            mode = Mode.FALL;
            fallSpeed = 0.0F;
            on = null;
            return;
        }
        if (mode == Mode.SLEEP && idle < SLEEP_AFTER) {
            stand(at);
        } else if (mode != Mode.SLEEP && idle >= SLEEP_AFTER) {
            mode = Mode.SLEEP;
        }
        if (mode == Mode.WALK) {
            x += (right ? WALK_SPEED : -WALK_SPEED) * dt;
            float margin = SIZE * 0.3F;
            if (x > ground.right() - margin) {
                x = ground.right() - margin;
                right = false;
            } else if (x < ground.left() + margin) {
                x = ground.left() + margin;
                right = true;
            }
            if (at > until) {
                stand(at);
            }
        } else if (mode == Mode.STAND && at > until) {
            mode = Mode.WALK;
            right = random.nextBoolean();
            until = at + 1.5 + random.nextDouble() * 2.5;
        }
    }

    private void stand(double at) {
        mode = Mode.STAND;
        until = at + 1.5 + random.nextDouble() * 3.0;
    }

    /** The ground it stands on, following the window under it; null when there is none. */
    private Ground groundUnder(List<Ground> grounds) {
        if (on != null) {
            for (Ground ground : grounds) {
                if (ground.window() == on) {
                    x += ground.left() - onLeft;
                    y = ground.top();
                    onLeft = ground.left();
                    return x >= ground.left() && x <= ground.right() ? ground : null;
                }
            }
            return null;
        }
        for (Ground ground : grounds) {
            if (ground.window() == null && Math.abs(ground.top() - y) < 0.5F) {
                return ground;
            }
        }
        return null;
    }

    private void fall(List<Ground> grounds, float dt, double at) {
        fallSpeed += GRAVITY * dt;
        float next = y + fallSpeed * dt;
        Ground landed = null;
        for (Ground ground : grounds) {
            if (x >= ground.left() && x <= ground.right() && ground.top() >= y - 0.5F && ground.top() <= next
                    && (landed == null || ground.top() < landed.top())) {
                landed = ground;
            }
        }
        if (landed == null) {
            y = Math.min(next, PcDesktop.TASKBAR_TOP);
            return;
        }
        y = landed.top();
        on = landed.window();
        onLeft = landed.left();
        float margin = SIZE * 0.3F;
        x = Mth.clamp(x, landed.left() + margin, landed.right() - margin);
        if (fallSpeed > 160.0F) {
            hopAt = at - HOP * 0.4;
        }
        stand(at);
    }

    /** How high it is off its ground: a hop after a click or a landing. */
    private float lift(double at) {
        double hop = at - hopAt;
        return hop >= 0.0 && hop < HOP ? (float) Math.sin(Math.PI * hop / HOP) * 10.0F : 0.0F;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Drawing
    // ---------------------------------------------------------------------------------------------------------------

    void render(GuiGraphics graphics, float partialTick) {
        double at = PcDesktop.now();
        float lift = lift(at);
        float target = switch (mode) {
            // 35 shows the face a little to the left: walking it turns its side, nose first, the way it goes.
            case WALK -> right ? -75.0F : 75.0F;
            case HELD, FALL -> 35.0F + swing;
            default -> 35.0F;
        };
        float step = TURN_SPEED * (float) Math.min(0.1, at - lastFrame + 0.016);
        yaw += Mth.clamp(target - yaw, -step, step);
        PoseType pose = switch (mode) {
            case WALK -> PoseType.WALK;
            case SLEEP -> PoseType.SLEEP;
            default -> PoseType.STAND;
        };
        if (mode != Mode.HELD && mode != Mode.FALL) {
            float shadow = SIZE * 0.26F * (1.0F - Math.min(0.5F, lift / 20.0F));
            graphics.fill(Math.round(x - shadow), Math.round(y) - 2, Math.round(x + shadow), Math.round(y), 0x40101830);
        }
        PcPokemon.draw(graphics, pokemon, state, pose, yaw, x, y - SIZE * (1.0F - FEET) - lift, SIZE, partialTick, 1.0F, 1.0F,
                1.0F, 1.0F);

        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 320.0F);
        Font font = Minecraft.getInstance().font;
        double heart = at - heartAt;
        if (heart >= 0.0 && heart < HEART) {
            float rise = (float) (heart / HEART);
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F - rise * rise);
            graphics.blitSprite(HEART_SPRITE, Math.round(x - 4), Math.round(y - HEIGHT - 12 - lift - rise * 14), 9, 9);
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
        if (mode == Mode.SLEEP) {
            for (int i = 0; i < 2; i++) {
                float t = (float) ((at * 0.6 + i * 0.5) % 1.0);
                int alpha = Math.round(255 * (1.0F - t));
                if (alpha > 8) {
                    graphics.drawString(font, "z", Math.round(x + 8 + t * 8), Math.round(y - HEIGHT - t * 14),
                            alpha << 24 | 0xFFFFFF, true);
                }
            }
        }
        graphics.pose().popPose();
    }
}
