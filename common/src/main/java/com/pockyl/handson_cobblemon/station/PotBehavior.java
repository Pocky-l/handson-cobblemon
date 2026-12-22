package com.pockyl.handson_cobblemon.station;

import com.cobblemon.mod.common.CobblemonNetwork;
import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.block.campfirepot.CampfirePotBlock;
import com.cobblemon.mod.common.block.campfirepot.CookingPotMenu;
import com.cobblemon.mod.common.block.entity.CampfireBlockEntity;
import com.cobblemon.mod.common.item.crafting.CookingPotRecipeBase;
import com.cobblemon.mod.common.net.messages.client.cooking.ToggleCookingPotLidPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.api.client.DiegesisParticles;
import com.pockyl.diegesis.api.client.HandFeel;
import com.pockyl.diegesis.api.client.MenuAccess;
import com.pockyl.diegesis.api.client.MeshShape;
import com.pockyl.diegesis.api.client.NodeView;
import com.pockyl.diegesis.api.client.StationBehavior;
import com.pockyl.diegesis.api.client.StationView;
import com.pockyl.diegesis.api.client.TrackedHand;
import com.pockyl.diegesis.api.event.SceneEvent;
import com.pockyl.diegesis.api.scene.Visual;
import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.net.ModNetwork;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.DoubleSupplier;

/**
 * Cobblemon's campfire pot worked as Hands-On Delight's cooking pot: the pot rests covered; the player takes the lid off by it,
 * drops things into the broth, where they sit and bob, and puts the lid back on to cook (Cobblemon's Cook button). Bowls,
 * bottles and cups the dish is served in wait by the pot instead of going into the broth, and each comes over to be filled
 * when a batch is done. A badge beside the pot shows the dish and how far it is; the recipe book lays a dish in. Every click is
 * one Cobblemon's screen would send, and the grid is laid as that screen has it (see {@link PotRecipes}); recipes, times and
 * results are Cobblemon's.
 */
final class PotBehavior implements StationBehavior {
    private static final SoundEvent PLOP = SoundEvent.createVariableRangeEvent(HandsOnCobblemon.id("station.pot.plop"));
    private static final SoundEvent SLOSH = SoundEvent.createVariableRangeEvent(HandsOnCobblemon.id("station.pot.slosh"));
    /** The grid's cells and the seasoning slots in the order of {@link PotClicks}: menu slots 1 to 12. */
    private static final String[] CELL_NODES = {"cell_0", "cell_1", "cell_2", "cell_3", "cell_4", "cell_5", "cell_6", "cell_7",
            "cell_8", "spice_0", "spice_1", "spice_2"};
    private static final List<String> BADGE_PARTS = List.of("badge", "dial_track", "dial", "preview");

    /** The broth's surface over the floor when full (the nodes stand there), and how much higher what floats lies. */
    private static final float BROTH_DEPTH = 3.0F;
    /** How full the tank (floor to rim, 5 px) is with the broth up: Cobblemon's 3 px; a rocking surface stays inside it. */
    private static final float BROTH_FILL = 0.6F;
    private static final float ITEM_REST = 0.05F;
    /** How far from the middle a floating thing's middle may go: the inside is 10 px wide. */
    private static final float ROOM = 3.5F;
    private static final float ITEM_RADIUS = 1.15F;
    /**
     * Each thing drifts on its own slow path, never round a shared circle: pixels a second at most, how long it takes to
     * change its pace, how soon the wall turns it back (pixels from the edge of its room) and how hard, how far off it keeps
     * from its neighbours (times their radius) and how hard, how fast its own turning goes (degrees a second at most), and how
     * quickly overlaps are pushed apart (a share a second).
     */
    private static final float DRIFT_SPEED = 1.1F;
    private static final float DRIFT_EASE = 1.4F;
    private static final float WALL_SOFT = 1.2F;
    private static final float WALL_PULL = 0.9F;
    private static final float KEEP_OFF = 3.8F;
    private static final float KEEP_OFF_PULL = 0.8F;
    private static final float DRIFT_TURN = 12.0F;
    private static final float SHOULDER_RATE = 5.0F;
    /** Something dropped in falls this long from the cursor; brought from the inventory it flies in this long on an arc. */
    private static final float DROP_TIME = 0.3F;
    private static final float ARRIVE_TIME = 0.5F;
    private static final float ARRIVE_ARC = 3.0F;
    private static final float ARRIVE_STAGGER = 0.16F;
    /** The height over the pot where a dropped thing is let go: a little over the rim. */
    private static final float DROP_HEIGHT = 14.0F;
    /** A dish that comes up out of the broth rises from this deep, this long. */
    private static final float RISE_DEPTH = 1.6F;
    private static final float RISE_TIME = 0.45F;

    /**
     * Where the vessels wait (on the campfire's front log, by the pot's front right corner as the player sees it), as an offset
     * of the nodes from (8, 11, 8); they stand leaning back on the pot, facing the player.
     */
    private static final Vector3f WAIT = new Vector3f(-6.8F, -2.0F, -6.7F);
    private static final float STAND = -65.0F;
    private static final float VESSEL_SCALE = 1.2F;
    /** A vessel waiting next to another stands this much further in. */
    private static final float VESSEL_STEP = 1.1F;
    private static final float VESSEL_ARRIVE = 0.45F;
    /**
     * The vessels hop over to the side the cook came from (seconds each, one after the other), on an arc along the campfire's
     * log to the next corner or over the pot to the opposite one.
     */
    private static final float HOP_TIME = 0.45F;
    private static final float HOP_STAGGER = 0.08F;
    private static final float HOP_ARC_SIDE = 4.0F;
    private static final float HOP_ARC_OVER = 8.5F;

    /** The lid: seconds each way; lifted this much out of the rim, stood on the campfire at this place, leaning in on the rim. */
    private static final float LID_TIME = 0.6F;
    private static final float LID_OUT = 0.6F;
    private static final float LID_UP = 1.05F;
    private static final float LID_REST_Z = 15.3F - 13.0F;
    private static final float LID_REST_Y = 7.03F - 12.0F;
    private static final float LID_STAND = 78.0F;
    /** The lid's origin in the scene: the middle of its underside's back edge. */
    private static final Vector3f LID_HOME = new Vector3f(8.0F, 12.0F, 13.0F);
    /** While it cooks the lid lets steam out under its front edge now and then, lifting it a hair. */
    private static final float RATTLE_EVERY = 1.6F;
    private static final float RATTLE_TIME = 0.3F;
    private static final float RATTLE_DEGREES = 2.5F;
    /** Something offered to the covered pot: the lid knocks once (it has to come off first). */
    private static final float KNOCK_TIME = 0.22F;
    private static final float KNOCK_DEGREES = 6.0F;
    private static final float KNOCK_LIFT = 0.45F;

    /** Steam over the open broth and bubbles in it, by the second, as Delight's pot: hot broth, broth with things in it. */
    private static final float STEAM_HOT = 1.6F;
    private static final float STEAM_SOUP = 3.2F;
    private static final float STEAM_UNDER_LID = 4.0F;
    private static final float BUBBLES_HOT = 0.8F;
    private static final float BUBBLES_SOUP = 2.2F;
    private static final float EDGE_HOT = 4.0F;
    private static final float EDGE_SOUP = 8.0F;
    private static final Vector3f STEAM_RISE = new Vector3f(0.0F, 3.2F, 0.0F);
    private static final Vector3f BUBBLE_RISE = new Vector3f(0.0F, 3.5F, 0.0F);
    /** Delight's pot steam, whiter than the library's; the puffs out of a lifted or rattling lid are thicker. */
    private static final int STEAM_COLOR = 0x6CFFFFFF;
    private static final int PUFF_COLOR = 0xD8F4F1EA;

    /** The badge, as Delight's: a dark plate, the dish, its servings as a stack count, a bar for the batch. */
    private static final ResourceLocation BADGE_TEXTURE = ResourceLocation.fromNamespaceAndPath("minecraft", "block/white_concrete");
    private static final float PIXEL = 0.125F;
    private static final int PLATE_COLOR = 0x8C1E140C;
    private static final int DIAL_COLOR = 0xFFFFCB6B;
    private static final int TRACK_COLOR = 0x50FFF2DC;
    private static final int BAR_LEFT = -7;
    private static final int BAR_TOP = 10;
    private static final int BAR_LENGTH = 14;
    private static final int COUNT_RIGHT = 9;
    private static final int COUNT_TOP = 4;
    /**
     * Under the dish, as the container sits under the meal in Farmer's Delight's pot: the vessel it is taken out in, in a slot of
     * its own (icon pixels: its top, its side). Light with the player's count when they have one; red with the vessel see-through
     * when they have none, as vanilla's recipe book marks what is missing.
     */
    private static final List<String> VESSEL_PARTS = List.of("vessel_slot", "vessel");
    private static final int VESSEL_TOP = 14;
    private static final int VESSEL_SLOT = 12;
    private static final int VESSEL_HELD = 0x5AFFF2DC;
    private static final int VESSEL_MISSING = 0xC8CC3A2C;
    private static final int VESSEL_GHOST = 0x78FFFFFF;
    private static final String[][] DIGITS = {
            {"###", "#.#", "#.#", "#.#", "###"}, {".#.", "##.", ".#.", ".#.", "###"}, {"###", "..#", "###", "#..", "###"},
            {"###", "..#", ".##", "..#", "###"}, {"#.#", "#.#", "###", "..#", "..#"}, {"###", "#..", "###", "..#", "###"},
            {"###", "#..", "###", "#.#", "###"}, {"###", "..#", ".#.", ".#.", ".#."}, {"###", "#.#", "###", "#.#", "###"},
            {"###", "#.#", "###", "..#", "###"}};
    private static final Vector3f ITEM_MIDDLE = new Vector3f(8.0F, 8.0F, 8.0F);
    private static final float APPEAR_FROM = 0.25F;
    private static final float SPECK = 0.08F;

    /**
     * What does not float whole (a liquid, an egg, sugar: {@link KitchenTags}) is brought over the broth by a hand and poured,
     * cracked on a rim or shaken out, as at Delight's pot, with its sizes; one hand node each, at most this many at once. Each way
     * has its own place, so three buckets, an egg and sugar never pile up in one spot: buckets pour one after another right of the
     * middle (small x is the screen's right, small z the front), eggs are knocked on the left rim, sugar is shaken over the back left.
     */
    private static final int HANDS = 4;
    private static final float HAND_SIZE = 2.9F;
    private static final float EGG_SIZE = 2.4F;
    private static final float EGG_INSIDE = 2.6F;
    private static final Vector3f POUR_ONTO = new Vector3f(6.4F, 0.0F, 8.4F);
    private static final Vector3f SHAKE_ONTO = new Vector3f(10.0F, 0.0F, 11.0F);
    /** The middle of the left wall's top (scene pixels), where an egg is knocked, and where its inside lands. */
    private static final Vector3f CRACK_RIM = new Vector3f(13.5F, 13.0F, 8.2F);
    private static final Vector3f CRACK_ONTO = new Vector3f(10.4F, 0.0F, 8.2F);
    /** The next bucket comes once the one before is poured out and set upright, on its way off: never under it. */
    private static final float NEXT_POUR = 0.35F;
    /** An egg's yolk, splashed where its inside lands. */
    private static final int YOLK = 0xFFF2B232;
    private static final int POURED = 0;
    private static final int CRACKED = 1;
    private static final int SHAKEN = 2;
    /** Nobody's hand brought it (a hopper, another player): it comes from this high over the broth. */
    private static final float HAND_FROM = 9.0F;
    /** How far a poured liquid or an egg takes the broth towards its colour, and how fast the broth gets there, per second. */
    private static final float POUR_TINT = 0.3F;
    /** How far a soup waiting to be scooped takes the colour of what is in its bowl. */
    private static final float SOUP_TINT = 0.85F;
    private static final float TINT_SPEED = 4.0F;
    /** What sank, offered back over the broth to an empty hand: see-through, small, a little over the surface. */
    private static final int OFFERED = 0x8CFFFFFF;
    private static final float TAKE_BACK_SCALE = 0.6F;
    private static final float OFFER_LIFT = 1.5F;
    private static final Vector3f SCOOP_ORIGIN = new Vector3f(8.0F, 8.0F, 8.0F);
    private static final float SCOOP_BASE = 0.3F;

    /**
     * Worked by tracked hands (VR). What a hand brought is in the soup where the hand left it, after this long; the book's things set
     * off no further from the pot's middle than this (pixels), wherever the headset looks. A hand this near to what floats takes
     * that and not what sank. The serving scooped into a vessel is waited for this long before the next.
     */
    private static final float BROUGHT_TIME = 0.001F;
    private static final float FROM_COOK = 20.0F;
    private static final float HAND_ON_FLOATER = 2.3F;
    private static final float SCOOP_WAIT = 1.0F;
    /** The ladle: what floats keeps this far off its foot, rings and sloshes come from it this often. */
    private static final float LADLE_PUSH = 2.2F;
    private static final float LADLE_PUSH_RATE = 10.0F;
    private static final float LADLE_RING = 0.09F;
    private static final float LADLE_RING_STRENGTH = 0.17F;
    private static final float LADLE_SLOSH = 0.85F;

    /** The one this client works at, for its book. */
    private static PotBehavior worked;

    private final PotLid lidModel = new PotLid();
    private final ItemStack[] cells = new ItemStack[PotClicks.CELLS];
    private ItemStack result = ItemStack.EMPTY;
    private final Map<String, Floater> floaters = new HashMap<>();
    private final List<Integer> kinds = new ArrayList<>();
    private final String[] cellIds = new String[PotClicks.CELLS];
    /** The cells holding a vessel: they wait by the pot, not in the broth. */
    private final boolean[] standing = new boolean[PotClicks.CELLS];
    private final Map<Integer, Floater> vesselsComing = new HashMap<>();
    private RecipeManager readFrom;
    /** What the grid makes with a vessel left out (when the menu's own lookup, which knows no such thing, finds nothing). */
    private int cookedKey;
    private PotVessels.Cooked cooked;
    private ItemStack cookedDish = ItemStack.EMPTY;
    private List<PotRecipes.Recipe> recipes = List.of();
    private List<Ingredient> ingredients = List.of();
    /** What dishes are served in (bowls, bottles, cups), and the vessel each dish served in one comes in. */
    private Set<Item> vessels = Set.of();
    private Map<Item, Item> dishVessels = Map.of();
    /** Whether a stack (by item and components) is offered at the pot: read once per kind, not per frame. */
    private final Map<Integer, Boolean> usableKinds = new HashMap<>();
    private String color;
    private boolean settled;
    private float time;
    private float broth;
    /** Where the last thing the player dropped in was let go, and how long ago; things from the inventory, how long ago. */
    private Vector3f dropAt;
    private float dropAge = 99.0F;
    private float fromPlayerAge = 99.0F;
    private int fromPlayerCount;

