package cz.manhunt;

import cz.manhunt.ManhuntState.HunterRecord;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.boss.dragon.EnderDragonEntity;
import net.minecraft.entity.boss.dragon.EnderDragonFight;
import net.minecraft.entity.boss.dragon.phase.PhaseType;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Celá logika hry: start, náskok, spawn a dohánění hunterů, výhra a prohra. */
public final class ManhuntGame {
    private static final Random RNG = new Random();

    public static final String[] ARMOR_NAMES = {"bez zbroje", "kožená zbroj", "železná zbroj", "diamantová zbroj"};
    public static final String[] SWORD_NAMES = {"bez meče", "dřevěný meč", "kamenný meč", "železný meč", "diamantový meč"};

    private ManhuntGame() {}

    // ------------------------------------------------------------------ start

    public static void onServerStarted(MinecraftServer server) {
        ManhuntState st = ManhuntState.get(server);
        String pendingName = PendingManhunt.levelName;
        if (!st.active && PendingManhunt.difficulty != null && pendingName != null
                && pendingName.equals(server.getSaveProperties().getLevelName())) {
            ManhuntDifficulty d = PendingManhunt.difficulty;
            int count = Math.max(1, Math.min(6, PendingManhunt.hunters));
            st.active = true;
            st.finished = false;
            st.won = false;
            st.announced = false;
            st.difficulty = d;
            st.chosenArmor = Math.max(0, Math.min(3, PendingManhunt.armorTier));
            st.chosenSword = Math.max(0, Math.min(4, PendingManhunt.swordTier));
            st.upgrades = PendingManhunt.upgrades;
            st.gameTicks = 0;
            st.headStartTicks = d.headStartSec * 20;
            st.hunters.clear();
            for (int i = 1; i <= count; i++) {
                HunterRecord r = new HunterRecord();
                r.index = i;
                resetGear(r, st);
                r.upgradeTicks = d.upgradeSec * 20;
                st.hunters.add(r);
            }
            st.markDirty();
            PendingManhunt.clear();
            ManhuntMod.LOGGER.info("Manhunt spuštěn: {} hunterů, obtížnost {}", count, d.displayName);
        }
        if (st.active && !st.finished) {
            server.setDifficulty(st.difficulty.worldDifficulty, true);
        }
    }

    /** Výbava, kterou sis vybral v menu (nic se nelosuje). */
    public static void resetGear(HunterRecord r, ManhuntState st) {
        r.armorTier = st.chosenArmor;
        r.swordTier = st.chosenSword;
    }

    private static boolean upgrade(HunterRecord r, ManhuntDifficulty d) {
        List<Integer> options = new ArrayList<>();
        if (r.armorTier < Math.max(d.maxArmor, 1)) options.add(0);
        if (r.swordTier < d.maxSword) options.add(1);
        if (options.isEmpty()) return false;
        if (options.get(RNG.nextInt(options.size())) == 0) r.armorTier++;
        else r.swordTier++;
        return true;
    }

    // ------------------------------------------------------------------ helpers

