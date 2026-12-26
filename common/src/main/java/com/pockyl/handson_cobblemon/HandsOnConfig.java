package com.pockyl.handson_cobblemon;

import net.minecraft.util.Mth;

import java.io.IOException;
import java.io.StringReader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.function.Function;

/**
 * What a player or a modpack can turn off or tune, in {@code config/handson_cobblemon.properties} (the same file on every
 * loader): read at startup, changed in game from the mod list's config button (on Fabric with Mod Menu). Every option is
 * read where it is used, so a change in game takes effect at once, except the stations, which are registered at startup.
 * On a server only {@link #PET_WILD} and {@link #COME_TO_HAND} matter: they decide for everybody there.
 */
public final class HandsOnConfig {
    private static final String FILE = HandsOnCobblemon.MOD_ID + ".properties";
    private static final String[] HEADER = {
            "Hands-On Cobblemon. In game: the mod's config button in the mod list (on Fabric with Mod Menu).",
            "Restart the game after a change made here. true or false, or a number in the range given."};
    private static final List<Option<?>> OPTIONS = new ArrayList<>();

    public static final Option<Boolean> HELD_POKEDEX = toggle("held_pokedex", true,
            "the Pokedex is raised into both hands and worked on its own displays. Off, Cobblemon's screen opens as usual.");
    public static final Option<Boolean> LIVE_DISPLAYS = toggle("live_displays", true,
            "the displays of a Pokedex lying in your hand show its screen, alive. Off, they show the device's own blue.");
    public static final Option<Double> POKEDEX_DISTANCE = number("pokedex_distance", 1.0, 0.8, 1.25,
            "how far before the eyes the Pokedex is held up, 0.8 (nearer, bigger) to 1.25 (farther, smaller).");
    public static final Option<Double> POKEDEX_TILT = number("pokedex_tilt", 1.0, 0.0, 2.0,
            "how much the Pokedex held up turns after the mouse, 0 (not at all) to 2.");
    public static final Option<Double> POKEDEX_MOTION = number("pokedex_motion", 1.0, 0.0, 1.0,
            "how much the Pokedex held up breathes, sways and lags behind the view, 0 (still) to 1.");
    public static final Option<Boolean> WALK_WITH_POKEDEX = toggle("walk_with_pokedex", true,
            "you can walk, jump and sneak with the Pokedex up, unless you are typing in its search.");
    public static final Option<Double> VR_POKEDEX_SIZE = number("vr_pokedex_size", 1.0, 0.7, 1.6,
            "VR only: how big the Pokedex opens in the air, 0.7 to 1.6. Both hands on it and pulled apart change it too.");
    public static final Option<Boolean> OTHERS_POKEDEX = toggle("others_pokedex", true,
            "the players around you are seen holding their Pokedex up in both hands.");
    public static final Option<Boolean> PETTING = toggle("petting", true,
            "Pokemon are petted by hand: the use key with an empty hand on a Pokemon.");
    public static final Option<Boolean> PET_WILD = toggle("pet_wild", true,
            "wild Pokemon are petted too. Off, only those with an owner. Off in a server's file, it is off for everyone there.");
    public static final Option<Boolean> COME_TO_HAND = toggle("come_to_hand", true,
            "a wild Pokemon or your own a little out of reach walks up to be petted. On a server, the server's file decides.");
    public static final Option<Boolean> FEEDING = toggle("feeding", true,
            "treats, medicine, stones, TMs and held items are given to Pokemon by hand.");
    public static final Option<Boolean> HEALING = toggle("healing", true,
            "your hand lays your party's balls on the Healing Machine's tray.");
    public static final Option<Boolean> VR_THROW = toggle("vr_throw", true,
            "VR only: your hand takes a Pokemon's ball off the party panel at the other hand, and a throw sends it out.");
    public static final Option<Boolean> CAMPFIRE_POT = toggle("campfire_pot", true,
            "the campfire pot is a station, cooked at by hand. Off, it keeps Cobblemon's menu. Restart after a change.");
    public static final Option<Boolean> TM_MACHINE = toggle("tm_machine", true,
            "the TM Machine is a station, its screen on its lid. Off, it keeps Cobblemon's menu. Restart after a change.");
    public static final Option<Boolean> PC = toggle("pc", true,
            "the PC is a station, its screen on its monitor. Off, it keeps Cobblemon's screen. Restart after a change.");
    public static final Option<Boolean> PASTURE = toggle("pasture", true,
            "the pasture block is a station, its screen on its monitor. Off, it keeps Cobblemon's screen. Restart after a change.");
    public static final Option<Boolean> LECTERN = toggle("lectern", true,
            "a Pokedex on Cobblemon's lectern is read where it lies. Off, Cobblemon's screen opens. Restart after a change.");