    /** 0 the lid lies on the pot, 1 it stands behind it. */
    private float lid = -1.0F;
    /** What this client last asked Cobblemon's lid to be, until the pot says so. */
    private Boolean lidWanted;
    private float lidWantedFor;
    /** Whether the player took the lid off at this visit: until then the pot is shown covered, whatever Cobblemon's lid is. */
    private boolean lifted;
    private boolean holdingLid;
    private float rattle;
    private float knock = 99.0F;
    private boolean steamOnLift;
    private boolean wasCooking;
    private float steam;
    private float bubbles;
    private float edgeBubbles;
    private float lidSteam;

    /**
     * How far the scene stands turned past the campfire's own facing, degrees north to east; NaN before its first frame. The scene
     * faces whoever opens the pot; the pot, its lid and what floats in it are turned back by this, so they stay as the world has them.
     */
    private float potTurn = Float.NaN;
    /** The pot node's turn as last set; NaN for fresh nodes. */
    private float potTurnShown = Float.NaN;
    /** The side the vessels and the served dishes stand by (a facing's yaw, degrees); NaN before the first frame. */
    private float side = Float.NaN;
    /** The side they stood by before the cook came from another one, and seconds since they set off from it. */
    private float sideBefore;
    private float hop = 99.0F;

    /** The dish's count last seen (a floating dish comes up out of the broth when it grows), and since when it rises. */
    private int seenCount = -1;
    private float riseAge = 99.0F;

    /** The hands at work, what each brings, and what waits for a free hand. */
    private final KitchenMotions.Motion[] going = new KitchenMotions.Motion[HANDS];
    private final ItemStack[] goingStack = new ItemStack[HANDS];
    private final int[] goingWay = new int[HANDS];
    private final List<Brought> waiting = new ArrayList<>();
    /** The cells whose stack went in without floating, and how many of each kind were seen there. */
    private final boolean[] sunkCell = new boolean[PotClicks.CELLS];
    private final Map<Integer, Integer> sunkSeen = new HashMap<>();
    /** The kinds whose stream ran (or whose egg landed): the broth leans towards their colours, read once per kind. */
    private final Set<Integer> tinting = new HashSet<>();
    private final Map<Integer, Integer> tintColors = new HashMap<>();
    private int shownBroth;
    private boolean brothShown;
    private int bubbleColor = 0xFFFFFFFF;
    /**
     * Scooping with an empty hand: the soup of a dish served in a vessel (scooped with its vessel), else the last thing that sank
     * (taken back in its container); its cell (-1 for the dish), the item shown, where it hangs; the dip once clicked.
     */
    private ItemStack takeBack = ItemStack.EMPTY;
    private int takeBackCell = -1;
    private boolean scoopingDish;
    private Item offeredItem;
    private final Vector3f scoopAt = new Vector3f();
    private KitchenMotions.Dip dip;

    /** Tracked hands (VR): the lid in one, the soup taken round by the ladle, its foot when it is in the soup. */
    private final PotLidHand lidHand = new PotLidHand();
    private final PotStir stir = new PotStir();
    private Vector3f ladleFoot;
    private float ladleRing;
    private float ladleSlosh;
    /** What was dropped in last was in the soup already as it came (dipped, poured or fallen in from a hand), not let go over it. */
    private boolean dropInSoup;
    /** Where the hand that lets go of something over the pot is, while it is laid in. */
    private Vector3f lettingGoAt;
    /** A serving to ask for once the clicks around the dip are over; until its answer, and how much soup there was. */
    private PotScoop.Payload scoopNext;
    /** The grid is still to be laid for its dish: the cursor was not empty when things were put in. */
    private boolean relayNext;
    private float scoopWait;
    private int scoopFrom;

    private boolean here;
    private int drawnDial = -1;
    private ItemStack shownDish = ItemStack.EMPTY;
    private int servings;
    private int servingsKey = 0;
    /** The badge's vessel as drawn: which, whether the player has one, how many; the plate's shape for it. */
    private Item shownVessel;
    private boolean shownHeld;
    private int heldVessels;
    private boolean plateWithVessel;

    PotBehavior() {
        Arrays.fill(cells, ItemStack.EMPTY);
    }

    /** A thing in the broth or a vessel coming to wait: one per stack, known by its kind and its rank among stacks of that kind. */
    private static final class Floater {
        /** Where it floats, scene pixels from the pot's middle (NaN before it has a place), and how it drifts. */
        float x = Float.NaN;
        float z;
        float vx;
        float vz;
        /** Its own drift: 0 to 1, giving its heading, speed and turning; how far it has turned (degrees, as the pot stands). */
        float seed;
        float yaw;
        /** Seconds since it set off, below 0 while it waits its turn; NaN once it floats. */
        float arrive = Float.NaN;
        float arriveTime;
        Vector3f from;
        boolean arc;
        /** The first stack of its kind, when they came in together as one heap: it starts where that one floats. */
        Floater heap;
    }

    /** One thing waiting for a hand to bring it over the broth: one bucket, one egg, one handful of sugar. */
    private static final class Brought {
        final ItemStack one;
        final Vector3f from;
        final int kind;
        float wait;

        Brought(ItemStack one, Vector3f from, int kind, float wait) {
            this.one = one;
            this.from = from;
            this.kind = kind;
            this.wait = wait;
        }
    }