    /** Hráč, kterého hunteři loví (singleplayer = ty). */
    public static ServerPlayerEntity getRunner(MinecraftServer server) {
        if (server == null) return null;
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            if (!p.isSpectator() && !p.isCreative() && p.isAlive()) return p;
        }
        return null;
    }

    private static void broadcast(MinecraftServer server, Text text) {
        server.getPlayerManager().broadcast(text, false);
    }

    private static void title(ServerPlayerEntity p, Text title, Text subtitle, int stay) {
        p.networkHandler.sendPacket(new TitleFadeS2CPacket(10, stay, 20));
        p.networkHandler.sendPacket(new SubtitleS2CPacket(subtitle));
        p.networkHandler.sendPacket(new TitleS2CPacket(title));
    }

    private static void sound(ServerPlayerEntity p, SoundEvent s, float pitch) {
        p.playSound(s, SoundCategory.MASTER, 1.0f, pitch);
    }

    private static String gearText(HunterRecord r) {
        return ARMOR_NAMES[Math.min(r.armorTier, 3)] + ", " + SWORD_NAMES[Math.min(r.swordTier, 4)];
    }

    private static String time(long ticks) {
        long s = ticks / 20;
        return String.format("%d:%02d", s / 60, s % 60);
    }

    // ------------------------------------------------------------------ tick

    public static void tick(MinecraftServer server) {
        ManhuntState st = ManhuntState.get(server);
        if (!st.active) return;

        if (st.finished) {
            // po výhře uklidíme hunterů, kteří se mohli načíst se starými chunky
            if (st.won && server.getTicks() % 40 == 0) removeAllHunters(server);
            return;
        }

        ServerPlayerEntity runner = getRunner(server);
        if (runner == null) return;

        st.gameTicks++;
        ManhuntDifficulty d = st.difficulty;

        if (!st.announced && st.gameTicks >= 40) {
            st.announced = true;
            announce(server, st);
        }

        if (st.headStartTicks > 0) {
            st.headStartTicks--;
            if (st.headStartTicks % 20 == 0) {
                int s = st.headStartTicks / 20;
                if (s > 0) {
                    runner.sendMessage(Text.literal("Hunteři vyrazí za " + s + " s").formatted(Formatting.YELLOW), true);
                    if (s <= 5) {
                        title(runner, Text.literal(String.valueOf(s)).formatted(Formatting.RED, Formatting.BOLD), Text.empty(), 20);
                        sound(runner, SoundEvents.BLOCK_NOTE_BLOCK_HAT, 1.0f);
                    }
                } else {
                    for (HunterRecord r : st.hunters) spawnHunter(server, st, r, runner);
                    title(runner, Text.literal("HUNTEŘI VYRAZILI!").formatted(Formatting.RED, Formatting.BOLD),
                            Text.literal("Zabij Ender Draka dřív, než tě dostanou").formatted(Formatting.GRAY), 40);
                    sound(runner, SoundEvents.ENTITY_WITHER_SPAWN, 1.2f);
                }
            }
            st.markDirty();
            return;
        }

        if (dragonDefeated(server, st)) {
            victory(server, st);
            return;
        }

        if (st.gameTicks % 20 == 0) {
            manageHunters(server, st, runner, d);
            st.markDirty();
        }
    }

    private static void announce(MinecraftServer server, ManhuntState st) {
        ManhuntDifficulty d = st.difficulty;
        broadcast(server, Text.literal("==== MANHUNT ====").formatted(Formatting.RED, Formatting.BOLD));
        broadcast(server, Text.literal("Obtížnost: ").formatted(Formatting.GRAY)
                .append(Text.literal(d.displayName).formatted(d.color, Formatting.BOLD))
                .append(Text.literal("  |  Hunterů: " + st.hunters.size()).formatted(Formatting.GRAY)));
        broadcast(server, Text.literal("Výbava hunterů: ").formatted(Formatting.GRAY)
                .append(Text.literal(ARMOR_NAMES[st.chosenArmor] + ", " + SWORD_NAMES[st.chosenSword]).formatted(Formatting.WHITE))
                .append(Text.literal(st.upgrades ? "  (časem se vylepšuje)" : "").formatted(Formatting.GOLD)));
        broadcast(server, Text.literal("Cíl: zabij Ender Draka. Náskok: " + d.headStartSec + " s. Utíkej!")
                .formatted(Formatting.YELLOW));
    }

    private static void manageHunters(MinecraftServer server, ManhuntState st, ServerPlayerEntity runner, ManhuntDifficulty d) {
        // najdi všechny načtené huntery ve všech dimenzích
        Map<Integer, HunterEntity> live = new HashMap<>();
        for (ServerWorld w : server.getWorlds()) {
            for (HunterEntity h : w.getEntitiesByType(ManhuntMod.HUNTER, e -> true)) {
                if (!h.isAlive()) continue;
                HunterRecord r = st.find(h.getHunterIndex());
                if (r == null || r.respawnTicks > 0 || h.getGeneration() != r.generation || live.containsKey(r.index)) {
                    h.discard(); // stará / duplicitní kopie
                    continue;
                }
                live.put(r.index, h);
            }
        }

        double nearest = Double.MAX_VALUE;
        boolean otherDim = false;

        for (HunterRecord r : st.hunters) {
            if (r.respawnTicks > 0) {
                r.respawnTicks -= 20;
                if (r.respawnTicks <= 0) {
                    r.respawnTicks = 0;
                    spawnHunter(server, st, r, runner);
                    runner.sendMessage(Text.literal("Hunter " + r.index + " je zpátky ve hře! (" + gearText(r) + ")")
                            .formatted(Formatting.RED), false);
                }
                continue;
            }

            HunterEntity h = live.get(r.index);
            if (h == null) {
                if (!r.spawned) {
                    spawnHunter(server, st, r, runner);
                    continue;
                }
                // hunter je v nenačteném chunku -> "dorazí" za chvíli k tobě
                r.awayTicks += 20;
                if (r.awayTicks >= Math.max(5, d.catchUpDelaySec) * 20) relocate(server, st, r, null, runner);
            } else if (h.world != runner.world) {
                otherDim = true;
                r.awayTicks += 20;
                if (r.awayTicks >= d.dimensionFollowSec * 20) {
                    relocate(server, st, r, h, runner);
                    runner.sendMessage(Text.literal("Hunter " + r.index + " tě následoval do této dimenze!")
                            .formatted(Formatting.DARK_RED), false);
                }
            } else {
                double dist = h.distanceTo(runner);
                nearest = Math.min(nearest, dist);
                if (dist > d.catchUpDistance) {
                    r.awayTicks += 20;
                    if (r.awayTicks >= d.catchUpDelaySec * 20) relocate(server, st, r, h, runner);
                } else {
                    r.awayTicks = 0;
                }
            }

            // postupné "vylepšování" výbavy, jako by hunter těžil a craftil
            if (st.upgrades) r.upgradeTicks -= 20;
            if (st.upgrades && r.upgradeTicks <= 0) {
                r.upgradeTicks = d.upgradeSec * 20;
                if (upgrade(r, d)) {
                    HunterEntity cur = live.get(r.index);
                    if (cur != null && !cur.isRemoved()) cur.applyGear(r.armorTier, r.swordTier);
                    runner.sendMessage(Text.literal("Hunter " + r.index + " si vylepšil výbavu: " + gearText(r))
                            .formatted(Formatting.GOLD), false);
                }
            }
        }

        MutableText bar;
        if (nearest != Double.MAX_VALUE) {
            bar = Text.literal("Nejbližší hunter: " + (int) nearest + " m").formatted(nearest < 20 ? Formatting.RED : Formatting.YELLOW);
        } else if (otherDim) {
            bar = Text.literal("Hunteři jsou v jiné dimenzi... zatím").formatted(Formatting.GRAY);
        } else {
            bar = Text.literal("Hunteři tě hledají...").formatted(Formatting.GRAY);
        }
        runner.sendMessage(bar.append(Text.literal("  |  " + time(st.gameTicks)).formatted(Formatting.DARK_GRAY)), true);
    }

    private static void relocate(MinecraftServer server, ManhuntState st, HunterRecord r, HunterEntity old, ServerPlayerEntity runner) {
        if (old != null) old.discard();
        r.generation++;
        spawnHunter(server, st, r, runner);
    }

    public static void spawnHunter(MinecraftServer server, ManhuntState st, HunterRecord r, ServerPlayerEntity runner) {
        ServerWorld world = (ServerWorld) runner.world;
        ManhuntDifficulty d = st.difficulty;
        double minR = d == ManhuntDifficulty.EXTREME ? 14 : 20;
        double maxR = d == ManhuntDifficulty.EXTREME ? 22 : 32;
        BlockPos pos = findSpawnSpot(world, runner.getBlockPos(), minR, maxR);

        HunterEntity h = ManhuntMod.HUNTER.create(world);
        if (h == null) return;
        h.setup(r.index, r.generation, d);
        h.applyGear(r.armorTier, r.swordTier);
        h.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, RNG.nextFloat() * 360f, 0f);
        world.spawnEntity(h);
        world.spawnParticles(ParticleTypes.LARGE_SMOKE, h.getX(), h.getY() + 1, h.getZ(), 25, 0.3, 0.6, 0.3, 0.02);
        r.spawned = true;
        r.awayTicks = 0;
    }

    private static BlockPos findSpawnSpot(ServerWorld world, BlockPos center, double minR, double maxR) {
        for (int pass = 0; pass < 2; pass++) {
            double lo = pass == 0 ? minR : 3;
            double hi = pass == 0 ? maxR : 10;
            for (int attempt = 0; attempt < 40; attempt++) {
                double rr = lo + RNG.nextDouble() * (hi - lo);
                double a = RNG.nextDouble() * Math.PI * 2;
                int x = center.getX() + (int) Math.round(Math.cos(a) * rr);
                int z = center.getZ() + (int) Math.round(Math.sin(a) * rr);
                if (!world.isChunkLoaded(x >> 4, z >> 4)) continue;
                for (int dy = 8; dy >= -12; dy--) {
                    BlockPos p = new BlockPos(x, center.getY() + dy, z);
                    if (isSafeStand(world, p)) return p;
                }
            }
        }
        return center;
    }

    private static boolean isSafeStand(ServerWorld world, BlockPos p) {
        if (world.isOutOfHeightLimit(p) || world.isOutOfHeightLimit(p.up())) return false;
        BlockPos below = p.down();
        BlockState b = world.getBlockState(below);
        if (!b.isSideSolidFullSquare(world, below, Direction.UP) || b.isOf(Blocks.MAGMA_BLOCK)) return false;
        return isFree(world, p) && isFree(world, p.up());
    }

    private static boolean isFree(ServerWorld world, BlockPos p) {
        return world.getBlockState(p).getCollisionShape(world, p).isEmpty() && world.getFluidState(p).isEmpty();
    }

    private static void removeAllHunters(MinecraftServer server) {
        for (ServerWorld w : server.getWorlds()) {
            for (HunterEntity h : w.getEntitiesByType(ManhuntMod.HUNTER, e -> true)) h.discard();
        }
    }

    // ------------------------------------------------------------------ výhra / prohra

    private static boolean dragonDefeated(MinecraftServer server, ManhuntState st) {
        ServerWorld end = server.getWorld(World.END);
        if (end == null) return false;
        for (EnderDragonEntity dragon : end.getEntitiesByType(EntityType.ENDER_DRAGON, e -> true)) {
            if (dragon.isDead() || dragon.ticksSinceDeath > 0
                    || dragon.getPhaseManager().getCurrent().getType() == PhaseType.DYING) {
                return st.dragonSeen; // výhra jen když jsme draka předtím viděli živého
            }
            if (!st.dragonSeen) {
                st.dragonSeen = true;
                st.markDirty();
            }
        }
        // Pozor: dokud hráč nebyl v Endu, Minecraft hlásí "drak už byl zabit" = true.
        // Proto tuhle zálohu bereme vážně jen když drak opravdu existoval.
        if (!st.dragonSeen) return false;
        EnderDragonFight fight = end.getEnderDragonFight();
        return fight != null && fight.hasPreviouslyKilled();
    }

    private static void victory(MinecraftServer server, ManhuntState st) {
        st.finished = true;
        st.won = true;
        st.markDirty();
        removeAllHunters(server);
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            title(p, Text.literal("VICTORY!").formatted(Formatting.GOLD, Formatting.BOLD),
                    Text.literal("Zabil jsi Ender Draka za " + time(st.gameTicks)).formatted(Formatting.YELLOW), 140);
            sound(p, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f);
        }
        broadcast(server, Text.literal("VICTORY! Ender Drak je mrtvý a hunteři prohráli. Čas: " + time(st.gameTicks)
                + " (" + st.difficulty.displayName + ", " + st.hunters.size() + " hunterů)").formatted(Formatting.GOLD));
    }

    /** Volá se těsně před smrtí hráče. Vrací false = smrt zrušena (hráč se přepne do diváka). */
    public static boolean onPlayerAboutToDie(ServerPlayerEntity player, DamageSource source) {
        MinecraftServer server = player.getServer();
        if (server == null) return true;
        ManhuntState st = ManhuntState.get(server);
        if (!st.active || st.finished) return true;
        // Totem nesmíme blokovat - nech vanillu, ať ho použije
        if (player.getMainHandStack().isOf(Items.TOTEM_OF_UNDYING) || player.getOffHandStack().isOf(Items.TOTEM_OF_UNDYING)) {
            return true;
        }

        st.finished = true;
        st.won = false;
        st.markDirty();

        Entity attacker = source.getAttacker();
        Text subtitle = attacker instanceof HunterEntity hunter
                ? Text.literal("Zabil tě " + hunter.getName().getString() + " (" + time(st.gameTicks) + ")").formatted(Formatting.GRAY)
                : Text.literal("Zemřel jsi dřív, než jsi zabil draka").formatted(Formatting.GRAY);

        player.setHealth(player.getMaxHealth());
        player.extinguish();
        player.clearStatusEffects();
        player.changeGameMode(GameMode.SPECTATOR);

        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            title(p, Text.literal("PROHRÁL JSI").formatted(Formatting.DARK_RED, Formatting.BOLD), subtitle, 140);
            sound(p, SoundEvents.ENTITY_WITHER_DEATH, 0.8f);
        }
        broadcast(server, Text.literal("Hunteři vyhráli! ").formatted(Formatting.DARK_RED, Formatting.BOLD).append(subtitle));
        return false;
    }

    public static void onHunterDeath(ServerWorld world, HunterEntity hunter, DamageSource source) {
        MinecraftServer server = world.getServer();
        ManhuntState st = ManhuntState.get(server);
        if (!st.active || st.finished) return;
        HunterRecord r = st.find(hunter.getHunterIndex());
        if (r == null || r.generation != hunter.getGeneration()) return;

        ManhuntDifficulty d = st.difficulty;
        r.generation++;
        r.respawnTicks = d.respawnSec * 20;
        r.awayTicks = 0;
        resetGear(r, st); // po smrti se vrátí s výbavou, kterou sis vybral v menu
        st.markDirty();

        broadcast(server, Text.literal("Hunter " + r.index + " padl! Vrátí se za " + d.respawnSec + " s.")
                .formatted(Formatting.GREEN));
    }
}
