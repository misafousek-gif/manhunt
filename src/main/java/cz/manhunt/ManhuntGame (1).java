package cz.manhunt;

import cz.manhunt.ManhuntState.HunterRecord;
import net.minecraft.block.BedBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.boss.dragon.EnderDragonEntity;
import net.minecraft.entity.boss.dragon.EnderDragonFight;
import net.minecraft.entity.boss.dragon.phase.PhaseType;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.registry.Registry;
import net.minecraft.util.registry.RegistryKey;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Logika hry: start, náskok, respawny na posteli/spawnu, portály, výhra a prohra. */
public final class ManhuntGame {
    private static final Random RNG = new Random();

    /** Udržuje chunky kolem hunterů načtené, aby hráli, i když jsou od tebe daleko. */
    private static final ChunkTicketType<ChunkPos> HUNTER_TICKET =
            ChunkTicketType.create("manhunt_hunter", Comparator.comparingLong(ChunkPos::toLong), 60);

    public static final String[] ARMOR_NAMES = {"bez zbroje", "kožená zbroj", "železná zbroj", "diamantová zbroj"};
    public static final String[] SWORD_NAMES = {"bez meče", "dřevěný meč", "kamenný meč", "železný meč", "diamantový meč"};

    // sledování hráče kvůli portálům (není potřeba ukládat)
    private static String lastRunnerDim;
    private static long lastRunnerPos;

    private ManhuntGame() {}

    // ------------------------------------------------------------------ start