    @Override
    public void onSceneReady(StationView view) {
        settled = false;
        color = null;
        drawnDial = -1;
        shownDish = ItemStack.EMPTY;
        seenCount = -1;
        // A rebuilt scene has fresh nodes: what is in the pot is taken as it is, nothing is brought in again.
        Arrays.fill(going, null);
        waiting.clear();
        dip = null;
        offeredItem = null;
        brothShown = false;
        lidHand.drop();
        stir.still();
        ladleFoot = null;
        for (String node : List.of("hands_in", "ladle")) {
            view.node(node).ifPresent(found -> found.setEnabled(false));
        }
        view.setInventoryFilter(this::shown);
        for (int i = 0; i < CELL_NODES.length; i++) {
            int index = i;
            view.node(CELL_NODES[i]).ifPresent(node -> node.setPainter((poseStack, buffers, light) -> {
                if (!working(view) && !sunkCell[index]) {
                    lying(view, cells[index], index, poseStack, buffers, light, 3.2F);
                }
            }));
        }
        view.node("result").ifPresent(node -> node.setPainter((poseStack, buffers, light) -> {
            if (!working(view)) {
                lying(view, result, 12, poseStack, buffers, light, 3.6F);
            }
        }));
        // The lid's origin is the middle of its underside's back edge, at (8, 12, 13); the pot's corner is 8 px right, 5 down, 13 out.
        // It is turned about its own middle, 5 px in, to lie as the pot stands in the world whichever side the scene faces.
        view.node("lid").ifPresent(node -> node.setPainter((poseStack, buffers, light) -> {
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.0F, -5.0F);
            poseStack.mulPose(Axis.YP.rotationDegrees(Float.isNaN(potTurn) ? 0.0F : potTurn));
            poseStack.translate(0.0F, 0.0F, 5.0F);
            lidModel.paint(poseStack, buffers, light, -8.0F, -5.0F, -13.0F);
            poseStack.popPose();
        }));
        potTurnShown = Float.NaN;
        view.node("badge").ifPresent(plate -> {
            plate.setTint(PLATE_COLOR);
            plate.setShape(plate(false), BADGE_TEXTURE, true);
        });
        view.node("vessel_slot").ifPresent(slot -> {
            MeshShape.Builder shape = MeshShape.builder();
            pixels(shape, -VESSEL_SLOT / 2, VESSEL_TOP, VESSEL_SLOT, VESSEL_SLOT);
            slot.setShape(shape.build(), BADGE_TEXTURE, true);
        });
        shownVessel = null;
        plateWithVessel = false;
        for (String part : VESSEL_PARTS) {
            view.node(part).ifPresent(node -> {
                node.setOnTop(true);
                node.setVisible(false);
            });
        }
        view.node("dial_track").ifPresent(track -> {
            track.setTint(TRACK_COLOR);
            MeshShape.Builder shape = MeshShape.builder();
            pixels(shape, BAR_LEFT, BAR_TOP, BAR_LENGTH, 1);
            track.setShape(shape.build(), BADGE_TEXTURE, true);
        });
        view.node("dial").ifPresent(dial -> dial.setTint(DIAL_COLOR));
        for (String part : BADGE_PARTS) {
            view.node(part).ifPresent(node -> {
                node.setOnTop(true);
                node.setVisible(false);
            });
        }
        here = false;
    }

    @Override
    public void onOpen(StationView view) {
        readRecipes(view);
    }

    @Override
    public void onMenuOpened(StationView view) {
        readRecipes(view);
        worked = this;
        lidWanted = null;
        lifted = false;
    }

    @Override
    public void onClose(StationView view) {
        if (worked == this) {
            worked = null;
        }
        lidWanted = null;
        // The player covers the pot as they go; Cobblemon's lid stays as it is, so nothing starts cooking unasked.
        lifted = false;
        if (holdingLid) {
            view.releaseNode();
            holdingLid = false;
        }
        lidHand.drop();
        relayNext = false;
        scoopNext = null;
        scoopWait = 0.0F;
    }

    /** The pot's recipes, their ingredients and vessels: read again only when the recipes are (a reload, another world). */
    private void readRecipes(StationView view) {
        RecipeManager manager = view.level().getRecipeManager();
        if (manager == readFrom) {
            return;
        }
        readFrom = manager;
        cookedKey = 0;
        recipes = PotRecipes.all(view.level());
        usableKinds.clear();
        List<Ingredient> found = new ArrayList<>();
        Set<Item> served = new HashSet<>(List.of(Items.BOWL, Items.GLASS_BOTTLE));
        for (PotRecipes.Recipe recipe : recipes) {
            for (Ingredient cell : recipe.cells()) {
                if (!cell.isEmpty()) {
                    found.add(cell);
                }
            }
            if (recipe.leftOut() != null) {
                served.add(recipe.leftOut().vessel());
            }
            // A dish eaten out of something gives that back: a cup of tea its cup.
            FoodProperties food = recipe.recipe().getResultItem(view.level().registryAccess()).get(DataComponents.FOOD);
            if (food != null && food.usingConvertsTo().isPresent()) {
                served.add(food.usingConvertsTo().get().getItem());
            }
        }
        Map<Item, Item> dishes = new HashMap<>();
        for (PotRecipes.Recipe recipe : recipes) {
            Item dish = recipe.recipe().getResultItem(view.level().registryAccess()).getItem();
            if (recipe.leftOut() != null) {
                dishes.putIfAbsent(dish, recipe.leftOut().vessel());
            }
            for (Ingredient cell : recipe.cells()) {
                for (Item vessel : served) {
                    if (!cell.isEmpty() && cell.test(new ItemStack(vessel))) {
                        dishes.putIfAbsent(dish, vessel);
                    }
                }
            }
        }
        ingredients = found;
        vessels = Set.copyOf(served);
        dishVessels = Map.copyOf(dishes);
    }

    /**
     * What the drawer shows, as Delight's pot: what goes into a dish, and what a dish is served in (on a server that cooks without
     * vessels they only scoop, never go in).
     */
    private boolean shown(ItemStack stack) {
        return usable(stack) || isVessel(stack);
    }

    /** Ingredients of the pot's recipes and the seasonings: nothing else goes into the pot. */
    private boolean usable(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        return usableKinds.computeIfAbsent(ItemStack.hashItemAndComponents(stack), kind -> {
            if (CampfirePots.seasoning(stack)) {
                return true;
            }
            for (Ingredient ingredient : ingredients) {
                if (ingredient.test(stack)) {
                    return true;
                }
            }
            return false;
        });
    }

    private boolean isVessel(ItemStack stack) {
        return !stack.isEmpty() && vessels.contains(stack.getItem());
    }

    private boolean isServedInVessel(ItemStack dish) {
        return !dish.isEmpty() && dishVessels.containsKey(dish.getItem());
    }

    private static CookingPotMenu menu(StationView view) {
        MenuAccess access = view.menu();
        return access != null && access.handle() instanceof CookingPotMenu menu ? menu : null;
    }

    /** Whether the local player works the pot's menu, settled: its slots are the pot's. */
    private static boolean working(StationView view) {
        MenuAccess access = view.menu();
        return access != null && access.handle() instanceof CookingPotMenu && access.ticksOpen() >= 2;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Putting things in
    // ---------------------------------------------------------------------------------------------------------------

    @Override
    public boolean onItemClick(StationView view, String node, ItemStack stack, int button, boolean shift) {
        boolean pot = node.equals("mouth") || node.equals("hands_in") || node.equals("lid")
                || node.startsWith("cell_") || node.startsWith("spice_");
        CookingPotMenu menu = menu(view);
        if (!pot || menu == null || stack.isEmpty() || standingNode(node)) {
            return false;
        }
        boolean byHand = byHand(view);
        if (byHand && node.equals("lid")) {
            // A thing let go on the lid: only a hand takes the lid off or puts it on.
            if (covered(view, menu)) {
                knock(view);
            }
            return true;
        }
        if (covered(view, menu)) {
            // The lid comes off first, also with something in the hand; nothing goes in through it.
            if (node.equals("lid")) {
                takeLidOff(view, menu);
            } else {
                knock(view);
            }
            return true;
        }
        if (node.equals("lid")) {
            putLidOn(view, menu);
            return true;
        }
        if (byHand && scoopsWith(view, stack)) {
            // The real vessel went into the soup: nothing is drawn dipping, its serving comes into the fist that holds it.
            scoopNext = PotScoop.Payload.into(stack.getItem());
            scooped(view, underHand(view, stack));
            return true;
        }
        if (scoopsWith(view, stack)) {
            // A vessel on the cursor clicked on the soup is dipped in, as Delight's bowl: it comes up full, to the inventory.
            scoopAt(view, stack.getItem(), view.cursorOn(soupSurface() + OFFER_LIFT));
            return true;
        }
        if (!usable(stack)) {
            refuse(view);
            return true;
        }
        dropAt = byHand ? broughtByHand(view, stack) : view.cursorOn(DROP_HEIGHT).orElse(null);
        dropInSoup = byHand && lettingGoAt == null;
        dropAge = 0.0F;
        if (!putIn(view, menu, button == 1 && !shift)) {
            refuse(view);
        }
        return true;
    }

    /** A vessel waiting by the pot is a slot like any other: a click there takes from it or adds to it. */
    private boolean standingNode(String node) {
        for (int i = 0; i < CELL_NODES.length; i++) {
            if (CELL_NODES[i].equals(node)) {
                return standing[i];
            }
        }
        return false;
    }

    @Override
    public boolean onInventoryShiftClick(StationView view, int slot, ItemStack stack) {
        CookingPotMenu menu = menu(view);
        MenuAccess access = view.menu();
        if (menu != null && menu.getCarried().isEmpty() && !usable(stack) && isVessel(stack)) {
            // A vessel never goes into the pot here: it only scoops (picked up and clicked on the soup).
            refuse(view);
            return true;
        }
        if (menu == null || !menu.getCarried().isEmpty() || !usable(stack)) {
            return false;
        }
        if (covered(view, menu)) {
            knock(view);
            return true;
        }
        int menuSlot = inventorySlot(menu, slot);
        if (menuSlot < 0) {
            return false;
        }
        // Picked up and put in, as a player would with Cobblemon's screen; what finds no room goes back.
        access.click(menuSlot, 0, ClickType.PICKUP);
        fromPlayer();
        if (!putIn(view, menu, false)) {
            refuse(view);
        }
        if (!menu.getCarried().isEmpty()) {
            access.click(menuSlot, 0, ClickType.PICKUP);
        }
        return true;
    }

    private static int inventorySlot(CookingPotMenu menu, int inventory) {
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            if (slot.container instanceof Inventory && slot.getContainerSlot() == inventory) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Puts what is on the cursor into the pot: a seasoning the dish takes into the seasoning slots, anything else into the grid,
     * which is then laid for the dish everything in it makes. False when there is no room.
     */
    private boolean putIn(StationView view, CookingPotMenu menu, boolean one) {
        MenuAccess access = view.menu();
        ItemStack carried = menu.getCarried().copy();
        ItemStack[] now = new ItemStack[PotClicks.CELLS];
        for (int i = 0; i < now.length; i++) {
            now[i] = menu.getSlot(i + 1).getItem().copy();
        }
        PotClicks.Plan plan = null;
        if (seasons(view, menu, now, carried)) {
            plan = PotClicks.put(now, carried, one, PotClicks.GRID, PotClicks.CELLS);
        }
        if (plan == null || plan.clicks().isEmpty()) {
            plan = PotClicks.put(now, carried, one, 0, PotClicks.GRID);
        }
        if (plan.clicks().isEmpty()) {
            return false;
        }
        List<PotClicks.Click> clicks = new ArrayList<>(plan.clicks());
        // The grid is laid with an empty cursor only; what is still held of the stack goes back first (a hand's right after).
        relayNext = !plan.carried().isEmpty();
        if (!relayNext) {
            clicks.addAll(relay(view, menu, plan.cells()));
        }
        for (PotClicks.Click click : clicks) {
            access.click(click.menuSlot(), click.button(), ClickType.PICKUP);
        }
        return true;
    }

    /** Lays the grid for its dish once the cursor is empty, after a part of a stack was put in. */
    private void relayFrame(StationView view, CookingPotMenu menu) {
        if (!relayNext || menu == null || !menu.getCarried().isEmpty()) {
            return;
        }
        relayNext = false;
        ItemStack[] now = new ItemStack[PotClicks.CELLS];
        for (int i = 0; i < now.length; i++) {
            now[i] = menu.getSlot(i + 1).getItem().copy();
        }
        MenuAccess access = view.menu();
        for (PotClicks.Click click : relay(view, menu, now)) {
            access.click(click.menuSlot(), click.button(), ClickType.PICKUP);
        }
    }

    /**
     * Whether a seasoning goes to the seasoning slots: when the dish in the grid takes it as seasoning (Cobblemon's slots take
     * nothing else) and it is no ingredient of a dish the grid would make with it.
     */
    private boolean seasons(StationView view, CookingPotMenu menu, ItemStack[] now, ItemStack carried) {
        if (!CampfirePots.seasoning(carried)) {
            return false;
        }
        RecipeHolder<? extends CookingPotRecipeBase> active = active(view, menu);
        if (active == null || !carried.is(active.value().getSeasoningTag())) {
            return false;
        }
        PotClicks.Plan asIngredient = PotClicks.put(now, carried, false, 0, PotClicks.GRID);
        return asIngredient.clicks().isEmpty()
                || PotRecipes.choose(Arrays.asList(asIngredient.cells()).subList(0, PotClicks.GRID), recipes, view.level(), null) == null;
    }

    /** The clicks that lay the grid for the dish its things make, after the dish it makes now; none when it lies right already. */
    private List<PotClicks.Click> relay(StationView view, CookingPotMenu menu, ItemStack[] after) {
        List<ItemStack> grid = Arrays.asList(after).subList(0, PotClicks.GRID);
        RecipeHolder<? extends CookingPotRecipeBase> active = active(view, menu);
        PotRecipes.Layout layout = PotRecipes.choose(grid, recipes, view.level(), active == null ? null : active.id());
        if (layout == null) {
            return List.of();
        }
        Optional<RecipeHolder<? extends CookingPotRecipeBase>> made = PotRecipes.made(grid, view.level());
        if (made.isPresent() && made.get().id().equals(layout.recipe().id())
                && PotRecipes.sets(grid, view.level()) >= layout.sets()) {
            return List.of();
        }
        List<PotClicks.Click> clicks = PotClicks.lay(after, layout.grid());
        return clicks == null ? List.of() : clicks;
    }

    /**
     * The dish the grid makes: the menu's own (Cobblemon's lookup of the grid as it lies), else the one it makes with the vessel
     * left out. Null for nothing.
     */
    private RecipeHolder<? extends CookingPotRecipeBase> active(StationView view, CookingPotMenu menu) {
        RecipeHolder<CookingPotRecipeBase> own = menu.getCurrentActiveRecipe();
        if (own != null) {
            return own;
        }
        PotVessels.Cooked made = cookedWithout(view, menu);
        return made == null ? null : made.holder();
    }

    /** The dish the grid of the worked pot makes, for the book's page of it. */
    static RecipeHolder<? extends CookingPotRecipeBase> activeRecipe(StationView view) {
        CookingPotMenu menu = menu(view);
        if (menu == null) {
            return null;
        }
        PotBehavior behavior = worked;
        if (behavior != null) {
            return behavior.active(view, menu);
        }
        // The book asks before the station's behaviour is the worked one (as the scene opens).
        RecipeHolder<CookingPotRecipeBase> own = menu.getCurrentActiveRecipe();
        if (own != null) {
            return own;
        }
        List<ItemStack> grid = new ArrayList<>(PotClicks.GRID);
        for (int i = 1; i <= PotClicks.GRID; i++) {
            grid.add(menu.getSlot(i).getItem());
        }
        return PotVessels.made(view.level(), grid).map(PotVessels.Cooked::holder).orElse(null);
    }

    /** The dish the badge shows: Cobblemon's preview, else the one cooked without its vessel, seasoned as Cobblemon seasons. */
    private ItemStack preview(StationView view, CookingPotMenu menu) {
        ItemStack own = menu.getPreviewItem();
        if (!own.isEmpty() || menu.getCurrentActiveRecipe() != null) {
            return own;
        }
        return cookedWithout(view, menu) == null ? ItemStack.EMPTY : cookedDish;
    }

    /** What the grid makes with a vessel left out, looked up again only when the grid or the seasonings change. */
    private PotVessels.Cooked cookedWithout(StationView view, CookingPotMenu menu) {
        List<ItemStack> grid = new ArrayList<>(PotClicks.GRID);
        int key = 1;
        for (int i = 1; i <= PotClicks.CELLS; i++) {
            ItemStack stack = menu.getSlot(i).getItem();
            key = key * 31 + ItemStack.hashItemAndComponents(stack) * 7 + stack.getCount();
            if (i <= PotClicks.GRID) {
                grid.add(stack);
            }
        }
        if (key != cookedKey) {
            cookedKey = key;
            cooked = PotVessels.made(view.level(), grid).filter(found -> found.served() != null).orElse(null);
            cookedDish = ItemStack.EMPTY;
            if (cooked != null) {
                CookingPotRecipeBase recipe = cooked.holder().value();
                cookedDish = recipe.assemble(CraftingInput.of(3, 3, PotVessels.withVessel(grid, cooked.served())),
                        view.level().registryAccess());
                List<ItemStack> seasonings = new ArrayList<>();
                for (int i = PotClicks.GRID + 1; i <= PotClicks.CELLS; i++) {
                    ItemStack seasoning = menu.getSlot(i).getItem();
                    if (!seasoning.isEmpty() && seasoning.is(recipe.getSeasoningTag())) {
                        seasonings.add(seasoning);
                    }
                }
                recipe.applySeasoning(cookedDish, seasonings);
            }
        }
        return cooked;
    }

    /** No room, or nothing the pot cooks with: the stack stays in the hand and the broth only shivers. */
    private void refuse(StationView view) {
        view.node("broth").ifPresent(broth -> broth.ripple(8.0F, 8.0F, 0.15F));
    }

    /**
     * The book picked a dish: Cobblemon's own placement lays it in and the things fly in from the player. Only a recipe the player
     * knows, as Cobblemon's book; into a covered pot nothing goes, the lid knocks.
     */
    static void picked(StationView view, ResourceLocation recipe, boolean all) {
        PotBehavior behavior = worked;
        CookingPotMenu menu = menu(view);
        if (behavior == null || menu == null || !PotBook.knows(recipe)) {
            return;
        }
        if (behavior.covered(view, menu)) {
            behavior.knock(view);
            return;
        }
        behavior.fromPlayer();
        view.menu().placeRecipe(recipe, all);
    }

    private void fromPlayer() {
        fromPlayerAge = 0.0F;
        fromPlayerCount = 0;
        dropAge = 99.0F;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // The lid
    // ---------------------------------------------------------------------------------------------------------------

    @Override
    public void onEvent(StationView view, SceneEvent event) {
        if (event instanceof SceneEvent.Click click && click.node().equals("sunk") && !takeBack.isEmpty() && view.menu() != null) {
            takeBack(view);
            return;
        }
        if (event instanceof SceneEvent.Click click && click.node().equals("lid") && click.button() == 0) {
            CookingPotMenu menu = menu(view);
            if (menu != null) {
                if (covered(view, menu)) {
                    takeLidOff(view, menu);
                } else {
                    putLidOn(view, menu);
                }
            }
        }
    }

    /** Takes the lid off: Cobblemon's own lid when it is on (that stops the cooking, as its button does), else only the one shown. */
    private void takeLidOff(StationView view, CookingPotMenu menu) {
        lifted = true;
        if (lidOnNow(view, menu)) {
            toggleLid(true);
        } else {
            view.playSound(CobblemonSounds.CAMPFIRE_POT_OPEN, "lid", 0.7F, 1.0F);
        }
    }

    /**
     * Puts the lid on: over a laid dish it is Cobblemon's Cook button (its lid goes on and it cooks); over anything else the pot
     * is only covered as it rests, Cobblemon's lid stays off and nothing can start cooking unasked.
     */
    private void putLidOn(StationView view, CookingPotMenu menu) {
        lifted = false;
        if (!lidOnNow(view, menu) && active(view, menu) != null) {
            toggleLid(false);
        } else {
            view.playSound(CobblemonSounds.CAMPFIRE_POT_CLOSE, "lid", 0.7F, 1.0F);
        }
    }

    /** Something offered to the covered pot: the lid knocks once, it has to come off first. */
    private void knock(StationView view) {
        knock = 0.0F;
        view.playSound(CobblemonSounds.CAMPFIRE_POT_CLOSE, "lid", 0.35F, 1.5F);
    }

    private void toggleLid(boolean open) {
        CobblemonNetwork.INSTANCE.sendToServer(new ToggleCookingPotLidPacket(open));
        lidWanted = !open;
        lidWantedFor = 0.0F;
    }

    /** Whether Cobblemon's lid is on as this client last asked or, failing that, as the pot says. */
    private boolean lidOnNow(StationView view, CookingPotMenu menu) {
        return lidWanted != null ? lidWanted : lidOn(view, menu);
    }

    /** Whether the pot is shown covered: Cobblemon's lid is on, or the player has not taken the lid off at this visit. */
    private boolean covered(StationView view, CookingPotMenu menu) {
        return lidOnNow(view, menu) || !lifted;
    }

    private static boolean lidOn(StationView view, CookingPotMenu menu) {
        if (menu != null && working(view)) {
            return menu.getContainerData().get(CampfireBlockEntity.IS_LID_OPEN_INDEX) != 1;
        }
        return CampfirePots.lidOn(view.level().getBlockState(view.pos()));
    }

    /**
     * The lid goes as Hands-On Let's Do's pot lid: lifted out of the rim, swung up about its back edge on the rim, carried out over
     * it and stood on the campfire behind the pot, leaning in on the rim; the same way back. Lifted off a hot pot it lets out the
     * steam it kept; while it cooks it lets out a puff under its front edge now and then and steam seeps out round its rim.
     */
    private void lidFrame(StationView view, float dt, CookingPotMenu menu, boolean cooking, boolean hot) {
        if (lidWanted != null) {
            lidWantedFor += dt;
            if (lidWanted == lidOn(view, menu) || lidWantedFor > 1.5F) {
                lidWanted = null;
            }
        }
        boolean on = covered(view, menu);
        float target = on ? 0.0F : 1.0F;
        if (lid < 0.0F || !settled) {
            lid = target;
        }
        float before = lid;
        lid = target > lid ? Math.min(target, lid + dt / LID_TIME) : Math.max(target, lid - dt / LID_TIME);
        boolean moving = lid != target;
        if (moving && !holdingLid && menu != null && view.isFocused() && !byHand(view)) {
            holdingLid = view.holdNode("lid");
        } else if (!moving && holdingLid) {
            view.releaseNode();
            holdingLid = false;
        }
        if (before == 0.0F && lid > 0.0F && (steamOnLift || hot)) {
            // Lifted off a hot pot: the steam it kept comes out at once, a cloud after a dish cooked.
            view.spawnParticles(DiegesisParticles.STEAM, new Vector3f(8.0F, 12.5F, 8.0F), new Vector3f(0.0F, 7.0F, 0.0F), 3.5F,
                    steamOnLift ? 9 : 4, PUFF_COLOR);
            steamOnLift = false;
        }
        float lift = 0.0F;
        if (on && lid == 0.0F && cooking) {
            steamOnLift = true;
            float last = rattle;
            rattle += dt;
            if (rattle >= RATTLE_EVERY) {
                rattle -= RATTLE_EVERY;
            }
            if (last > rattle || last == 0.0F) {
                view.spawnParticles(DiegesisParticles.STEAM, new Vector3f(8.0F, 13.2F, 3.4F), new Vector3f(0.0F, 6.0F, -2.0F), 2.5F, 3,
                        PUFF_COLOR);
            }
            if (rattle < RATTLE_TIME) {
                lift = Mth.sin(rattle / RATTLE_TIME * Mth.PI);
            }
        } else {
            rattle = 0.0F;
        }
        if (on && lid == 0.0F && hot) {
            // Steam seeps out round the covered rim: plainly while it cooks, a wisp now and then while it only keeps warm.
            lidSteam += dt * (cooking ? STEAM_UNDER_LID : STEAM_HOT * 0.5F);
            while (lidSteam >= 1.0F) {
                lidSteam -= 1.0F;
                float along = view.level().random.nextFloat() * 10.0F - 5.0F;
                boolean side = view.level().random.nextBoolean();
                Vector3f at = side ? new Vector3f(along > 0.0F ? 13.2F : 2.8F, 13.3F, 8.0F + along * 0.8F)
                        : new Vector3f(8.0F + along, 13.3F, 2.8F);
                view.spawnParticles(DiegesisParticles.STEAM, at, STEAM_RISE, 0.6F, 1, STEAM_COLOR);
            }
        }
        if (wasCooking && !cooking && on && lid == 0.0F) {
            // The last batch is done: one more breath out under the lid, and it rests.
            view.spawnParticles(DiegesisParticles.STEAM, new Vector3f(8.0F, 13.2F, 3.4F), new Vector3f(0.0F, 6.0F, -2.0F), 2.5F, 5,
                    PUFF_COLOR);
        }
        wasCooking = cooking;
        knock += dt;
        float knocked = knock < KNOCK_TIME ? Mth.sin(knock / KNOCK_TIME * Mth.PI) : 0.0F;
        float k = lid;
        float out = smooth(k / 0.25F);
        float swing = smooth((k - 0.15F) / 0.5F);
        float away = smooth((k - 0.35F) / 0.3F);
        float down = smooth((k - 0.6F) / 0.4F);
        float z = LID_OUT * out + (LID_REST_Z - LID_OUT) * away;
        float y = LID_UP * out + (LID_REST_Y - LID_UP) * down + 0.6F * Mth.sin(Mth.PI * swing) + KNOCK_LIFT * knocked;
        float angle = LID_STAND * swing + RATTLE_DEGREES * lift + KNOCK_DEGREES * knocked;
        Vector3f place = new Vector3f(LID_HOME).add(0.0F, y, z);
        if (!lidHand.isHeld()) {
            lidHand.rest(dt, place, new Quaternionf().rotationX(angle * Mth.DEG_TO_RAD));
        }
        boolean byHand = lidHand.isHeld() || lidHand.at().distanceSquared(place) > 1.0e-4F;
        view.node("lid").ifPresent(node -> {
            if (byHand) {
                Vector3fc at = lidHand.at();
                Vector3f turn = lidHand.turn().getEulerAnglesYXZ(new Vector3f()).mul(Mth.RAD_TO_DEG);
                node.moveTo(at.x() - LID_HOME.x, at.y() - LID_HOME.y, at.z() - LID_HOME.z, 0.0F);
                node.rotateTo(turn.x, turn.y, turn.z, 0.0F);
            } else {
                node.moveTo(0.0F, y, z, 0.0F);
                node.rotateTo(angle, 0.0F, 0.0F, 0.0F);
            }
            node.setEnabled(menu != null && working(view) && !lidHand.isPulled());
        });
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Tracked hands (VR)
    // ---------------------------------------------------------------------------------------------------------------

    /** Whether tracked hands work the pot (standing VR): with the mouse, and in seated VR, never. */
    private static boolean byHand(StationView view) {
        return view.trackedHand().isPresent() || view.trackedHand(InteractionHand.OFF_HAND).isPresent();
    }

    @Override
    public boolean wantsHand(StationView view, InteractionHand hand) {
        return lidHand.passes(view, hand);
    }

    /** A hand shut: on the lid, which stays in it, or in the soup, out of which it comes with a serving or with what sank. */
    @Override
    public boolean onHandGrip(StationView view, InteractionHand hand, String node) {
        CookingPotMenu menu = menu(view);
        TrackedHand tracked = view.trackedHand(hand).orElse(null);
        if (menu == null || !working(view) || tracked == null) {
            return false;
        }
        if (lidHand.passes(view, hand) || "lid".equals(node) && !lidHand.isHeld()) {
            lidHand.grip(view, hand);
            view.feelHand(hand, HandFeel.POP, 1.0F);
            return true;
        }
        Vector3fc palm = tracked.position();
        if (!"hands_in".equals(node) || covered(view, menu) || !PotReach.inSoup(palm.x(), palm.y(), palm.z(), soupSurface())
                || atFloater(palm)) {
            return false;
        }
        return reachIn(view, hand, new Vector3f(palm));
    }

    /** Whether something floats right at the palm: the library takes that into the fist, as out of any slot. */
    private boolean atFloater(Vector3fc palm) {
        float x = palm.x() - 8.0F;
        float z = palm.z() - 8.0F;
        if (!result.isEmpty() && !isServedInVessel(result) && Math.hypot(x, z) < HAND_ON_FLOATER) {
            return true;
        }
        for (Floater floater : floaters.values()) {
            if (Math.hypot(x - floater.x, z - floater.z) < HAND_ON_FLOATER) {
                return true;
            }
        }
        return false;
    }

    /**
     * An empty hand shut in the soup: a serving in a vessel out of the inventory, the one the mouse is offered, comes up in the fist;
     * else the last of what sank does. What the server gives is in the inventory either way, the fist only holds it.
     */
    private boolean reachIn(StationView view, InteractionHand hand, Vector3f palm) {
        int last = -1;
        for (int i = 0; i < cells.length; i++) {
            if (sunkCell[i]) {
                last = i;
            }
        }
        boolean soup = isServedInVessel(result);
        if (!soup && last < 0) {
            return false;
        }
        if (handsBusy() || scoopNext != null || scoopWait > 0.0F) {
            return true;
        }
        if (soup) {
            Item vessel = soupVessel(view, ItemStack.EMPTY);
            if (vessel == null) {
                refuse(view);
                view.feelHand(hand, HandFeel.BUMP, 0.6F);
                return true;
            }
            boolean paid = CampfirePots.owedVessels(CampfirePots.at(view.level(), view.pos())) < result.getCount();
            scoopNext = paid ? PotScoop.Payload.paid() : PotScoop.Payload.into(vessel);
            view.takeIntoHand(hand, result.copyWithCount(1));
        } else {
            view.takeIntoHand(hand, cells[last].copy());
            view.menu().click(last + 1, 0, ClickType.QUICK_MOVE);
        }
        scooped(view, palm);
        view.feelHand(hand, HandFeel.THICK, 1.0F);
        return true;
    }

    /** What a vessel or a hand lifted out of the soup leaves behind it: a ring, drops, a slosh. */
    private void scooped(StationView view, Vector3f at) {
        Vector3f from = inside(at);
        view.node("broth").ifPresent(node -> node.ripple(from.x, from.z, 0.5F));
        view.spawnParticles(DiegesisParticles.DROPLET, new Vector3f(from.x, soupSurface() + 0.3F, from.z),
                new Vector3f(0.0F, 4.0F, 0.0F), 1.2F, 4, 0);
        view.playSound(SLOSH, "broth", 0.45F, 1.1F);
    }

    /** The point moved inside the pot's walls. */
    private static Vector3f inside(Vector3f at) {
        return new Vector3f(Mth.clamp(at.x, 8.0F - ROOM, 8.0F + ROOM), at.y, Mth.clamp(at.z, 8.0F - ROOM, 8.0F + ROOM));
    }

    /** Asks the server for the scooped serving: a frame after the dip, whose clicks have put the vessels back by then. */
    private void scoopFrame(StationView view, float dt) {
        scoopWait -= dt;
        if (scoopWait > 0.0F && result.getCount() != scoopFrom) {
            scoopWait = 0.0F;
        }
        if (scoopNext != null) {
            if (view.menu() != null) {
                ModNetwork.sendToServer(scoopNext);
                scoopWait = SCOOP_WAIT;
                scoopFrom = result.getCount();
            }
            scoopNext = null;
        }
    }

    /**
     * A hand opened over the open pot with a liquid, an egg or sugar in it: that goes in at once, and is poured, cracked or shaken out
     * from where the hand was. Anything else falls into the pot by itself.
     */
    @Override
    public boolean onHandLetGo(StationView view, InteractionHand hand, ItemStack stack) {
        CookingPotMenu menu = menu(view);
        TrackedHand tracked = view.trackedHand(hand).orElse(null);
        if (menu == null || !working(view) || tracked == null || covered(view, menu) || isVessel(stack) || !usable(stack)
                || !KitchenTags.sinks(stack)) {
            return false;
        }
        Vector3fc palm = tracked.position();
        if (!PotReach.overPot(palm.x(), palm.y(), palm.z())) {
            return false;
        }
        lettingGoAt = new Vector3f(palm);
        try {
            return view.layFromHand(hand, "hands_in", stack.getCount()) > 0;
        } finally {
            lettingGoAt = null;
        }
    }

    /** Where a tracked hand brought what goes in now: where it lets go of it, else in the soup under the hand. */
    private Vector3f broughtByHand(StationView view, ItemStack stack) {
        return lettingGoAt != null ? new Vector3f(lettingGoAt) : underHand(view, stack);
    }

    /** The soup's surface under the fist that holds the thing; under the hand that worked last for one that fell out of it. */
    private Vector3f underHand(StationView view, ItemStack stack) {
        for (InteractionHand hand : InteractionHand.values()) {
            TrackedHand tracked = view.trackedHand(hand).orElse(null);
            if (tracked != null && view.inFist(hand).is(stack.getItem())) {
                return inside(new Vector3f(tracked.position().x(), soupSurface(), tracked.position().z()));
            }
        }
        return inside(view.cursorOn(soupSurface()).orElse(new Vector3f(8.0F, soupSurface(), 8.0F)));
    }

    /** Where what comes from the cook sets off: the bottom of the view; from a headset, which may look anywhere, not far off. */
    private static Optional<Vector3f> fromCook(StationView view, float across, float height) {
        Optional<Vector3f> from = view.screenOn(across, 0.97F, height);
        if (!byHand(view)) {
            return from;
        }
        return from.map(at -> {
            Vector3f way = new Vector3f(at.x - 8.0F, 0.0F, at.z - 8.0F);
            if (way.length() > FROM_COOK) {
                way.normalize(FROM_COOK);
            }
            return new Vector3f(8.0F + way.x, height, 8.0F + way.z);
        });
    }

    /** The lid in a hand: pulled, it is off; let go over the pot it is on, anywhere else it goes to its stand. */
    private void lidHandFrame(StationView view, float dt, CookingPotMenu menu) {
        InteractionHand hand = lidHand.hand();
        boolean pulled = lidHand.isPulled();
        PotLidHand.LetGo letGo = lidHand.frame(view, dt);
        if (menu == null) {
            return;
        }
        if (lidHand.isPulled() && !pulled && covered(view, menu)) {
            takeLidOff(view, menu);
        }
        if (letGo == PotLidHand.LetGo.CLICK) {
            onEvent(view, new SceneEvent.Click("lid", 0));
        } else if (letGo == PotLidHand.LetGo.ON_POT) {
            putLidOn(view, menu);
            // Straight down out of the hand, not round by its stand.
            lid = 0.0F;
            view.feelHand(hand, HandFeel.KNOCK, 0.7F);
        } else if (letGo == PotLidHand.LetGo.BESIDE) {
            view.feelHand(hand, HandFeel.THUD, 0.5F);
        }
    }

    /**
     * The ladle, there for tracked hands while the pot is open: the library carries it, keeps its foot inside the walls and lets the
     * hand feel the soup; here the soup goes round after it. Nothing is told to the server: it changes no cooking.
     */
    private void ladleFrame(StationView view, float dt, boolean open) {
        ladleFoot = null;
        NodeView ladle = view.node("ladle").orElse(null);
        if (ladle == null) {
            return;
        }
        boolean held = view.isHeldByHand("ladle");
        boolean shown = held || open && lid > 0.5F && byHand(view);
        ladle.setVisible(shown);
        ladle.setEnabled(shown);
        Vector3f foot = held ? ladle.scenePosition() : new Vector3f(8.0F, 0.0F, 8.0F);
        boolean inSoup = held && broth > 0.4F && PotReach.inSoup(foot.x, foot.y, foot.z, soupSurface() - 2.0F);
        float moved = stir.feed(foot.x - 8.0F, foot.z - 8.0F, inSoup, dt);
        ladleRing -= dt;
        ladleSlosh -= dt;
        if (!inSoup) {
            return;
        }
        ladleFoot = foot;
        if (moved <= 0.0F) {
            return;
        }
        view.node("broth").ifPresent(node -> node.leaveWake(foot.x, foot.z));
        if (ladleRing <= 0.0F && moved > 0.01F) {
            ladleRing = LADLE_RING;
            view.node("broth").ifPresent(node -> node.ripple(foot.x, foot.z, LADLE_RING_STRENGTH));
        }
        if (ladleSlosh <= 0.0F && stir.swirl() > 0.15F) {
            ladleSlosh = LADLE_SLOSH;
            view.playSound(SLOSH, "broth", 0.12F + 0.2F * stir.swirl(), 0.8F + 0.1F * view.level().random.nextFloat());
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Every frame
    // ---------------------------------------------------------------------------------------------------------------

    @Override
    public void frame(StationView view, float dt) {
        time += dt;
        dropAge += dt;
        fromPlayerAge += dt;
        CampfireBlockEntity pot = CampfirePots.at(view.level(), view.pos());
        showPot(view, pot == null ? null : CampfirePots.color(pot));
        turnFrame(view, dt);
        if (pot == null || color == null) {
            view.node("hands_in").ifPresent(node -> node.setEnabled(false));
            Arrays.fill(cells, ItemStack.EMPTY);
            result = ItemStack.EMPTY;
            floaters.clear();
            kinds.clear();
            return;
        }
        if (vessels.isEmpty()) {
            readRecipes(view);
        }
        CookingPotMenu menu = menu(view);
        boolean working = working(view);
        for (int i = 0; i < cells.length; i++) {
            cells[i] = working ? menu.getSlot(i + 1).getItem() : CampfirePots.slot(pot, i + 1);
        }
        result = working ? menu.getSlot(CampfireBlockEntity.RESULT_SLOT).getItem() : CampfirePots.result(pot);
        boolean cooking = CampfirePots.cooking(view.level().getBlockState(view.pos()));
        boolean hot = brothWanted();
        relayFrame(view, working ? menu : null);
        lidHandFrame(view, dt, menu);
        lidFrame(view, dt, menu, cooking, hot && broth > 0.5F);
        ladleFrame(view, dt, menu != null && working && !covered(view, menu));
        brothFrame(view, dt, pot, cooking);
        sinkFrame(view, dt, menu);
        floatFrame(view, dt, menu);
        badgeFrame(view, menu);
        boolean open = menu != null && !covered(view, menu);
        view.node("mouth").ifPresent(node -> node.setEnabled(working && open && !menu.getCarried().isEmpty()));
        view.node("hands_in").ifPresent(node -> node.setEnabled(working && open && byHand(view)));
        scoopFrame(view, dt);
        settled = true;
    }

    /** Builds the pot's look for its colour; hides everything on a campfire with no pot. */
    private void showPot(StationView view, String shown) {
        if (Objects.equals(shown, color)) {
            return;
        }
        color = shown;
        for (String node : List.of("pot", "lid", "broth", "mouth", "result")) {
            view.node(node).ifPresent(found -> found.setVisible(shown != null));
        }
        for (String node : CELL_NODES) {
            view.node(node).ifPresent(found -> found.setVisible(shown != null));
        }
        if (shown == null) {
            return;
        }
        Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("cobblemon", "campfire_pot_" + shown));
        if (!(block instanceof CampfirePotBlock potBlock)) {
            return;
        }
        BlockState body = block.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH)
                .setValue(CampfirePotBlock.Companion.getOPEN(), true).setValue(CampfirePotBlock.Companion.getOCCUPIED(), false);
        view.node("pot").ifPresent(node -> node.setVisual(new Visual(Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.of(body), Visual.DEFAULT_ANCHOR, Visual.WHITE, false, false, false, 0.0F, true, false,
                ItemDisplayContext.FIXED)));
        lidModel.use(potBlock);
    }

    /**
     * The scene faces whoever opens the pot, from any of the four sides; nothing of the pot may turn with it. The pot and its lid
     * are turned back to the campfire's facing, as Cobblemon draws them; what floats is turned back by as much as the scene
     * turned, so it stays where it was in the broth. The vessels and the served dishes are the cook's: they hop over to the side
     * the cook came from, and stay there when the cook leaves.
     */
    private void turnFrame(StationView view, float dt) {
        float facing = sceneYaw(view);
        float turn = Mth.wrapDegrees(facing - campfireYaw(view));
        if (!Float.isNaN(potTurn) && turn != potTurn) {
            turnFloaters(turn - potTurn);
        }
        potTurn = turn;
        if (turn != potTurnShown) {
            potTurnShown = turn;
            view.node("pot").ifPresent(node -> node.rotateTo(0.0F, turn, 0.0F, 0.0F));
        }
        if (Float.isNaN(side)) {
            // Before anybody worked it here: by the campfire's front, where the pot stood before it opened from every side.
            side = campfireYaw(view);
        }
        hop += dt;
        if (view.isFocused() && Math.abs(Mth.wrapDegrees(facing - side)) > 1.0F) {
            sideBefore = side;
            side = facing;
            hop = 0.0F;
        }
    }

    /** The yaw the scene faces, degrees as {@code Direction.toYRot()} gives them (north to east positive). */
    private static float sceneYaw(StationView view) {
        return view.facing().toYRot() + view.turn();
    }

    /** The campfire's own facing as a yaw; the scene's, where the block has none. */
    private static float campfireYaw(StationView view) {
        BlockState state = view.level().getBlockState(view.pos());
        return state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? state.getValue(BlockStateProperties.HORIZONTAL_FACING).toYRot() : sceneYaw(view);
    }

    /**
     * The scene turned {@code degrees} past where it stood (the cook opened it from another side): everything that floats is turned
     * back about the pot's middle by as much, so it stays where it was in the world.
     */
    private void turnFloaters(float degrees) {
        float angle = -degrees * Mth.DEG_TO_RAD;
        float cos = Mth.cos(angle);
        float sin = Mth.sin(angle);
        for (Floater floater : floaters.values()) {
            if (!Float.isNaN(floater.x)) {
                float x = floater.x;
                floater.x = x * cos - floater.z * sin;
                floater.z = x * sin + floater.z * cos;
            }
            float vx = floater.vx;
            floater.vx = vx * cos - floater.vz * sin;
            floater.vz = vx * sin + floater.vz * cos;
            if (floater.from != null) {
                float fromX = floater.from.x;
                floater.from.x = fromX * cos - floater.from.z * sin;
                floater.from.z = fromX * sin + floater.from.z * cos;
            }
        }
    }

    /**
     * Where a thing standing by the pot is shown: {@code spot} is its place (from (8, 11, 8)) as the cook sees it, on the side the
     * vessels stand by; after the cook came from another side it hops over from there, the {@code order}th one after the others.
     * Fills {@code pose} with x, y, z, its lean and its yaw; true on the frame it lands.
     */
    private boolean bySide(StationView view, Vector3f spot, float lean, int order, float dt, float[] pose) {
        float facing = sceneYaw(view);
        float now = Mth.wrapDegrees(side - facing) * Mth.DEG_TO_RAD;
        float t = Mth.clamp((hop - order * HOP_STAGGER) / HOP_TIME, 0.0F, 1.0F);
        float x = spot.x * Mth.cos(now) - spot.z * Mth.sin(now);
        float z = spot.x * Mth.sin(now) + spot.z * Mth.cos(now);
        float yaw = -now * Mth.RAD_TO_DEG;
        pose[1] = spot.y;
        pose[3] = lean;
        if (t < 1.0F) {
            float before = Mth.wrapDegrees(sideBefore - facing) * Mth.DEG_TO_RAD;
            float fromX = spot.x * Mth.cos(before) - spot.z * Mth.sin(before);
            float fromZ = spot.x * Mth.sin(before) + spot.z * Mth.cos(before);
            float eased = smooth(t);
            float arc = Math.abs(Mth.wrapDegrees((before - now) * Mth.RAD_TO_DEG)) > 120.0F ? HOP_ARC_OVER : HOP_ARC_SIDE;
            x = Mth.lerp(eased, fromX, x);
            z = Mth.lerp(eased, fromZ, z);
            pose[1] += arc * Mth.sin(t * Mth.PI);
            // Lifted it stands up a little, and turns to face the cook on the way.
            pose[3] = lean * (1.0F - 0.6F * Mth.sin(t * Mth.PI));
            yaw = Mth.lerp(eased, -before * Mth.RAD_TO_DEG, yaw);
        }
        pose[0] = x;
        pose[2] = z;
        pose[4] = yaw;
        float last = (hop - dt - order * HOP_STAGGER) / HOP_TIME;
        return t >= 1.0F && last < 1.0F && hop - dt >= 0.0F;
    }

    /** Broth is there while something is in it: a thing to cook, or a dish that floats in it (served dishes stand outside). */
    private boolean brothWanted() {
        for (int i = 0; i < cells.length; i++) {
            if (!cells[i].isEmpty() && !isVessel(cells[i])) {
                return true;
            }
        }
        return !result.isEmpty();
    }

    /**
     * How full the soup of a dish served in a vessel stands (1 for anything else): it falls with each serving scooped out, the
     * servings still to cook counted when the badge knows them, and goes with the last one.
     */
    private float soupShare() {
        boolean vesselDish = isServedInVessel(result) || here && isServedInVessel(shownDish);
        if (!vesselDish) {
            return 1.0F;
        }
        int left = result.getCount() + (here && isServedInVessel(shownDish) ? servings : 0);
        return 0.45F + 0.55F * Math.min(1.0F, left / 6.0F);
    }

    /**
     * Cobblemon's broth, in the colour its seasonings give it, level and calm as Delight's: there once something is in the pot
     * (as Cobblemon's own model fills), rising and draining in half a second. The campfire always heats it: open, it steams and
     * bubbles at Delight's pot's rates; covered, it boils while it cooks.
     */
    private void brothFrame(StationView view, float dt, CampfireBlockEntity pot, boolean cooking) {
        float wanted = brothWanted() ? soupShare() : 0.0F;
        if (!settled) {
            broth = wanted;
        }
        broth = wanted > broth ? Math.min(wanted, broth + dt * 2.0F) : Math.max(wanted, broth - dt * 2.0F);
        float level = broth * BROTH_FILL;
        boolean soup = false;
        for (int i = 0; i < cells.length; i++) {
            soup |= !cells[i].isEmpty() && !isVessel(cells[i]);
        }
        boolean thick = soup;
        int colour = brothColour(pot, dt);
        view.node("broth").ifPresent(node -> {
            node.showLiquid(CampfirePotStation.BROTH_LIQUID, level);
            node.setLiquidColor(0xF0000000 | colour & 0xFFFFFF);
            // Delight's pot: hot broth only breathes, what cooks simmers.
            node.setAgitation(cooking ? 0.12F : 0.03F);
            node.setMottle(0.35F);
            node.setEdgeBoil(cooking ? 0.9F : thick ? 0.55F : 0.3F);
            node.setCurrent(stir.current());
        });
        boolean open = lid > 0.5F;
        // While the broth is up (also a soup scooped low); level is at most BROTH_FILL, so it was never compared with 0.9.
        if (wanted <= 0.0F || broth < 0.4F || !open) {
            return;
        }
        bubbleColor = 0xFF000000 | pot.getBubbleColor();
        bubbles += dt * (soup ? BUBBLES_SOUP : BUBBLES_HOT);
        if (bubbles >= 1.0F) {
            view.spawnInLiquid(DiegesisParticles.BUBBLE, "broth", (int) bubbles, bubbleColor, BUBBLE_RISE);
            bubbles -= (int) bubbles;
        }
        steam += dt * (soup ? STEAM_SOUP : STEAM_HOT);
        if (steam >= 1.0F) {
            view.spawnOnLiquid(DiegesisParticles.STEAM, "broth", (int) steam, STEAM_COLOR, STEAM_RISE);
            steam -= (int) steam;
        }
        edgeBubbles += dt * (soup ? EDGE_SOUP : EDGE_HOT);
        if (edgeBubbles >= 1.0F) {
            view.spawnAtLiquidEdge(DiegesisParticles.BUBBLE_POP, "broth", (int) edgeBubbles, bubbleColor, 0.5F);
            edgeBubbles -= (int) edgeBubbles;
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // What floats in the broth and what waits by the pot
    // ---------------------------------------------------------------------------------------------------------------

    /**
     * Every stack of the grid and the seasoning slots sits on the broth at its own place on a circle, bobbing and rocking a little,
     * pushed apart, the dish in the middle: nothing drifts round, as nothing stirs this pot. A stack is known by its kind and its
     * rank among stacks of that kind, not by its cell: when the grid is laid again for a dish the stacks keep their places, and a
     * heap shared out over more cells floats apart from where it lay. Vessels never go into the broth: they wait by the pot.
     */
    private void floatFrame(StationView view, float dt, CookingPotMenu menu) {
        Set<Integer> present = new HashSet<>();
        for (int i = 0; i < cells.length; i++) {
            standing[i] = isVessel(cells[i]);
            if (!cells[i].isEmpty() && !standing[i] && !sunkCell[i]) {
                int kind = ItemStack.hashItemAndComponents(cells[i]);
                present.add(kind);
                if (!kinds.contains(kind)) {
                    kinds.add(kind);
                }
            }
        }
        kinds.retainAll(present);
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < cells.length; i++) {
            cellIds[i] = null;
            if (!cells[i].isEmpty() && !standing[i] && !sunkCell[i]) {
                order.add(i);
            }
        }
        order.sort((a, b) -> {
            int byKind = Integer.compare(kinds.indexOf(ItemStack.hashItemAndComponents(cells[a])),
                    kinds.indexOf(ItemStack.hashItemAndComponents(cells[b])));
            return byKind != 0 ? byKind : Integer.compare(a, b);
        });
        Map<Integer, Integer> ranks = new HashMap<>();
        Set<String> alive = new HashSet<>();
        int arriving = 0;
        for (int cell : order) {
            int kind = ItemStack.hashItemAndComponents(cells[cell]);
            int rank = ranks.merge(kind, 1, Integer::sum) - 1;
            String id = kind + "#" + rank;
            cellIds[cell] = id;
            alive.add(id);
            if (!floaters.containsKey(id)) {
                Floater floater = arrive(view, kind, rank, arriving);
                floaters.put(id, floater);
                arriving += floater.arc && floater.heap == null ? 1 : 0;
            }
        }
        for (Iterator<Map.Entry<String, Floater>> it = floaters.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Floater> entry = it.next();
            if (!alive.contains(entry.getKey())) {
                gone(view, menu, entry.getValue());
                it.remove();
            }
        }
        boolean dish = !result.isEmpty() && !isServedInVessel(result);
        int count = order.size();
        float scale = count <= 4 ? 1.0F : count <= 6 ? 0.9F : count <= 9 ? 0.8F : 0.72F;
        float size = ITEM_RADIUS * scale;
        for (int i = 0; i < order.size(); i++) {
            Floater floater = floaters.get(cellIds[order.get(i)]);
            if (Float.isNaN(floater.x)) {
                // A heap's others start where its first one floats; anything else somewhere of its own.
                Floater with = floater.heap != null && !Float.isNaN(floater.heap.x) ? floater.heap : null;
                floater.x = with != null ? with.x + (floater.seed - 0.5F) * 0.6F : (Mth.frac(floater.seed * 7.31F) * 2.0F - 1.0F) * ROOM * 0.8F;
                floater.z = with != null ? with.z + (Mth.frac(floater.seed * 3.7F) - 0.5F) * 0.6F
                        : (Mth.frac(floater.seed * 13.17F) * 2.0F - 1.0F) * ROOM * 0.8F;
            }
            floater.heap = null;
        }
        drift(order, dish, size, dt);
        shoulder(order, dish, size, dt);
        float surface = BROTH_DEPTH * (broth - 1.0F) + ITEM_REST;
        boolean clickable = menu != null && working(view);
        boolean open = clickable && !covered(view, menu);
        standFrame(view, dt, clickable);
        for (int i = 0; i < cells.length; i++) {
            if (standing[i]) {
                continue;
            }
            if (sunkCell[i]) {
                // In the broth now, not on it: only the hand that brought it was seen.
                view.node(CELL_NODES[i]).ifPresent(node -> {
                    node.setVisible(false);
                    node.setEnabled(false);
                });
                continue;
            }
            int index = i;
            Floater floater = cellIds[i] == null ? null : floaters.get(cellIds[i]);
            view.node(CELL_NODES[i]).ifPresent(node -> {
                if (floater == null) {
                    node.setEnabled(false);
                    return;
                }
                // Each sits where it landed, bobbing on its own beat and rocking a little; nothing carries it round.
                float bob = Mth.sin(time * 0.9F + index * 1.3F) * 0.07F;
                float x = floater.x;
                float y = surface + bob;
                float z = floater.z;
                float over = 0.0F;
                if (!Float.isNaN(floater.arrive)) {
                    floater.arrive += dt;
                    float t = Mth.clamp(floater.arrive / floater.arriveTime, 0.0F, 1.0F);
                    float eased = t * t * (3.0F - 2.0F * t);
                    x = Mth.lerp(eased, floater.from.x, x);
                    z = Mth.lerp(eased, floater.from.z, z);
                    y = Mth.lerp(floater.arc ? t : t * t, floater.from.y, y) + (floater.arc ? ARRIVE_ARC * Mth.sin(t * Mth.PI) : 0.0F);
                    over = (1.0F - eased) * (floater.arc ? 180.0F : 60.0F);
                    if (floater.arrive >= floater.arriveTime) {
                        floater.arrive = Float.NaN;
                        splash(view, floater, index);
                    }
                }
                node.setVisible(Float.isNaN(floater.arrive) || floater.arrive >= 0.0F);
                node.moveTo(x, y, z, 0.0F);
                node.rotateTo(Mth.sin(time * 0.5F + index) * 3.0F + over, floater.yaw + potTurn,
                        Mth.cos(time * 0.4F + index) * 3.0F, 0.0F);
                node.scaleTo(scale, 0.25F);
                node.setEnabled(open && Float.isNaN(floater.arrive));
            });
        }
        resultFrame(view, dt, surface, open, dish);
    }

    /**
     * The vessels of the grid wait by the pot's front right corner, leaning on it and facing the player, side by side when there
     * are several kinds; one put in comes there on a short arc from where it was let go.
     */
    private void standFrame(StationView view, float dt, boolean clickable) {
        Set<Integer> waiting = new HashSet<>();
        int place = 0;
        for (int i = 0; i < cells.length; i++) {
            if (!standing[i]) {
                continue;
            }
            int kind = ItemStack.hashItemAndComponents(cells[i]);
            waiting.add(kind);
            Floater coming = vesselsComing.get(kind);
            if (coming == null) {
                coming = new Floater();
                if (settled && (dropAge < 0.6F && dropAt != null || fromPlayerAge < 2.0F)) {
                    coming.arrive = 0.0F;
                    coming.arriveTime = VESSEL_ARRIVE;
                    coming.from = dropAge < 0.6F && dropAt != null ? new Vector3f(dropAt.x - 8.0F, dropAt.y - 11.0F, dropAt.z - 8.0F)
                            : fromCook(view, 0.5F, DROP_HEIGHT).map(at -> new Vector3f(at.x - 8.0F, at.y - 11.0F, at.z - 8.0F))
                                    .orElse(new Vector3f(WAIT.x, WAIT.y + 6.0F, WAIT.z));
                }
                vesselsComing.put(kind, coming);
            }
            Floater vessel = coming;
            float x = WAIT.x + place * VESSEL_STEP;
            float z = WAIT.z + place * 0.35F;
            float y = WAIT.y;
            float tilt = STAND;
            if (!Float.isNaN(vessel.arrive)) {
                vessel.arrive += dt;
                float t = Mth.clamp(vessel.arrive / vessel.arriveTime, 0.0F, 1.0F);
                float eased = smooth(t);
                x = Mth.lerp(eased, vessel.from.x, x);
                z = Mth.lerp(eased, vessel.from.z, z);
                y = Mth.lerp(eased, vessel.from.y, y) + 2.0F * Mth.sin(t * Mth.PI);
                tilt = Mth.lerp(eased, 0.0F, STAND);
                if (t >= 1.0F) {
                    vessel.arrive = Float.NaN;
                    view.playSound(SoundEvents.WOOD_HIT, CELL_NODES[i], 0.35F, 1.4F);
                }
            }
            float[] pose = new float[5];
            if (bySide(view, new Vector3f(x, y, z), tilt, place, dt, pose)) {
                view.playSound(SoundEvents.WOOD_HIT, CELL_NODES[i], 0.3F, 1.5F);
            }
            boolean hopping = hop < HOP_TIME + place * HOP_STAGGER;
            view.node(CELL_NODES[i]).ifPresent(node -> {
                node.setVisible(true);
                node.moveTo(pose[0], pose[1], pose[2], 0.0F);
                node.rotateTo(pose[3], pose[4], 0.0F, 0.0F);
                node.scaleTo(VESSEL_SCALE, 0.0F);
                node.setEnabled(clickable && Float.isNaN(vessel.arrive) && !hopping);
            });
            place++;
        }
        vesselsComing.keySet().retainAll(waiting);
    }

    /**
     * The dish: one served in a vessel waits in the pot as soup until the cook scoops it with the vessel, as at Delight's pot
     * ({@link #scoopFrame}); any other floats in the middle of the broth and comes up out of it when a batch is done, as
     * Delight's served meal.
     */
    private void resultFrame(StationView view, float dt, float surface, boolean open, boolean floating) {
        int made = result.isEmpty() ? 0 : result.getCount();
        boolean served = isServedInVessel(result);
        if (!served && settled && seenCount >= 0 && made > seenCount) {
            riseAge = 0.0F;
            view.node("broth").ifPresent(node -> node.ripple(8.0F, 8.0F, 0.5F));
            view.playSound(PLOP, "result", 0.45F, 0.85F);
        }
        seenCount = made;
        riseAge += dt;
        float rise = riseAge < RISE_TIME ? RISE_DEPTH * (1.0F - smooth(riseAge / RISE_TIME)) : 0.0F;
        float bob = Mth.sin(time * 0.8F + 2.0F) * 0.07F;
        view.node("result").ifPresent(node -> {
            if (served) {
                node.setVisible(false);
                node.setEnabled(false);
                return;
            }
            // It floats as the pot stands, not as the scene faces, so opening from another side does not turn it.
            node.moveTo(0.0F, surface + bob - rise, 0.0F, 0.0F);
            node.rotateTo(0.0F, potTurn, 0.0F, 0.0F);
            node.scaleTo(1.0F, 0.0F);
            node.setVisible(true);
            node.setEnabled(open && floating);
        });
    }

    // ---------------------------------------------------------------------------------------------------------------
    // What does not float: poured, cracked, shaken in
    // ---------------------------------------------------------------------------------------------------------------

    /**
     * A liquid, an egg or sugar that comes into the grid is brought over the broth by a hand, as at Delight's pot: a bucket or a
     * bottle is tipped and poured out in a stream, an egg knocked on the right rim and opened, sugar shaken out. Each bucket and each
     * egg gets its own hand (three buckets of milk for a cake are poured one after the other); a handful of sugar one shake. They are
     * known by their kind, not by their cell, so the grid laid again for a dish brings nothing in twice. Once in, they take no place
     * on the broth; an empty hand takes the last of them back out.
     */
    private void sinkFrame(StationView view, float dt, CookingPotMenu menu) {
        Map<Integer, Integer> now = new HashMap<>();
        Map<Integer, ItemStack> one = new HashMap<>();
        for (int i = 0; i < cells.length; i++) {
            sunkCell[i] = !cells[i].isEmpty() && !isVessel(cells[i]) && KitchenTags.sinks(cells[i]);
            if (sunkCell[i]) {
                int kind = ItemStack.hashItemAndComponents(cells[i]);
                now.merge(kind, cells[i].getCount(), Integer::sum);
                one.putIfAbsent(kind, cells[i].copyWithCount(1));
            }
        }
        // Under the lid (a hopper, another cook) or at a pot nobody works: it goes in unseen, only its colour shows.
        if (settled && menu != null && working(view) && !covered(view, menu)) {
            int index = 0;
            boolean inAlready = dropInSoup && dropAge < 0.6F && dropAt != null;
            for (Map.Entry<Integer, Integer> entry : now.entrySet()) {
                int added = entry.getValue() - sunkSeen.getOrDefault(entry.getKey(), 0);
                ItemStack stack = one.get(entry.getKey());
                if (added > 0 && inAlready) {
                    // A tracked hand poured it or put it into the soup itself: it is in, nothing brings it a second time.
                    tinting.add(entry.getKey());
                    view.node("broth").ifPresent(node -> node.ripple(dropAt.x, dropAt.z, 0.5F));
                    wentIn(view, stack);
                    continue;
                }
                int hands = added <= 0 ? 0 : KitchenLooks.isPoured(stack) || KitchenLooks.isCracked(stack) ? Math.min(added, HANDS) : 1;
                for (int k = 0; k < hands; k++) {
                    waiting.add(new Brought(stack, broughtFrom(view, index), entry.getKey(), index * ARRIVE_STAGGER));
                    index++;
                }
            }
        } else {
            // Found in the pot when it is first seen, or put in unseen: in already, its colour in the broth.
            tinting.addAll(now.keySet());
        }
        sunkSeen.clear();
        sunkSeen.putAll(now);
        waiting.removeIf(brought -> !now.containsKey(brought.kind));
        tinting.retainAll(now.keySet());
        for (int h = 0; h < HANDS; h++) {
            if (going[h] != null && !going[h].frame(view, dt)) {
                going[h] = null;
                wentIn(view, goingStack[h]);
            }
        }
        for (Brought next : waiting) {
            next.wait -= dt;
        }
        for (Iterator<Brought> it = waiting.iterator(); it.hasNext(); ) {
            Brought next = it.next();
            int free = freeHand();
            if (next.wait > 0.0F || free < 0 || !wayFree(way(next.one))) {
                continue;
            }
            startHand(view, free, next);
            it.remove();
        }
        takeBackFrame(view, dt, menu);
    }

    private int freeHand() {
        for (int h = 0; h < HANDS; h++) {
            if (going[h] == null) {
                return h;
            }
        }
        return -1;
    }

    private static int way(ItemStack stack) {
        return KitchenLooks.isCracked(stack) ? CRACKED : KitchenLooks.isPoured(stack) ? POURED : SHAKEN;
    }

    /** The next of a way may come once the one before is out of the way: its liquid out, its egg landed, its sugar shaken. */
    private boolean wayFree(int way) {
        for (int h = 0; h < HANDS; h++) {
            KitchenMotions.Motion motion = going[h];
            if (motion == null || goingWay[h] != way) {
                continue;
            }
            float clear = motion instanceof KitchenMotions.Pour pour ? pour.pouredBy() + NEXT_POUR
                    : motion instanceof KitchenMotions.Shake shake ? shake.doneBy() - 0.15F : KitchenMotions.Crack.landsBy();
            if (motion.age < clear) {
                return false;
            }
        }
        return true;
    }

    private boolean handsBusy() {
        for (KitchenMotions.Motion motion : going) {
            if (motion != null) {
                return true;
            }
        }
        return !waiting.isEmpty();
    }

    /** Where the hand comes from: where the player let go, from the player when the book or a shift-click brought it, else above. */
    private Vector3f broughtFrom(StationView view, int index) {
        float height = 8.0F + BROTH_DEPTH * broth + HAND_FROM;
        if (dropAge < 0.6F && dropAt != null) {
            return new Vector3f(dropAt);
        }
        if (fromPlayerAge < 2.0F) {
            return fromCook(view, 0.5F + (index % 5 - 2) * 0.05F, height).orElse(new Vector3f(8.0F, height, 2.0F));
        }
        return new Vector3f(8.0F, height, 8.0F);
    }

    private void startHand(StationView view, int h, Brought brought) {
        NodeView hand = view.node("hand_" + h).orElse(null);
        if (hand == null) {
            return;
        }
        ItemStack stack = brought.one;
        NodeView brothNode = view.node("broth").orElse(null);
        DoubleSupplier surface = () -> 8.0F + BROTH_DEPTH * broth;
        int kind = brought.kind;
        goingWay[h] = way(stack);
        if (goingWay[h] == CRACKED) {
            NodeView inside = view.node("spill_" + h).orElse(hand);
            going[h] = new KitchenMotions.Crack(hand, inside, stack, brought.from, CRACK_RIM, CRACK_ONTO, surface, brothNode, EGG_SIZE,
                    EGG_INSIDE, true, 0.0F).onLanded(() -> {
                        view.playSound(PLOP, "broth", 0.35F, 1.25F);
                        float at = 8.0F + BROTH_DEPTH * broth;
                        view.spawnParticles(DiegesisParticles.SPLASH, new Vector3f(CRACK_ONTO.x, at, CRACK_ONTO.z), new Vector3f(0.0F, 5.0F, 0.0F),
                                0.35F, 3, YOLK);
                        tinting.add(kind);
                    });
        } else if (goingWay[h] == POURED) {
            // Tipped to the screen's left, towards the middle.
            ItemStack empty = KitchenMotions.containerOf(stack).map(ItemStack::new).orElse(ItemStack.EMPTY);
            going[h] = new KitchenMotions.Pour(hand, "pour_" + h, stack, empty, KitchenLooks.liquidColor(stack), brought.from, POUR_ONTO,
                    surface, "broth", HAND_SIZE, -1.0F, 0.0F).onFlow(() -> tinting.add(kind));
        } else {
            going[h] = new KitchenMotions.Shake(hand, stack, brought.from, SHAKE_ONTO, surface, brothNode, HAND_SIZE * 0.8F, -1.0F, 0.0F);
        }
        goingStack[h] = stack;
    }

    /** What was brought over the broth is in it now: what dissolves sends up its last bubbles. */
    private void wentIn(StationView view, ItemStack stack) {
        if (stack != null && !KitchenLooks.isCracked(stack) && !KitchenLooks.isPoured(stack)) {
            view.spawnInLiquid(DiegesisParticles.BUBBLE, "broth", 6, bubbleColor, BUBBLE_RISE);
            view.playSound(PLOP, "broth", 0.25F, 1.35F);
        }
    }

    /**
     * Cobblemon's broth colour, leaning towards what was poured or cracked into it (milk lightens it, honey warms it); water and
     * potions leave it as it is. The broth follows at {@link #TINT_SPEED}, so it changes as the stream runs.
     */
    private int brothColour(CampfireBlockEntity pot, float dt) {
        int target = 0xFF000000 | pot.getBrothColor();
        for (int i = 0; i < cells.length; i++) {
            if (!sunkCell[i]) {
                continue;
            }
            ItemStack stack = cells[i];
            int kind = ItemStack.hashItemAndComponents(stack);
            boolean cracked = KitchenLooks.isCracked(stack);
            if (!tinting.contains(kind) || !cracked && !KitchenLooks.isPoured(stack) || stack.is(Items.WATER_BUCKET)
                    || stack.is(Items.POTION)) {
                continue;
            }
            int colour = tintColors.computeIfAbsent(kind, key -> cracked ? 0xFF000000 | KitchenLooks.RAW_EGG : KitchenLooks.liquidColor(stack));
            target = KitchenLooks.mix(target, colour, POUR_TINT);
        }
        // A soup waiting to be scooped is the colour of what is in its bowl, as Delight's done soup.
        if (!result.isEmpty() && isServedInVessel(result)) {
            ItemStack dish = result;
            Item vessel = PotVessels.servedIn(dish);
            int colour = tintColors.computeIfAbsent(ItemStack.hashItemAndComponents(dish) * 31 + 1,
                    key -> 0xFF000000 | FoodColors.broth(dish, vessel == null ? ItemStack.EMPTY : new ItemStack(vessel)));
            target = KitchenLooks.mix(target, colour, SOUP_TINT);
        }
        if (!brothShown || !settled) {
            shownBroth = target;
            brothShown = true;
        }
        shownBroth = KitchenLooks.mix(shownBroth, target, Math.min(1.0F, dt * TINT_SPEED));
        return shownBroth;
    }

    /**
     * Scooping with an empty hand over the open broth, as at Delight's pot. A dish served in a vessel waits in the pot as soup:
     * its empty vessel hangs see-through at the cursor, a click dips it in and it comes up full, to the inventory (Cobblemon's own
     * click out of the result slot; the vessel went into the dish when it cooked, so none is taken from the player). Else what
     * sank can be taken back: the last of it hangs at the cursor (a liquid as its empty container), dips and comes up full.
     */
    private void takeBackFrame(StationView view, float dt, CookingPotMenu menu) {
        takeBack = ItemStack.EMPTY;
        takeBackCell = -1;
        scoopingDish = false;
        NodeView sunkNode = view.node("sunk").orElse(null);
        NodeView scoop = view.node("scoop").orElse(null);
        if (dip != null && !dip.frame(view, dt)) {
            dip = null;
            // The dip drew the filled dish on the node: the next offer (a batch's next serving) sets its vessel again.
            offeredItem = null;
        }
        int last = -1;
        for (int i = 0; i < cells.length; i++) {
            if (sunkCell[i]) {
                last = i;
            }
        }
        // A dish owing its vessel is scooped only with one, as Delight offers only a bowl there is: the one the server will take.
        Item soupVessel = menu == null ? null : soupVessel(view, ItemStack.EMPTY);
        boolean soup = soupVessel != null;
        boolean on = sunkNode != null && menu != null && working(view) && view.isFocused() && !covered(view, menu)
                && (soup || last >= 0) && menu.getCarried().isEmpty() && dip == null && !handsBusy();
        float surface = soupSurface();
        if (sunkNode != null) {
            // The whole surface takes the click; what floats lies higher and keeps its own.
            sunkNode.setEnabled(on && !byHand(view));
            sunkNode.moveTo(0.0F, surface, 0.0F, 0.0F);
        }
        if (dip != null || scoop == null) {
            return;
        }
        if (byHand(view)) {
            // The real hand reaches in (onHandGrip): nothing hangs see-through in it.
            scoop.setVisible(false);
            return;
        }
        Optional<Vector3f> over = on && sunkNode.isHovered() ? view.cursorOn(surface + OFFER_LIFT) : Optional.empty();
        if (over.isEmpty()) {
            scoop.setVisible(false);
            return;
        }
        Item shownItem;
        if (soup) {
            takeBack = result;
            scoopingDish = true;
            shownItem = soupVessel;
        } else {
            takeBack = cells[last];
            takeBackCell = last;
            Item container = takeBack.getItem().getCraftingRemainingItem();
            shownItem = container != null && container != Items.AIR ? container : takeBack.getItem();
        }
        if (offeredItem != shownItem) {
            offeredItem = shownItem;
            scoop.setVisual(Visual.ofItem(shownItem).withAnchor(ITEM_MIDDLE));
            scoop.setTint(OFFERED);
        }
        scoop.scaleTo(TAKE_BACK_SCALE, 0.0F);
        scoop.setVisible(true);
        scoopAt.set(over.get().x, surface + OFFER_LIFT, over.get().z);
        scoop.moveTo(over.get().x - SCOOP_ORIGIN.x, surface + OFFER_LIFT - SCOOP_ORIGIN.y, over.get().z - SCOOP_ORIGIN.z, 0.0F);
    }

    /**
     * The click on the broth: the offered thing dips in, comes up full and goes to the inventory; a dish into the hand instead
     * when the inventory has no room for it, as Delight's last bowl stays in the hand.
     */
    private void takeBack(StationView view) {
        ItemStack stack = takeBack;
        if (stack.isEmpty() || dip != null) {
            return;
        }
        if (scoopingDish) {
            scoopAt(view, offeredItem, Optional.of(new Vector3f(scoopAt)));
            return;
        }
        int cell = takeBackCell + 1;
        dipFrom(view, stack.getItem(), () -> {
            if (view.menu() != null) {
                view.menu().click(cell, 0, ClickType.QUICK_MOVE);
            }
        });
    }

    /**
     * A serving of the soup is scooped with the vessel: one per click, every one there are vessels for with shift, as Delight's
     * pot. The server takes it one by one ({@link PotScoop}, the vessel paid there: the cursor's, else the selected slot's, the
     * hotbar's, the rest's, as {@link #soupVessel} offers). The vessel dips where it hangs and is taken once it comes up full.
     */
    private void scoopAt(StationView view, Item vessel, Optional<Vector3f> at) {
        if (dip != null || vessel == null || view.menu() == null) {
            return;
        }
        boolean all = net.minecraft.client.gui.screens.Screen.hasShiftDown();
        Runnable take = () -> {
            if (view.menu() != null) {
                ModNetwork.sendToServer(new PotScoop.Payload(all));
            }
        };
        NodeView scoop = view.node("scoop").orElse(null);
        if (scoop == null || at.isEmpty()) {
            take.run();
            return;
        }
        scoopAt.set(at.get());
        if (offeredItem != vessel || !scoop.isVisible()) {
            offeredItem = vessel;
            scoop.setVisual(Visual.ofItem(vessel).withAnchor(ITEM_MIDDLE));
            scoop.setTint(OFFERED);
            scoop.scaleTo(TAKE_BACK_SCALE, 0.0F);
            scoop.moveTo(scoopAt.x - SCOOP_ORIGIN.x, scoopAt.y - SCOOP_ORIGIN.y, scoopAt.z - SCOOP_ORIGIN.z, 0.0F);
            scoop.setVisible(true);
        }
        // What comes up: the dish as it is drawn, or the vessel itself where the dish's own picture shows another one (a tea's
        // icon is its bowl, scooped into a teacup).
        Item filled = PotVessels.changes(view.level(), result, vessel) ? vessel : result.getItem();
        dipFrom(view, filled, take);
    }

    /**
     * The hanging thing dips into the soup where it hangs and comes up full; then {@code take} takes it, and the library's gain
     * flies it to its slot. Taken at once when nothing hangs to dip.
     */
    private void dipFrom(StationView view, Item filled, Runnable take) {
        NodeView scoop = view.node("scoop").orElse(null);
        if (scoop == null || !scoop.isVisible()) {
            take.run();
            return;
        }
        dip = new KitchenMotions.Dip(scoop, filled, scoopAt, SCOOP_ORIGIN, () -> 8.0F + BROTH_DEPTH * broth,
                view.node("broth").orElse(null), TAKE_BACK_SCALE, 8.0F * SCOOP_BASE * TAKE_BACK_SCALE, 0xFF000000 | shownBroth,
                () -> view.playSound(SLOSH, "broth", 0.45F, 1.1F), take);
    }

    private float soupSurface() {
        return 8.0F + BROTH_DEPTH * broth;
    }

    /**
     * The vessel the waiting soup is scooped with now, null when there is no soup or nothing to scoop it with. A dish that came
     * paid (its vessel laid in) is in its vessel already; one owing its vessel takes the one the server will take:
     * {@code carried} when it is one, else the selected slot's, the hotbar's, the rest's.
     */
    private Item soupVessel(StationView view, ItemStack carried) {
        Player player = Minecraft.getInstance().player;
        if (player == null || !isServedInVessel(result)) {
            return null;
        }
        int owed = CampfirePots.owedVessels(CampfirePots.at(view.level(), view.pos()));
        if (owed < result.getCount()) {
            Item servedIn = PotVessels.servedIn(result);
            return servedIn != null ? servedIn : dishVessels.getOrDefault(result.getItem(), Items.BOWL);
        }
        List<Item> vessels = PotVessels.vesselsOf(view.level(), result);
        // Creative as well: nothing is offered without a vessel, as the server takes nothing without one.
        return PotVessels.vesselAt(player, carried, PotVessels.vesselSlot(player, carried, vessels));
    }

    /** Whether the stack on the cursor, clicked on the open pot, scoops the soup waiting there (it owes this vessel). */
    private boolean scoopsWith(StationView view, ItemStack carried) {
        CookingPotMenu menu = menu(view);
        return menu != null && dip == null && scoopNext == null && scoopWait <= 0.0F && !handsBusy() && !covered(view, menu)
                && CampfirePots.owedVessels(CampfirePots.at(view.level(), view.pos())) > 0
                && soupVessel(view, carried) == carried.getItem();
    }

    /** How a new stack comes in: dropped from the cursor, flown in from the player, shared out of a heap, or simply there. */
    private Floater arrive(StationView view, int kind, int rank, int arriving) {
        Floater floater = new Floater();
        floater.seed = Mth.frac((kind * 31 + rank) * 0.6180339F + 0.137F);
        floater.yaw = floater.seed * 360.0F;
        Floater sibling = rank > 0 ? floaters.get(kind + "#0") : null;
        if (!settled) {
            return floater;
        }
        if (sibling != null && Float.isNaN(sibling.arrive) && !Float.isNaN(sibling.x)) {
            // Shared out of a heap already floating: it starts where the heap floats and drifts off on its own way.
            floater.heap = sibling;
            return floater;
        }
        if (sibling != null) {
            // Came in with the first of its kind as one heap: it goes in with it and drifts apart once it floats.
            floater.heap = sibling;
            floater.arrive = sibling.arrive;
            floater.arriveTime = sibling.arriveTime;
            floater.from = sibling.from;
            floater.arc = sibling.arc;
            return floater;
        }
        floater.arrive = 0.0F;
        if (dropAge < 0.6F && dropAt != null) {
            floater.from = new Vector3f(dropAt.x - 8.0F, dropAt.y - 11.0F, dropAt.z - 8.0F);
            floater.arriveTime = dropInSoup ? BROUGHT_TIME : DROP_TIME;
            // It falls straight down where it was let go.
            floater.x = Mth.clamp(floater.from.x, -ROOM, ROOM);
            floater.z = Mth.clamp(floater.from.z, -ROOM, ROOM);
        } else if (fromPlayerAge < 2.0F) {
            int index = fromPlayerCount++;
            Optional<Vector3f> start = fromCook(view, 0.5F + (index % 5 - 2) * 0.05F, DROP_HEIGHT);
            floater.from = start.map(at -> new Vector3f(at.x - 8.0F, at.y - 11.0F, at.z - 8.0F)).orElse(new Vector3f(0.0F, 6.0F, -6.0F));
            floater.arriveTime = ARRIVE_TIME;
            floater.arrive = -index * ARRIVE_STAGGER;
            floater.arc = true;
        } else {
            floater.from = new Vector3f(0.0F, 4.0F, 0.0F);
            floater.arriveTime = DROP_TIME;
        }
        return floater;
    }

    /** A stack lands on the broth: a ring, a splash in the broth's colour, a plop. */
    private void splash(StationView view, Floater floater, int index) {
        view.node("broth").ifPresent(node -> node.ripple(8.0F + floater.x, 8.0F + floater.z, 0.5F));
        CampfireBlockEntity pot = CampfirePots.at(view.level(), view.pos());
        int brothColor = pot == null ? 0xFFFDF9CF : 0xFF000000 | pot.getBrothColor();
        view.spawnParticles(DiegesisParticles.SPLASH, CELL_NODES[index], 5, brothColor);
        view.playSound(PLOP, CELL_NODES[index], 0.5F, 0.92F + 0.03F * (index % 6));
    }

    /** A stack taken out into the hand drips and sloshes; one cooked away goes without a sound under the lid. */
    private void gone(StationView view, CookingPotMenu menu, Floater floater) {
        if (menu == null || menu.getCarried().isEmpty() || !Float.isNaN(floater.arrive)) {
            return;
        }
        Vector3f at = new Vector3f(8.0F + floater.x, 11.2F, 8.0F + floater.z);
        view.node("broth").ifPresent(node -> node.ripple(at.x, at.z, 0.3F));
        view.spawnParticles(DiegesisParticles.DROPLET, at, new Vector3f(0.0F, 4.0F, 0.0F), 1.2F, 3, 0);
        view.playSound(SLOSH, "broth", 0.45F, 0.9F + 0.2F * view.level().random.nextFloat());
    }

    /**
     * Stacks on the broth do not lie on each other: they push apart, round the dish in the middle, and stay inside the walls; a
     * heap just in comes apart over a moment, not at once.
     */
    private void shoulder(List<Integer> order, boolean dish, float radius, float dt) {
        float share = Math.min(1.0F, dt * SHOULDER_RATE);
        for (int pass = 0; pass < 2; pass++) {
            for (int a = 0; a < order.size(); a++) {
                Floater one = floaters.get(cellIds[order.get(a)]);
                if (dish) {
                    float apart = (float) Math.hypot(one.x, one.z);
                    float least = radius * 2.2F;
                    if (apart < least) {
                        float nx = apart > 0.001F ? one.x / apart : Mth.cos(a);
                        float nz = apart > 0.001F ? one.z / apart : Mth.sin(a);
                        shift(one, nx * (least - apart) * share, nz * (least - apart) * share);
                    }
                }
                for (int b = a + 1; b < order.size(); b++) {
                    Floater other = floaters.get(cellIds[order.get(b)]);
                    float dx = other.x - one.x;
                    float dz = other.z - one.z;
                    float apart = (float) Math.hypot(dx, dz);
                    if (apart < radius * 2.0F) {
                        float nx = apart > 0.001F ? dx / apart : Mth.cos(a + b);
                        float nz = apart > 0.001F ? dz / apart : Mth.sin(a + b);
                        float move = (radius * 2.0F - apart) / 2.0F * share;
                        shift(one, -nx * move, -nz * move);
                        shift(other, nx * move, nz * move);
                    }
                }
            }
        }
    }

    private static void shift(Floater floater, float x, float z) {
        floater.x = Mth.clamp(floater.x + x, -ROOM, ROOM);
        floater.z = Mth.clamp(floater.z + z, -ROOM, ROOM);
    }

    /**
     * Each thing drifts on its own slow way, as things loose in a broth do: its heading wanders by two slow
     * swings of its own pace and size, never round and round; its pace swells and fades; the walls and its neighbours turn it
     * gently away; and it turns slowly about itself, now one way, now the other. Its heading is the pot's, not the scene's, so
     * the scene facing another cook changes nothing. What is still coming in does not drift.
     */
    private void drift(List<Integer> order, boolean dish, float radius, float dt) {
        float ease = 1.0F - (float) Math.exp(-dt / DRIFT_EASE);
        float edge = ROOM - WALL_SOFT;
        for (int a = 0; a < order.size(); a++) {
            Floater one = floaters.get(cellIds[order.get(a)]);
            if (!Float.isNaN(one.arrive)) {
                one.vx = 0.0F;
                one.vz = 0.0F;
                continue;
            }
            float s = one.seed;
            float t = time + s * 97.0F;
            float heading = s * Mth.TWO_PI + 1.7F * Mth.sin((0.11F + 0.09F * s) * t)
                    + 0.9F * Mth.sin((0.29F + 0.17F * Mth.frac(s * 7.3F)) * t + 2.1F) - potTurn * Mth.DEG_TO_RAD;
            float pace = DRIFT_SPEED * (0.55F + 0.45F * Mth.frac(s * 5.1F)) * (0.6F + 0.4F * Mth.sin((0.21F + 0.13F * Mth.frac(s * 3.7F)) * t + 0.7F));
            float wantX = Mth.cos(heading) * pace;
            float wantZ = Mth.sin(heading) * pace;
            // Turned back off the walls, the harder the nearer.
            if (Math.abs(one.x) > edge) {
                wantX -= Math.signum(one.x) * (Math.abs(one.x) - edge) * WALL_PULL;
            }
            if (Math.abs(one.z) > edge) {
                wantZ -= Math.signum(one.z) * (Math.abs(one.z) - edge) * WALL_PULL;
            }
            // Kept off its neighbours and off the dish in the middle, gently.
            if (dish) {
                float apart = (float) Math.hypot(one.x, one.z);
                float keep = radius * (KEEP_OFF + 0.3F);
                if (apart < keep && apart > 0.001F) {
                    wantX += one.x / apart * (keep - apart) * KEEP_OFF_PULL;
                    wantZ += one.z / apart * (keep - apart) * KEEP_OFF_PULL;
                }
            }
            for (int b = 0; b < order.size(); b++) {
                Floater other = floaters.get(cellIds[order.get(b)]);
                if (b == a || Float.isNaN(other.x)) {
                    continue;
                }
                float dx = one.x - other.x;
                float dz = one.z - other.z;
                float apart = (float) Math.hypot(dx, dz);
                float keep = radius * KEEP_OFF;
                if (apart < keep && apart > 0.001F) {
                    wantX += dx / apart * (keep - apart) * KEEP_OFF_PULL;
                    wantZ += dz / apart * (keep - apart) * KEEP_OFF_PULL;
                }
            }
            one.vx += (wantX - one.vx) * ease;
            one.vz += (wantZ - one.vz) * ease;
            one.x = Mth.clamp(one.x + one.vx * dt, -ROOM, ROOM);
            one.z = Mth.clamp(one.z + one.vz * dt, -ROOM, ROOM);
            one.yaw += DRIFT_TURN * Mth.sin((0.17F + 0.11F * Mth.frac(s * 11.3F)) * t + s * 5.0F) * dt;
            stirred(one, dt);
        }
    }

    /** What floats goes round with a soup the ladle stirs, and gives way to the ladle; nothing in a pot nobody stirs. */
    private void stirred(Floater one, float dt) {
        float round = stir.current() * dt;
        if (round != 0.0F) {
            float x = one.x;
            one.x = Mth.clamp(x * Mth.cos(round) - one.z * Mth.sin(round), -ROOM, ROOM);
            one.z = Mth.clamp(x * Mth.sin(round) + one.z * Mth.cos(round), -ROOM, ROOM);
            one.yaw -= round * Mth.RAD_TO_DEG;
        }
        if (ladleFoot == null) {
            return;
        }
        float dx = one.x - (ladleFoot.x - 8.0F);
        float dz = one.z - (ladleFoot.z - 8.0F);
        float apart = (float) Math.hypot(dx, dz);
        if (apart < LADLE_PUSH && apart > 0.001F) {
            float push = (LADLE_PUSH - apart) * Math.min(1.0F, dt * LADLE_PUSH_RATE) / apart;
            shift(one, dx * push, dz * push);
        }
    }

    /** As the scene's flat slots lie, for the pot nobody here works at (its slots are then empty to the scene). */
    private static void lying(StationView view, ItemStack stack, int seed, PoseStack poseStack, MultiBufferSource buffers, int light,
            float size) {
        if (stack.isEmpty()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        boolean block = minecraft.getItemRenderer().getModel(stack, view.level(), null, 0).isGui3d();
        poseStack.pushPose();
        poseStack.translate(0.0F, block ? size * 0.25F : 0.07F, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
        if (!block) {
            poseStack.mulPose(Axis.XP.rotationDegrees(-90.0F));
        }
        poseStack.scale(size, size, size);
        minecraft.getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, poseStack,
                DiegesisClient.items(buffers), view.level(), seed);
        poseStack.popPose();
    }

    // ---------------------------------------------------------------------------------------------------------------
    // The badge
    // ---------------------------------------------------------------------------------------------------------------

    /**
     * Delight's badge right of the pot, for the cook only, coming with the camera: the dish the pot makes (Cobblemon's own
     * preview, seasonings and all), how many servings are still to come as a stack count, and a bar for the batch under the lid;
     * with nothing to cook, the dish waiting to be taken and how many servings of it wait, as Delight's shows its meal. Under it
     * the vessel that dish is taken out in, when it owes one ({@link #badgeVessel}).
     */
    private void badgeFrame(StationView view, CookingPotMenu menu) {
        float appear = appear(view);
        boolean nowHere = menu != null && working(view) && (isWorkedAt(view) || byHand(view)) && appear > SPECK;
        ItemStack cooking = nowHere ? preview(view, menu) : ItemStack.EMPTY;
        boolean waiting = nowHere && cooking.isEmpty() && !result.isEmpty();
        ItemStack dish = waiting ? result : cooking;
        boolean shown = nowHere && !dish.isEmpty();
        if (shown != here || shown && !ItemStack.isSameItemSameComponents(dish, shownDish)) {
            here = shown;
            shownDish = dish.copy();
            for (String part : BADGE_PARTS) {
                view.node(part).ifPresent(node -> node.setVisible(shown));
            }
            if (shown) {
                view.node("preview").ifPresent(node -> {
                    node.setVisual(Visual.ofItem(dish.getItem()).withAnchor(ITEM_MIDDLE));
                    node.setTooltipItem(dish);
                });
            }
        }
        for (String part : BADGE_PARTS) {
            view.node(part).ifPresent(node -> node.scaleTo(appear, 0.0F));
        }
        for (String part : VESSEL_PARTS) {
            view.node(part).ifPresent(node -> node.scaleTo(appear, 0.0F));
        }
        List<Item> vessels = shown ? badgeVessels(view, menu, dish, waiting) : List.of();
        Item vessel = null;
        int heldCount = 0;
        Player player = Minecraft.getInstance().player;
        if (!vessels.isEmpty() && player != null) {
            // The one it would be taken with now (a tea goes into a bowl or a teacup), as the offer over the soup; else the first.
            ItemStack carried = menu.getCarried();
            Item held = PotVessels.vesselAt(player, carried, PotVessels.vesselSlot(player, carried, vessels));
            vessel = held != null ? held : vessels.get(0);
            heldCount = held != null ? PotVessels.countOf(player, carried, held) : 0;
        }
        showVessel(view, vessel, heldCount);
        if (!shown) {
            return;
        }
        if (waiting) {
            servingsKey = 0;
            servings = 0;
        } else {
            int key = Arrays.hashCode(Arrays.stream(cells).map(stack -> ItemStack.hashItemAndComponents(stack) * 31 + stack.getCount())
                    .toArray());
            if (key != servingsKey) {
                servingsKey = key;
                servings = PotRecipes.sets(Arrays.asList(cells).subList(0, PotClicks.GRID), view.level())
                        * dish.getCount();
            }
        }
        int count = waiting ? result.getCount() : servings;
        int bar = !waiting && lidOnNow(view, menu) ? Math.round(menu.getBurnProgress() * BAR_LENGTH) : 0;
        int shownHeldCount = vessel != null ? heldCount : 0;
        int drawn = (Math.min(count, 999) * 100 + bar) * 1000 + Math.min(shownHeldCount, 999);
        if (drawn != drawnDial) {
            drawnDial = drawn;
            view.node("dial").ifPresent(node -> node.setShape(bar == 0 && count < 2 && shownHeldCount < 2 ? null
                    : dial(bar, count, shownHeldCount), BADGE_TEXTURE, true));
        }
    }

    /**
     * The vessels the badge's dish may be taken out in, empty when it needs none: a dish waiting in the pot owing its vessel (one
     * that came paid is in its vessel already), or the dish the grid makes with the vessel left out.
     */
    private List<Item> badgeVessels(StationView view, CookingPotMenu menu, ItemStack dish, boolean waiting) {
        if (waiting) {
            if (CampfirePots.owedVessels(CampfirePots.at(view.level(), view.pos())) <= 0) {
                return List.of();
            }
        } else if (!menu.getPreviewItem().isEmpty() || menu.getCurrentActiveRecipe() != null || cooked == null) {
            return List.of();
        }
        List<Item> vessels = PotVessels.vesselsOf(view.level(), dish);
        if (vessels.isEmpty() && !waiting) {
            return List.of(cooked.served().vessel());
        }
        return vessels;
    }

    /** Draws the vessel under the dish: its slot light when the player has one, red with the vessel see-through when not. */
    private void showVessel(StationView view, Item vessel, int heldCount) {
        boolean withVessel = vessel != null;
        if (withVessel != plateWithVessel) {
            plateWithVessel = withVessel;
            view.node("badge").ifPresent(plate -> plate.setShape(plate(withVessel), BADGE_TEXTURE, true));
        }
        boolean held = heldCount > 0;
        if (vessel == shownVessel && held == shownHeld && heldVessels == heldCount) {
            return;
        }
        shownVessel = vessel;
        shownHeld = held;
        heldVessels = heldCount;
        for (String part : VESSEL_PARTS) {
            view.node(part).ifPresent(node -> node.setVisible(withVessel));
        }
        if (!withVessel) {
            return;
        }
        view.node("vessel_slot").ifPresent(slot -> slot.setTint(held ? VESSEL_HELD : VESSEL_MISSING));
        view.node("vessel").ifPresent(node -> {
            node.setVisual(Visual.ofItem(vessel).withAnchor(ITEM_MIDDLE));
            node.setTint(held ? 0xFFFFFFFF : VESSEL_GHOST);
            node.setTooltipItem(new ItemStack(vessel, Math.max(1, heldCount)));
        });
    }

    /**
     * The badge's dark plate, a little round at the corners, two pixels round the dish (Delight's keeps its stars above it; this
     * pot has none); taller with the vessel's slot under the dish.
     */
    private static MeshShape plate(boolean withVessel) {
        int bottom = withVessel ? VESSEL_TOP + VESSEL_SLOT + 2 : 12;
        MeshShape.Builder shape = MeshShape.builder();
        pixels(shape, -10, -10, 20, bottom + 10);
        pixels(shape, -9, -11, 18, 1);
        pixels(shape, -9, bottom, 18, 1);
        return shape.build();
    }

    private static MeshShape dial(int bar, int count, int held) {
        MeshShape.Builder shape = MeshShape.builder();
        if (bar > 0) {
            pixels(shape, BAR_LEFT, BAR_TOP, bar, 1);
        }
        if (count > 1) {
            digits(shape, count, COUNT_RIGHT, COUNT_TOP);
        }
        if (held > 1) {
            // The player's count at the slot's lower right, as a stack's count.
            digits(shape, held, VESSEL_SLOT / 2 + 1, VESSEL_TOP + VESSEL_SLOT - 5);
        }
        return shape.build();
    }

    /** A number in the 3x5 digits, its last digit ending at {@code right}. */
    private static void digits(MeshShape.Builder shape, int number, int right, int top) {
        String digits = Integer.toString(Math.min(number, 999));
        int x = right - digits.length() * 4 + 1;
        for (char c : digits.toCharArray()) {
            String[] glyph = DIGITS[c - '0'];
            for (int row = 0; row < glyph.length; row++) {
                for (int column = 0; column < 3; column++) {
                    if (glyph[row].charAt(column) == '#') {
                        pixels(shape, x + column, top + row, 1, 1);
                    }
                }
            }
            x += 4;
        }
    }

    /** A flat rectangle of the badge, in pixels of the icon: x to the right and z down as the player sees it. */
    private static void pixels(MeshShape.Builder shape, float x, float z, float width, float height) {
        float left = -(x + width) * PIXEL;
        float right = -x * PIXEL;
        float top = -z * PIXEL;
        float bottom = -(z + height) * PIXEL;
        shape.corner(left, 0.0F, top, 0.0F, 1.0F, 0.0F, 1.0F, 0.0F)
                .corner(right, 0.0F, top, 1.0F, 1.0F, 0.0F, 1.0F, 0.0F)
                .corner(right, 0.0F, bottom, 1.0F, 0.0F, 0.0F, 1.0F, 0.0F)
                .corner(left, 0.0F, bottom, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F);
    }

    /** The badge grows over the last three quarters of the camera's way in and goes in the first part of the way back. */
    private static float appear(StationView view) {
        if (!isWorkedAt(view) || DiegesisClient.goingOver() < 1.0F) {
            return 1.0F;
        }
        float t = Mth.clamp((DiegesisClient.arrival() - APPEAR_FROM) / (1.0F - APPEAR_FROM), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static boolean isWorkedAt(StationView view) {
        return DiegesisClient.focusedStation().map(focused -> focused.pos().equals(view.pos())).orElse(false);
    }

    private static float smooth(float t) {
        float k = Mth.clamp(t, 0.0F, 1.0F);
        return k * k * (3.0F - 2.0F * k);
    }

    /** What lies in the pot, for the book's "what can be made": the grid and the seasonings. */
    List<ItemStack> inPot() {
        List<ItemStack> in = new ArrayList<>();
        for (ItemStack stack : cells) {
            if (!stack.isEmpty()) {
                in.add(stack.copy());
            }
        }
        return in;
    }

    static PotBehavior worked() {
        return worked;
    }
}
