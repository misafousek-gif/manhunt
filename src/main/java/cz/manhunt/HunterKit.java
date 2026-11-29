package cz.manhunt;

import net.minecraft.block.BlockState;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.AxeItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.PickaxeItem;
import net.minecraft.item.SwordItem;
import net.minecraft.item.ToolItem;
import net.minecraft.item.ToolMaterial;
import net.minecraft.item.ToolMaterials;
import net.minecraft.tag.ItemTags;
import net.minecraft.tag.TagKey;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

/** Inventář, crafting a "auto-smelt" pro huntery. */
public final class HunterKit {
    private HunterKit() {}

    // ------------------------------------------------------------------ recepty

    public static final class Recipe {
        final Item result;
        final int count, planks, sticks, cobble, iron, gold, diamond, wool, apple;

        Recipe(Item result, int count, int planks, int sticks, int cobble, int iron, int gold, int diamond, int wool, int apple) {
            this.result = result;
            this.count = count;
            this.planks = planks;
            this.sticks = sticks;
            this.cobble = cobble;
            this.iron = iron;
            this.gold = gold;
            this.diamond = diamond;
            this.wool = wool;
            this.apple = apple;
        }
    }

    private static List<Recipe> recipes;

    //                       výsledek, ks, prkna, tyčky, kámen, železo, zlato, diamant, vlna, jablko
    private static Recipe r(Item i, int c, int p, int s, int cb, int fe, int au, int dia, int w, int ap) {
        return new Recipe(i, c, p, s, cb, fe, au, dia, w, ap);
    }

    /** Všechny recepty. První dva (dřevěný krumpáč a meč) jsou vždy první, zbytek si každý hunter zamíchá. */
    static List<Recipe> recipes() {
        if (recipes == null) {
            List<Recipe> l = new ArrayList<>();
            l.add(r(Items.WOODEN_PICKAXE, 1, 3, 2, 0, 0, 0, 0, 0, 0));
            l.add(r(Items.WOODEN_SWORD, 1, 2, 1, 0, 0, 0, 0, 0, 0));
            l.add(r(Items.STONE_PICKAXE, 1, 0, 2, 3, 0, 0, 0, 0, 0));
            l.add(r(Items.STONE_SWORD, 1, 0, 1, 2, 0, 0, 0, 0, 0));
            l.add(r(Items.STONE_AXE, 1, 0, 2, 3, 0, 0, 0, 0, 0));
            l.add(r(Items.WHITE_BED, 1, 3, 0, 0, 0, 0, 0, 3, 0));
            l.add(r(Items.IRON_SWORD, 1, 0, 1, 0, 2, 0, 0, 0, 0));
            l.add(r(Items.IRON_CHESTPLATE, 1, 0, 0, 0, 8, 0, 0, 0, 0));
            l.add(r(Items.IRON_PICKAXE, 1, 0, 2, 0, 3, 0, 0, 0, 0));
            l.add(r(Items.SHIELD, 1, 6, 0, 0, 1, 0, 0, 0, 0));
            l.add(r(Items.BUCKET, 1, 0, 0, 0, 3, 0, 0, 0, 0));
            l.add(r(Items.IRON_LEGGINGS, 1, 0, 0, 0, 7, 0, 0, 0, 0));
            l.add(r(Items.IRON_HELMET, 1, 0, 0, 0, 5, 0, 0, 0, 0));
            l.add(r(Items.IRON_BOOTS, 1, 0, 0, 0, 4, 0, 0, 0, 0));
            l.add(r(Items.IRON_AXE, 1, 0, 2, 0, 3, 0, 0, 0, 0));
            l.add(r(Items.LADDER, 3, 0, 7, 0, 0, 0, 0, 0, 0));
            l.add(r(Items.GOLDEN_SWORD, 1, 0, 1, 0, 0, 2, 0, 0, 0));
            l.add(r(Items.GOLDEN_AXE, 1, 0, 2, 0, 0, 3, 0, 0, 0));
            l.add(r(Items.GOLDEN_HELMET, 1, 0, 0, 0, 0, 5, 0, 0, 0));
            l.add(r(Items.GOLDEN_CHESTPLATE, 1, 0, 0, 0, 0, 8, 0, 0, 0));
            l.add(r(Items.GOLDEN_LEGGINGS, 1, 0, 0, 0, 0, 7, 0, 0, 0));
            l.add(r(Items.GOLDEN_BOOTS, 1, 0, 0, 0, 0, 4, 0, 0, 0));
            l.add(r(Items.GOLDEN_APPLE, 1, 0, 0, 0, 0, 8, 0, 0, 1));
            l.add(r(Items.DIAMOND_SWORD, 1, 0, 1, 0, 0, 0, 2, 0, 0));
            l.add(r(Items.DIAMOND_CHESTPLATE, 1, 0, 0, 0, 0, 0, 8, 0, 0));
            l.add(r(Items.DIAMOND_PICKAXE, 1, 0, 2, 0, 0, 0, 3, 0, 0));
            l.add(r(Items.DIAMOND_AXE, 1, 0, 2, 0, 0, 0, 3, 0, 0));
            l.add(r(Items.DIAMOND_LEGGINGS, 1, 0, 0, 0, 0, 0, 7, 0, 0));
            l.add(r(Items.DIAMOND_HELMET, 1, 0, 0, 0, 0, 0, 5, 0, 0));
            l.add(r(Items.DIAMOND_BOOTS, 1, 0, 0, 0, 0, 0, 4, 0, 0));
            recipes = l;
        }
        return recipes;
    }