    public static void onServerStarted(MinecraftServer server) {
        lastRunnerDim = null;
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
            st.strategy = Math.max(0, Math.min(2, PendingManhunt.strategy));
            st.gameTicks = 0;
            st.headStartChoice = Math.max(0, Math.min(60, PendingManhunt.headStart));
            st.headStartTicks = st.headStartChoice * 20;
            st.waiting = false;
            st.initialSpawned = false;
            st.hunters.clear();
            for (int i = 1; i <= count; i++) {
                HunterRecord r = new HunterRecord();
                r.index = i;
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

    // ------------------------------------------------------------------ helpers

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

    /** Zpráva do chatu typu "Hunter 2 si vyrobil: Železný meč". */
    public static void hunterSay(HunterEntity h, Text action) {
        if (h.getServer() == null) return;
        broadcast(h.getServer(), Text.literal("Hunter " + h.getHunterIndex() + " ").formatted(Formatting.RED)
                .append(action.copy().formatted(Formatting.GRAY)));
    }

    private static void title(ServerPlayerEntity p, Text title, Text subtitle, int stay) {
        p.networkHandler.sendPacket(new TitleFadeS2CPacket(10, stay, 20));
        p.networkHandler.sendPacket(new SubtitleS2CPacket(subtitle));
        p.networkHandler.sendPacket(new TitleS2CPacket(title));
    }

    private static void sound(ServerPlayerEntity p, SoundEvent s, float pitch) {
        p.playSound(s, SoundCategory.MASTER, 1.0f, pitch);
    }

    private static String time(long ticks) {
        long s = ticks / 20;
        return String.format("%d:%02d", s / 60, s % 60);
    }

    private static String dimId(World w) {
        return w.getRegistryKey().getValue().toString();
    }

    private static ServerWorld worldById(MinecraftServer server, String id) {
        if (id == null || id.isEmpty()) return null;
        return server.getWorld(RegistryKey.of(Registry.WORLD_KEY, new Identifier(id)));
    }

    /** Kde hráč opustil danou dimenzi (portál), nebo null. */
    public static BlockPos portalFor(MinecraftServer server, RegistryKey<World> key) {
        ManhuntState st = ManhuntState.get(server);
        Long p = st.portals.get(key.getValue().toString());
        return p == null ? null : BlockPos.fromLong(p);
    }

    // ------------------------------------------------------------------ tick

    public static void tick(MinecraftServer server) {
        ManhuntState st = ManhuntState.get(server);
        if (!st.active) return;

        if (st.finished) {
            if (st.won && server.getTicks() % 40 == 0) removeAllHunters(server);
            return;
        }

        ServerPlayerEntity runner = getRunner(server);
        if (runner == null) return;

        trackPortals(st, runner);
        st.gameTicks++;
        ManhuntDifficulty d = st.difficulty;

        if (!st.announced && st.gameTicks >= 40) {
            st.announced = true;
            announce(server, st);
        }

        // bez náskoku: hunteři se objeví kolem hráče a krčí se dokola, dokud se hráč nepohne nebo je nebouchne
        if (st.headStartChoice == 0 && !st.initialSpawned) {
            if (st.gameTicks < 40) return;
            st.initialSpawned = true;
            st.waiting = true;
            st.startPos = runner.getBlockPos().asLong();
            for (HunterRecord r : st.hunters) spawnCircling(server, st, r, runner);
            title(runner, Text.literal("POZOR!").formatted(Formatting.RED, Formatting.BOLD),
                    Text.literal("Jakmile se pohneš, začne hon").formatted(Formatting.GRAY), 50);
            st.markDirty();
            return;
        }
        if (st.waiting) {
            BlockPos sp = BlockPos.fromLong(st.startPos);
            double dx = runner.getX() - (sp.getX() + 0.5), dz = runner.getZ() - (sp.getZ() + 0.5);
            if (dx * dx + dz * dz > 4.0 || runner.world != server.getOverworld()) {
                releaseWaiting(server);
            } else {
                if (st.gameTicks % 20 == 0) {
                    runner.sendMessage(Text.literal("Hunteři čekají... pohni se a hon začne").formatted(Formatting.YELLOW), true);
                }
                return;
            }
        }

        if (st.headStartTicks > 0) {
            st.headStartTicks--;
            if (st.headStartTicks % 20 == 0) {
                int s = st.headStartTicks / 20;
                if (s > 0) {
                    runner.sendMessage(Text.literal("Hunteři vyrazí ze spawnu za " + s + " s").formatted(Formatting.YELLOW), true);
                    if (s <= 5) {
                        title(runner, Text.literal(String.valueOf(s)).formatted(Formatting.RED, Formatting.BOLD), Text.empty(), 20);
                        sound(runner, SoundEvents.BLOCK_NOTE_BLOCK_HAT, 1.0f);
                    }
                } else {
                    for (HunterRecord r : st.hunters) spawnHunter(server, st, r);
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

    private static void trackPortals(ManhuntState st, ServerPlayerEntity runner) {
        String dim = dimId(runner.world);
        if (lastRunnerDim != null && !lastRunnerDim.equals(dim)) {
            st.portals.put(lastRunnerDim, lastRunnerPos);
            st.arrivals.put(dim, runner.getBlockPos().asLong());
            st.markDirty();
        }
        lastRunnerDim = dim;
        lastRunnerPos = runner.getBlockPos().asLong();
    }

    private static void announce(MinecraftServer server, ManhuntState st) {
        ManhuntDifficulty d = st.difficulty;
        broadcast(server, Text.literal("==== MANHUNT ====").formatted(Formatting.RED, Formatting.BOLD));
        broadcast(server, Text.literal("Obtížnost: ").formatted(Formatting.GRAY)
                .append(Text.literal(d.displayName).formatted(d.color, Formatting.BOLD))
                .append(Text.literal("  |  Hunterů: " + st.hunters.size()).formatted(Formatting.GRAY)));
        broadcast(server, Text.literal("Startovní výbava hunterů: ").formatted(Formatting.GRAY)
                .append(Text.literal(ARMOR_NAMES[st.chosenArmor] + ", " + SWORD_NAMES[st.chosenSword]).formatted(Formatting.WHITE)));
        if (st.headStartChoice > 0) {
            broadcast(server, Text.literal("Hunteři začínají na spawnu a jdou po tobě. Náskok: "
                    + st.headStartChoice + " s. Utíkej!").formatted(Formatting.YELLOW));
        } else {
            broadcast(server, Text.literal("Bez náskoku! Hunteři jsou kolem tebe. Až se pohneš nebo někoho bouchneš, začne hon.")
                    .formatted(Formatting.YELLOW));
        }
    }

    private static void manageHunters(MinecraftServer server, ManhuntState st, ServerPlayerEntity runner, ManhuntDifficulty d) {
        Map<Integer, HunterEntity> live = new HashMap<>();
        for (ServerWorld w : server.getWorlds()) {
            for (HunterEntity h : w.getEntitiesByType(ManhuntMod.HUNTER, e -> true)) {
                if (!h.isAlive()) continue;
                HunterRecord r = st.find(h.getHunterIndex());
                if (r == null || r.respawnTicks > 0 || h.getGeneration() != r.generation || live.containsKey(r.index)) {
                    h.discard();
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
                    spawnHunter(server, st, r);
                }
                continue;
            }

            HunterEntity h = live.get(r.index);
            if (h == null) {
                if (!r.spawned) {
                    spawnHunter(server, st, r);
                    continue;
                }
                // hunter je v nenačteném chunku (např. po načtení světa) -> načti ho
                ServerWorld w = worldById(server, r.lastDim);
                if (w != null) {
                    w.getChunkManager().addTicket(HUNTER_TICKET, new ChunkPos(BlockPos.fromLong(r.lastPos)), 3,
                            new ChunkPos(BlockPos.fromLong(r.lastPos)));
                }
                r.missingTicks += 20;
                if (r.missingTicks > 300) { // ztratil se -> respawn
                    r.missingTicks = 0;
                    r.generation++;
                    spawnHunter(server, st, r);
                }
                continue;
            }
            r.missingTicks = 0;
            r.lastPos = h.getBlockPos().asLong();
            r.lastDim = dimId(h.world);
            ((ServerWorld) h.world).getChunkManager().addTicket(HUNTER_TICKET, new ChunkPos(h.getBlockPos()), 3,
                    new ChunkPos(h.getBlockPos()));

            if (h.world != runner.world) {
                otherDim = true;
                r.awayTicks += 20;
                // záloha, kdyby se k portálu nedostal
                if (r.awayTicks >= d.portalFallbackSec * 20) {
                    transferToRunnerDim(server, st, r, h, runner);
                    r.awayTicks = 0;
                }
            } else {
                r.awayTicks = 0;
                nearest = Math.min(nearest, h.distanceTo(runner));
            }

            // zničená postel?
            if (r.hasBed && st.gameTicks % 100 == 0) {
                ServerWorld ow = server.getOverworld();
                BlockPos bed = BlockPos.fromLong(r.bedPos);
                if (ow.isChunkLoaded(bed.getX() >> 4, bed.getZ() >> 4) && !(ow.getBlockState(bed).getBlock() instanceof BedBlock)) {
                    r.hasBed = false;
                    h.setHasBed(false);
                    broadcast(server, Text.literal("Postel huntera " + r.index + " byla zničena! Bude se respawnovat na spawnu.")
                            .formatted(Formatting.GREEN));
                }
            }
        }

        // hráč nevidí, jak daleko hunteři jsou ani kde jsou, jen čas hry
        MutableText bar = Text.literal("Manhunt  |  " + time(st.gameTicks)).formatted(Formatting.DARK_GRAY);
        runner.sendMessage(bar, true);
    }

    /** Respawn: na posteli (pokud existuje), jinak na spawnu světa. */
    public static void spawnHunter(MinecraftServer server, ManhuntState st, HunterRecord r) {
        ServerWorld world = server.getOverworld();
        BlockPos center = world.getSpawnPos();
        boolean atBed = false;
        if (r.hasBed) {
            BlockPos bed = BlockPos.fromLong(r.bedPos);
            if (world.getBlockState(bed).getBlock() instanceof BedBlock) {
                center = bed;
                atBed = true;
            } else {
                r.hasBed = false;
            }
        }
        BlockPos pos = findSpawnSpot(world, center, atBed ? 1 : 0, atBed ? 3 : 6);

        HunterEntity h = ManhuntMod.HUNTER.create(world);
        if (h == null) return;
        h.setup(r.index, r.generation, st.difficulty);
        h.setHasBed(r.hasBed);
        if (!r.starterGiven) {
            h.giveStarterGear(st.chosenArmor, st.chosenSword);
            r.starterGiven = true;
        }
        h.setRush(decideRush(st, r, false));
        r.hasDeath = false;
        h.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, RNG.nextFloat() * 360f, 0f);
        world.spawnEntity(h);
        world.spawnParticles(ParticleTypes.CLOUD, h.getX(), h.getY() + 1, h.getZ(), 15, 0.3, 0.6, 0.3, 0.02);
        r.spawned = true;
        r.awayTicks = 0;
        r.lastPos = pos.asLong();
        r.lastDim = dimId(world);
    }

    /**
     * Rozhodnutí, jestli jde hunter hned po hráči (rush), nebo nejdřív sbírá věci.
     * Tým se snaží rozdělit role: když už ostatní jdou po hráči, tenhle spíš sbírá pro všechny a naopak.
     */
    private static boolean decideRush(ManhuntState st, HunterRecord r, boolean close) {
        boolean rush;
        if (st.strategy == 1) rush = false;
        else if (st.strategy == 2) rush = true;
        else {
            double chance = close ? 0.75 : switch (st.difficulty) {
                case EASY -> 0.2;
                case MEDIUM -> 0.35;
                case HARD -> 0.45;
                case EXTREME -> 0.55;
            };
            int others = 0, othersRush = 0;
            for (HunterRecord o : st.hunters) {
                if (o == r || !o.spawned) continue;
                others++;
                if (o.rush) othersRush++;
            }
            if (others > 0 && othersRush == others) chance = close ? 0.45 : 0.3;
            else if (others > 0 && othersRush == 0) chance = 0.8;
            rush = RNG.nextDouble() < chance;
        }
        r.rush = rush;
        return rush;
    }

    /** Start bez náskoku: hunter se objeví u hráče a krčí se kolem něj. */
    private static void spawnCircling(MinecraftServer server, ManhuntState st, HunterRecord r, ServerPlayerEntity runner) {
        ServerWorld world = (ServerWorld) runner.world;
        BlockPos pos = findSpawnSpot(world, runner.getBlockPos(), 3.5, 5.5);
        HunterEntity h = ManhuntMod.HUNTER.create(world);
        if (h == null) return;
        h.setup(r.index, r.generation, st.difficulty);
        h.setHasBed(false);
        if (!r.starterGiven) {
            h.giveStarterGear(st.chosenArmor, st.chosenSword);
            r.starterGiven = true;
        }
        h.setRush(false);
        r.rush = false;
        float angle = (float) Math.atan2(pos.getZ() + 0.5 - runner.getZ(), pos.getX() + 0.5 - runner.getX());
        h.refreshPositionAndAngles(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, RNG.nextFloat() * 360f, 0f);
        h.startCircling(angle);
        world.spawnEntity(h);
        world.spawnParticles(ParticleTypes.CLOUD, h.getX(), h.getY() + 1, h.getZ(), 15, 0.3, 0.6, 0.3, 0.02);
        r.spawned = true;
        r.awayTicks = 0;
        r.hasDeath = false;
        r.lastPos = pos.asLong();
        r.lastDim = dimId(world);
    }

    /** Hráč se pohnul nebo bouchl huntera: hon začíná a každý hunter se rozhodne, co udělá. */
    public static void releaseWaiting(MinecraftServer server) {
        ManhuntState st = ManhuntState.get(server);
        if (!st.waiting) return;
        st.waiting = false;
        for (HunterRecord r : st.hunters) r.rush = false;
        for (ServerWorld w : server.getWorlds()) {
            for (HunterEntity h : w.getEntitiesByType(ManhuntMod.HUNTER, e -> e.isAlive() && e.isCircling())) {
                HunterRecord r = st.find(h.getHunterIndex());
                boolean rush = r != null ? decideRush(st, r, true) : true;
                h.release(rush);
            }
        }
        ServerPlayerEntity runner = getRunner(server);
        if (runner != null) {
            title(runner, Text.literal("HON ZAČAL!").formatted(Formatting.RED, Formatting.BOLD),
                    Text.literal("Zabij Ender Draka dřív, než tě dostanou").formatted(Formatting.GRAY), 40);
            sound(runner, SoundEvents.ENTITY_WITHER_SPAWN, 1.2f);
        }
        st.markDirty();
    }

    /** Záloha: hunter se nedostal přes portál, tak ho přesuneme k místu, kde se hráč objevil. */
    private static void transferToRunnerDim(MinecraftServer server, ManhuntState st, HunterRecord r, HunterEntity old, ServerPlayerEntity runner) {
        ServerWorld dest = (ServerWorld) runner.world;
        Long arrival = st.arrivals.get(dimId(dest));
        BlockPos near = arrival != null ? BlockPos.fromLong(arrival) : runner.getBlockPos();
        HunterEntity n = ManhuntMod.HUNTER.create(dest);
        if (n == null) return;
        n.copyFrom(old); // přenese i inventář
        n.setUuid(UUID.randomUUID());
        BlockPos p = findSpawnSpot(dest, near, 2, 8);
        n.refreshPositionAndAngles(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, RNG.nextFloat() * 360f, 0f);
        old.discard();
        dest.spawnEntity(n);
        broadcast(server, Text.literal("Hunter " + r.index + " prošel portálem za tebou!").formatted(Formatting.DARK_RED));
    }

    private static BlockPos findSpawnSpot(ServerWorld world, BlockPos center, double minR, double maxR) {
        for (int pass = 0; pass < 2; pass++) {
            double lo = pass == 0 ? minR : 0;
            double hi = pass == 0 ? maxR : 12;
            for (int attempt = 0; attempt < 40; attempt++) {
                double rr = lo + RNG.nextDouble() * (hi - lo);
                double a = RNG.nextDouble() * Math.PI * 2;
                int x = center.getX() + (int) Math.round(Math.cos(a) * rr);
                int z = center.getZ() + (int) Math.round(Math.sin(a) * rr);
                for (int dy = 8; dy >= -12; dy--) {
                    BlockPos p = new BlockPos(x, center.getY() + dy, z);
                    if (isSafeStand(world, p)) return p;
                }
            }
        }
        return center.up();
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

    // ------------------------------------------------------------------ události od hunterů

    public static void onHunterBedPlaced(ServerWorld world, HunterEntity hunter, BlockPos pos) {
        ManhuntState st = ManhuntState.get(world.getServer());
        HunterRecord r = st.find(hunter.getHunterIndex());
        if (r == null || r.generation != hunter.getGeneration()) return;
        r.hasBed = true;
        r.bedPos = pos.asLong();
        st.markDirty();
    }

    public static void onHunterDeath(ServerWorld world, HunterEntity hunter, DamageSource source) {
        MinecraftServer server = world.getServer();
        ManhuntState st = ManhuntState.get(server);
        if (!st.active || st.finished) return;
        HunterRecord r = st.find(hunter.getHunterIndex());
        if (r == null || r.generation != hunter.getGeneration()) return;

        r.generation++;
        r.respawnTicks = 20; // respawn hned (1 s)
        r.awayTicks = 0;
        r.hasDeath = true;
        r.deathPos = hunter.getBlockPos().asLong();
        r.deathDim = dimId(world);
        st.markDirty();

        broadcast(server, Text.literal("Hunter " + r.index + " padl!").formatted(Formatting.GREEN));
    }

    // ------------------------------------------------------------------ výhra / prohra

    private static boolean dragonDefeated(MinecraftServer server, ManhuntState st) {
        ServerWorld end = server.getWorld(World.END);
        if (end == null) return false;
        for (EnderDragonEntity dragon : end.getEntitiesByType(EntityType.ENDER_DRAGON, e -> true)) {
            if (dragon.isDead() || dragon.ticksSinceDeath > 0
                    || dragon.getPhaseManager().getCurrent().getType() == PhaseType.DYING) {
                return st.dragonSeen;
            }
            if (!st.dragonSeen) {
                st.dragonSeen = true;
                st.markDirty();
            }
        }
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

    public static boolean onPlayerAboutToDie(ServerPlayerEntity player, DamageSource source) {
        MinecraftServer server = player.getServer();
        if (server == null) return true;
        ManhuntState st = ManhuntState.get(server);
        if (!st.active || st.finished) return true;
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
}
