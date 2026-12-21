package com.pockyl.handson_cobblemon.station;

import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Plain left and right clicks on the pot's menu slots that lay its grid out, worked out on copies before anything is sent.
 * They are exactly the clicks a player would make in Cobblemon's own screen to lay the same grid by hand, so the server sees
 * nothing it would not see from that screen. Cells 0-8 are the grid (menu slots 1-9), 9-11 the seasoning slots (10-12).
 */
public final class PotClicks {
    /** Cells of the grid and of the seasoning slots together. */
    public static final int CELLS = 12;
    public static final int GRID = 9;

    private PotClicks() {
    }

    /** One click: {@code button} 0 is left, 1 right, always a plain pick-up click. */
    public record Click(int cell, int button) {
        public int menuSlot() {
            return cell + 1;
        }
    }

    /** Clicks and what the cells and the cursor hold after them. */
    public record Plan(List<Click> clicks, ItemStack[] cells, ItemStack carried) {
    }

    /**
     * Clicks that put what is on the cursor into the cells {@code from..to-1}: onto the same kind first, then into the first empty
     * cell. With {@code one} a single item goes. No clicks when there is no room; whatever does not fit stays on the cursor.
     */
    public static Plan put(ItemStack[] cells, ItemStack carried, boolean one, int from, int to) {
        Sim sim = new Sim(cells, carried);
        int button = one ? 1 : 0;
        for (int cell = from; cell < to && !sim.carried.isEmpty(); cell++) {
            ItemStack in = sim.cells[cell];
            if (!in.isEmpty() && ItemStack.isSameItemSameComponents(in, sim.carried) && in.getCount() < in.getMaxStackSize()) {
                sim.click(cell, button);
                if (one) {
                    break;
                }
            }
        }
        boolean placed = one && sim.carried.getCount() < carried.getCount();
        for (int cell = from; cell < to && !sim.carried.isEmpty() && !placed; cell++) {
            if (sim.cells[cell].isEmpty()) {
                sim.click(cell, button);
                break;
            }
        }
        return new Plan(sim.clicks, sim.cells, sim.carried);
    }

    /**
     * Clicks that turn the grid as it lies into {@code target}, which holds the same things in other cells; the cursor is empty
     * before and after. Things move only where they must: a cell already right is never touched.
     */
    public static List<Click> lay(ItemStack[] cells, ItemStack[] target) {
        Sim sim = new Sim(cells, ItemStack.EMPTY);
        for (int guard = 0; guard < 64; guard++) {
            int wrong = -1;
            for (int cell = 0; cell < GRID && wrong < 0; cell++) {
                ItemStack in = sim.cells[cell];
                if (!in.isEmpty() && !ItemStack.isSameItemSameComponents(in, target[cell])) {
                    wrong = cell;
                }
            }
            if (wrong < 0) {
                break;
            }
            ItemStack kind = sim.cells[wrong];
            int free = -1;
            int taken = -1;
            for (int cell = 0; cell < GRID; cell++) {
                if (lacks(sim, target, cell, kind) > 0) {
                    if (sim.cells[cell].isEmpty() || ItemStack.isSameItemSameComponents(sim.cells[cell], kind)) {
                        free = free < 0 ? cell : free;
                    } else {
                        taken = taken < 0 ? cell : taken;
                    }
                }
            }
            if (free >= 0) {
                sim.move(wrong, free, Math.min(kind.getCount(), lacks(sim, target, free, kind)));
            } else if (taken >= 0) {
                sim.swap(wrong, taken);
            } else {
                return null;
            }
        }
        for (int guard = 0; guard < 64; guard++) {
            int over = -1;
            for (int cell = 0; cell < GRID && over < 0; cell++) {
                if (!sim.cells[cell].isEmpty() && sim.cells[cell].getCount() > target[cell].getCount()) {
                    over = cell;
                }
            }
            if (over < 0) {
                break;
            }
            ItemStack kind = sim.cells[over];
            int under = -1;
            for (int cell = 0; cell < GRID && under < 0; cell++) {
                if (lacks(sim, target, cell, kind) > 0) {
                    under = cell;
                }
            }
            if (under < 0) {
                return null;
            }
            sim.move(over, under, Math.min(kind.getCount() - target[over].getCount(), lacks(sim, target, under, kind)));
        }
        for (int cell = 0; cell < GRID; cell++) {
            if (!ItemStack.matches(sim.cells[cell], target[cell])) {
                return null;
            }
        }
        return sim.clicks;
    }

    /** How many of {@code kind} the cell still lacks to be as the target has it; 0 when the target wants another kind there. */
    private static int lacks(Sim sim, ItemStack[] target, int cell, ItemStack kind) {
        ItemStack wanted = target[cell];
        if (wanted.isEmpty() || !ItemStack.isSameItemSameComponents(wanted, kind)) {
            return 0;
        }
        ItemStack in = sim.cells[cell];
        int has = !in.isEmpty() && ItemStack.isSameItemSameComponents(in, kind) ? in.getCount() : 0;
        return Math.max(0, wanted.getCount() - has);
    }

    /** The cells and the cursor as vanilla's pick-up click changes them, recording every click. */
    static final class Sim {
        final ItemStack[] cells;
        ItemStack carried;
        final List<Click> clicks = new ArrayList<>();

        Sim(ItemStack[] cells, ItemStack carried) {
            this.cells = new ItemStack[cells.length];
            for (int i = 0; i < cells.length; i++) {
                this.cells[i] = cells[i].copy();
            }
            this.carried = carried.copy();
        }

        /** Moves {@code count} from {@code from} to {@code to}, which is empty or holds the same kind with room for them. */
        void move(int from, int to, int count) {
            int all = cells[from].getCount();
            int rest = all - count;
            click(from, 0);
            if (rest == 0) {
                click(to, 0);
            } else if (count <= rest) {
                for (int i = 0; i < count; i++) {
                    click(to, 1);
                }
                click(from, 0);
            } else {
                for (int i = 0; i < rest; i++) {
                    click(from, 1);
                }
                click(to, 0);
            }
        }

        /** Swaps two cells of different kinds. */
        void swap(int a, int b) {
            click(a, 0);
            click(b, 0);
            click(a, 0);
        }

        /** Vanilla's {@code ClickType.PICKUP} on a plain slot that takes anything. */
        void click(int cell, int button) {
            clicks.add(new Click(cell, button));
            ItemStack in = cells[cell];
            if (in.isEmpty()) {
                if (!carried.isEmpty()) {
                    int count = button == 0 ? carried.getCount() : 1;
                    cells[cell] = carried.split(Math.min(count, carried.getMaxStackSize()));
                }
            } else if (carried.isEmpty()) {
                int count = button == 0 ? in.getCount() : (in.getCount() + 1) / 2;
                carried = in.split(count);
            } else if (ItemStack.isSameItemSameComponents(in, carried)) {
                int room = in.getMaxStackSize() - in.getCount();
                int count = Math.min(button == 0 ? carried.getCount() : 1, room);
                in.grow(count);
                carried.shrink(count);
            } else {
                cells[cell] = carried;
                carried = in;
            }
            if (cells[cell].isEmpty()) {
                cells[cell] = ItemStack.EMPTY;
            }
            if (carried.isEmpty()) {
                carried = ItemStack.EMPTY;
            }
        }
    }
}