    private static Path path;

    private HandsOnConfig() {
    }

    /** One line of the file. */
    public static final class Option<T> {
        public final String key;
        private final String what;
        private final T usual;
        private final Function<String, T> read;
        public final double least;
        public final double most;
        private volatile T value;

        private Option(String key, T usual, Function<String, T> read, String what, double least, double most) {
            this.key = key;
            this.what = what;
            this.usual = usual;
            this.read = read;
            this.least = least;
            this.most = most;
            value = usual;
        }

        public T get() {
            return value;
        }

        public void set(T to) {
            value = to;
        }

        private void read(Properties values) {
            String text = values.getProperty(key);
            if (text != null) {
                try {
                    value = read.apply(text.trim());
                } catch (IllegalArgumentException exception) {
                    HandsOnCobblemon.LOGGER.warn("{} in {} makes no sense, using {}", key, path, usual);
                    value = usual;
                }
            }
        }
    }

    /** Every option, in the file's order. */
    public static List<Option<?>> options() {
        return Collections.unmodifiableList(OPTIONS);
    }

    private static Option<Boolean> toggle(String key, boolean usual, String what) {
        Option<Boolean> option = new Option<>(key, usual, text -> {
            if (!text.equalsIgnoreCase("true") && !text.equalsIgnoreCase("false")) {
                throw new IllegalArgumentException(text);
            }
            return Boolean.parseBoolean(text);
        }, what, 0.0, 1.0);
        OPTIONS.add(option);
        return option;
    }

    private static Option<Double> number(String key, double usual, double least, double most, String what) {
        Option<Double> option = new Option<>(key, usual, text -> {
            double value = Double.parseDouble(text);
            if (Double.isNaN(value)) {
                throw new IllegalArgumentException(text);
            }
            return Mth.clamp(value, least, most);
        }, what, least, most);
        OPTIONS.add(option);
        return option;
    }

    /** Reads the file in {@code dir}, then writes it back with every key, so a player sees what there is to change. */
    public static void load(Path dir) {
        path = dir.resolve(FILE);
        if (Files.exists(path)) {
            Properties values = new Properties();
            try {
                values.load(new StringReader(Files.readString(path, StandardCharsets.UTF_8)));
            } catch (IOException | IllegalArgumentException exception) {
                HandsOnCobblemon.LOGGER.warn("Could not read {}, using the defaults", path, exception);
                return;
            }
            OPTIONS.forEach(option -> option.read(values));
        }
        save();
    }

    /** Written with every key and what it does. */
    public static void save() {
        if (path == null) {
            return;
        }
        try {
            Files.createDirectories(path.getParent());
            try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                for (String line : HEADER) {
                    writer.write("# " + line + "\n");
                }
                for (Option<?> option : OPTIONS) {
                    writer.write("# " + option.key + ": " + option.what + "\n");
                }
                for (Option<?> option : OPTIONS) {
                    writer.write(option.key + "=" + option.get() + "\n");
                }
            }
        } catch (IOException exception) {
            HandsOnCobblemon.LOGGER.warn("Could not write {}", path, exception);
        }
    }

    public static boolean on(Option<Boolean> option) {
        return option.get();
    }

    public static float number(Option<Double> option) {
        return option.get().floatValue();
    }
}