    /** Zamíchané pořadí receptů = "povaha" huntera (každý craftí jinak). */
    public static List<Recipe> shuffledRecipes(long seed) {
        List<Recipe> all = recipes();
        List<Recipe> out = new ArrayList<>(all.subList(0, 2));
        List<Recipe> rest = new ArrayList<>(all.subList(2, all.size()));
        java.util.Collections.shuffle(rest, new java.util.Random(seed));
        out.addAll(rest);
        return out;
    }

    public static boolean needs(HunterEntity h, Recipe r) {
        SimpleInventory inv = h.getInventory();
        Item it = r.result;
        if (it instanceof SwordItem) return bestTier(inv, SwordItem.class) < tier(it);
        if (it instanceof PickaxeItem) return bestTier(inv, PickaxeItem.class) < tier(it);
        if (it instanceof AxeItem) return bestTier(inv, AxeItem.class) < tier(it);
        if (it instanceof ArmorItem a) {
            EquipmentSlot slot = a.getSlotType();
            int cur = Math.max(protection(h.getEquippedStack(slot)), bestArmorInInv(inv, slot));
            return cur < a.getProtection();
        }
        if (it == Items.SHIELD) return !h.getOffHandStack().isOf(Items.SHIELD) && inv.count(Items.SHIELD) == 0;
        if (it == Items.BUCKET) {
            return inv.count(Items.BUCKET) + inv.count(Items.WATER_BUCKET) + inv.count(Items.POWDER_SNOW_BUCKET) == 0;
        }
        if (it == Items.WHITE_BED) {
            return !h.hasBed() && countTag(inv, ItemTags.BEDS) == 0 && h.world.getRegistryKey() == World.OVERWORLD;
        }
        if (it == Items.LADDER) return inv.count(Items.LADDER) < 3 && bestTier(inv, PickaxeItem.class) >= 2;
        if (it == Items.GOLDEN_APPLE) return inv.count(Items.GOLDEN_APPLE) < 2;
        return false;
    }

    public static boolean canAfford(SimpleInventory inv, Recipe r, int extraPlanks) {
        int sticks = inv.count(Items.STICK);
        int stickShort = Math.max(0, r.sticks - sticks);
        int planksForSticks = ((stickShort + 3) / 4) * 2;
        int needPlanks = r.planks + planksForSticks + extraPlanks;
        if (countTag(inv, ItemTags.PLANKS) + countTag(inv, ItemTags.LOGS) * 4 < needPlanks) return false;
        return countTag(inv, ItemTags.STONE_TOOL_MATERIALS) >= r.cobble
                && inv.count(Items.IRON_INGOT) >= r.iron
                && inv.count(Items.GOLD_INGOT) >= r.gold
                && inv.count(Items.APPLE) >= r.apple
                && inv.count(Items.DIAMOND) >= r.diamond
                && countTag(inv, ItemTags.WOOL) >= r.wool;
    }

    public static void ensurePlanks(SimpleInventory inv, int n) {
        while (countTag(inv, ItemTags.PLANKS) < n && removeTag(inv, ItemTags.LOGS, 1)) {
            inv.addStack(new ItemStack(Items.OAK_PLANKS, 4));
        }
    }

    public static void ensureSticks(SimpleInventory inv, int n) {
        while (inv.count(Items.STICK) < n) {
            ensurePlanks(inv, 2);
            if (!removeTag(inv, ItemTags.PLANKS, 2)) return;
            inv.addStack(new ItemStack(Items.STICK, 4));
        }
    }

    private static void doCraft(HunterEntity h, Recipe r) {
        SimpleInventory inv = h.getInventory();
        ensureSticks(inv, r.sticks);
        ensurePlanks(inv, r.planks);
        removeTag(inv, ItemTags.PLANKS, r.planks);
        if (r.sticks > 0) inv.removeItem(Items.STICK, r.sticks);
        removeTag(inv, ItemTags.STONE_TOOL_MATERIALS, r.cobble);
        if (r.iron > 0) inv.removeItem(Items.IRON_INGOT, r.iron);
        if (r.gold > 0) inv.removeItem(Items.GOLD_INGOT, r.gold);
        if (r.apple > 0) inv.removeItem(Items.APPLE, r.apple);
        if (r.diamond > 0) inv.removeItem(Items.DIAMOND, r.diamond);
        removeTag(inv, ItemTags.WOOL, r.wool);
        ItemStack rest = inv.addStack(new ItemStack(r.result, r.count));
        if (!rest.isEmpty()) h.dropStack(rest);
    }

    /** Vyrobí jednu potřebnou věc pro sebe. Vrací true, pokud něco vyrobil. */
    public static boolean craftOne(HunterEntity h) {
        for (Recipe r : h.getRecipeOrder()) {
            if (!needs(h, r) || !canAfford(h.getInventory(), r, 0)) continue;
            doCraft(h, r);
            return true;
        }
        return false;
    }

    /** Vyrobí věc pro parťáka (sám ji už má). */
    public static boolean craftForMate(HunterEntity h, HunterEntity mate) {
        for (Recipe r : h.getRecipeOrder()) {
            if (!needs(mate, r) || needs(h, r) || hasSpare(h, r.result) || !canAfford(h.getInventory(), r, 0)) continue;
            doCraft(h, r);
            return true;
        }
        return false;
    }

    public static boolean craftableForMate(HunterEntity h, HunterEntity mate) {
        SimpleInventory inv = h.getInventory();
        int extra = inv.count(Items.CRAFTING_TABLE) > 0 ? 0 : 4;
        for (Recipe r : h.getRecipeOrder()) {
            if (needs(mate, r) && !needs(h, r) && !hasSpare(h, r.result) && canAfford(inv, r, extra)) return true;
        }
        return false;
    }

    public static Recipe recipeFor(Item item) {
        for (Recipe r : recipes()) if (r.result == item) return r;
        return null;
    }

    /** Má hunter tuhle věc "navíc" (může ji dát parťákovi a sám o nic nepřijde)? */
    public static boolean hasSpare(HunterEntity h, Item item) {
        SimpleInventory inv = h.getInventory();
        for (int i = 0; i < inv.size(); i++) {
            if (inv.getStack(i).isOf(item) && isSpare(h, i)) return true;
        }
        return false;
    }

    public static boolean isSpare(HunterEntity h, int slot) {
        SimpleInventory inv = h.getInventory();
        ItemStack s = inv.getStack(slot);
        Item it = s.getItem();
        if (s.isEmpty()) return false;
        if (it instanceof ArmorItem || it == Items.SHIELD) return true; // nasazené kusy jsou mimo inventář
        if (it instanceof SwordItem || it instanceof AxeItem || it instanceof PickaxeItem) {
            Class<?> cls = it instanceof SwordItem ? SwordItem.class : it instanceof AxeItem ? AxeItem.class : PickaxeItem.class;
            int t = tier(it);
            for (int i = 0; i < inv.size(); i++) {
                if (i != slot && cls.isInstance(inv.getStack(i).getItem()) && tier(inv.getStack(i).getItem()) >= t) return true;
            }
            return false;
        }
        if (s.isIn(ItemTags.BEDS)) return h.hasBed() || countTag(inv, ItemTags.BEDS) > 1;
        if (it == Items.BUCKET || it == Items.WATER_BUCKET || it == Items.LADDER || it == Items.GOLDEN_APPLE) {
            return inv.count(it) > 1;
        }
        return false;
    }

    /** Je co craftit? (počítá i s tím, že si musí udělat crafting table) */
    public static boolean craftableSomething(HunterEntity h) {
        SimpleInventory inv = h.getInventory();
        int extra = inv.count(Items.CRAFTING_TABLE) > 0 ? 0 : 4;
        for (Recipe r : recipes()) {
            if (needs(h, r) && canAfford(inv, r, extra)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ inventář

    public static int countTag(SimpleInventory inv, TagKey<Item> tag) {
        int n = 0;
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            if (!s.isEmpty() && s.isIn(tag)) n += s.getCount();
        }
        return n;
    }

    public static boolean removeTag(SimpleInventory inv, TagKey<Item> tag, int n) {
        if (n <= 0) return true;
        if (countTag(inv, tag) < n) return false;
        for (int i = 0; i < inv.size() && n > 0; i++) {
            ItemStack s = inv.getStack(i);
            if (s.isEmpty() || !s.isIn(tag)) continue;
            int take = Math.min(n, s.getCount());
            s.decrement(take);
            n -= take;
            if (s.isEmpty()) inv.setStack(i, ItemStack.EMPTY);
        }
        inv.markDirty();
        return true;
    }

    public static int tier(Item item) {
        if (item instanceof ToolItem t) {
            ToolMaterial m = t.getMaterial();
            if (m == ToolMaterials.WOOD || m == ToolMaterials.GOLD) return 1;
            return m.getMiningLevel() + 1;
        }
        return 0;
    }

    public static int bestTier(SimpleInventory inv, Class<? extends Item> cls) {
        int best = 0;
        for (int i = 0; i < inv.size(); i++) {
            Item it = inv.getStack(i).getItem();
            if (cls.isInstance(it)) best = Math.max(best, tier(it));
        }
        return best;
    }

    public static int protection(ItemStack s) {
        return s.getItem() instanceof ArmorItem a ? a.getProtection() : 0;
    }

    public static int bestArmorInInv(SimpleInventory inv, EquipmentSlot slot) {
        int best = 0;
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            if (s.getItem() instanceof ArmorItem a && a.getSlotType() == slot) best = Math.max(best, a.getProtection());
        }
        return best;
    }

    public static ItemStack bestWeapon(SimpleInventory inv) {
        ItemStack best = ItemStack.EMPTY;
        float bestDmg = 0;
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            float d = 0;
            if (s.getItem() instanceof SwordItem sw) d = sw.getAttackDamage() + 0.5f;
            else if (s.getItem() instanceof AxeItem ax) d = ax.getAttackDamage();
            if (d > bestDmg) {
                bestDmg = d;
                best = s;
            }
        }
        return best;
    }

    public static ItemStack bestToolFor(SimpleInventory inv, BlockState state) {
        ItemStack best = ItemStack.EMPTY;
        float bestSpeed = 1.0f;
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            if (s.isEmpty()) continue;
            float sp = s.getMiningSpeedMultiplier(state);
            if (sp > bestSpeed && (!state.isToolRequired() || s.isSuitableFor(state))) {
                bestSpeed = sp;
                best = s;
            }
        }
        return best;
    }

    public static boolean isGoodFood(ItemStack s) {
        Item i = s.getItem();
        return i.isFood() && i != Items.ROTTEN_FLESH && i != Items.SPIDER_EYE && i != Items.POISONOUS_POTATO
                && i != Items.PUFFERFISH && i != Items.CHORUS_FRUIT && i != Items.SUSPICIOUS_STEW;
    }

    public static int foodCount(SimpleInventory inv) {
        int n = 0;
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            if (isGoodFood(s)) n += s.getCount();
        }
        return n;
    }

    /** Auto-smelt jako u tvého modu: ingoty a maso jsou hned hotové. */
    public static ItemStack smelt(ItemStack s) {
        Item i = s.getItem();
        Item out = null;
        if (i == Items.RAW_IRON) out = Items.IRON_INGOT;
        else if (i == Items.RAW_GOLD) out = Items.GOLD_INGOT;
        else if (i == Items.RAW_COPPER) out = Items.COPPER_INGOT;
        else if (i == Items.BEEF) out = Items.COOKED_BEEF;
        else if (i == Items.PORKCHOP) out = Items.COOKED_PORKCHOP;
        else if (i == Items.CHICKEN) out = Items.COOKED_CHICKEN;
        else if (i == Items.MUTTON) out = Items.COOKED_MUTTON;
        else if (i == Items.RABBIT) out = Items.COOKED_RABBIT;
        else if (i == Items.COD) out = Items.COOKED_COD;
        else if (i == Items.SALMON) out = Items.COOKED_SALMON;
        else if (i == Items.POTATO) out = Items.BAKED_POTATO;
        return out == null ? s : new ItemStack(out, s.getCount());
    }
}
