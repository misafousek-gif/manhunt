package cz.manhunt;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.PersistentState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Stav hry uložený přímo ve světě, takže Manhunt pokračuje i po znovunačtení. */
public class ManhuntState extends PersistentState {
    public boolean active;
    public boolean finished;
    public boolean won;
    public boolean announced;
    public boolean dragonSeen;
    public ManhuntDifficulty difficulty = ManhuntDifficulty.MEDIUM;
    public int chosenArmor;
    public int chosenSword;
    public int strategy;
    public long gameTicks;
    public int headStartTicks;
    public int headStartChoice = 30;
    public boolean waiting;
    public boolean initialSpawned;
    public long startPos;
    public final List<HunterRecord> hunters = new ArrayList<>();
    /** dimenze -> místo, kde hráč tuto dimenzi naposledy opustil (portál) */
    public final Map<String, Long> portals = new HashMap<>();
    /** dimenze -> místo, kde se hráč v této dimenzi naposledy objevil */
    public final Map<String, Long> arrivals = new HashMap<>();

    public static class HunterRecord {
        public int index;
        public int generation;
        public int respawnTicks;
        public int awayTicks;
        public int missingTicks;
        public boolean spawned;
        public boolean starterGiven;
        public boolean hasBed;
        public long bedPos;
        public long lastPos;
        public String lastDim = "";
        public boolean hasDeath;
        public long deathPos;
        public String deathDim = "";
        public boolean rush;

        NbtCompound toNbt() {
            NbtCompound n = new NbtCompound();
            n.putInt("Index", index);
            n.putInt("Gen", generation);
            n.putInt("Respawn", respawnTicks);
            n.putInt("Away", awayTicks);
            n.putInt("Missing", missingTicks);
            n.putBoolean("Spawned", spawned);
            n.putBoolean("Starter", starterGiven);
            n.putBoolean("HasBed", hasBed);
            n.putLong("BedPos", bedPos);
            n.putLong("LastPos", lastPos);
            n.putString("LastDim", lastDim);
            n.putBoolean("HasDeath", hasDeath);
            n.putLong("DeathPos", deathPos);
            n.putString("DeathDim", deathDim);
            n.putBoolean("Rush", rush);
            return n;
        }

        static HunterRecord fromNbt(NbtCompound n) {
            HunterRecord r = new HunterRecord();
            r.index = n.getInt("Index");
            r.generation = n.getInt("Gen");
            r.respawnTicks = n.getInt("Respawn");
            r.awayTicks = n.getInt("Away");
            r.missingTicks = n.getInt("Missing");
            r.spawned = n.getBoolean("Spawned");
            r.starterGiven = n.getBoolean("Starter");
            r.hasBed = n.getBoolean("HasBed");
            r.bedPos = n.getLong("BedPos");
            r.lastPos = n.getLong("LastPos");
            r.lastDim = n.getString("LastDim");
            r.hasDeath = n.getBoolean("HasDeath");
            r.deathPos = n.getLong("DeathPos");
            r.deathDim = n.getString("DeathDim");
            r.rush = n.getBoolean("Rush");
            return r;
        }
    }

    public HunterRecord find(int index) {
        for (HunterRecord r : hunters) if (r.index == index) return r;
        return null;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        nbt.putBoolean("Active", active);
        nbt.putBoolean("Finished", finished);
        nbt.putBoolean("Won", won);
        nbt.putBoolean("Announced", announced);
        nbt.putBoolean("DragonSeen", dragonSeen);
        nbt.putInt("Difficulty", difficulty.ordinal());
        nbt.putInt("ChosenArmor", chosenArmor);
        nbt.putInt("ChosenSword", chosenSword);
        nbt.putInt("Strategy", strategy);
        nbt.putLong("GameTicks", gameTicks);
        nbt.putInt("HeadStart", headStartTicks);
        nbt.putInt("HeadStartChoice", headStartChoice);
        nbt.putBoolean("Waiting", waiting);
        nbt.putBoolean("InitialSpawned", initialSpawned);
        nbt.putLong("StartPos", startPos);
        NbtList list = new NbtList();
        for (HunterRecord r : hunters) list.add(r.toNbt());
        nbt.put("Hunters", list);
        NbtCompound p = new NbtCompound();
        portals.forEach(p::putLong);
        nbt.put("Portals", p);
        NbtCompound a = new NbtCompound();
        arrivals.forEach(a::putLong);
        nbt.put("Arrivals", a);
        return nbt;
    }

    public static ManhuntState fromNbt(NbtCompound nbt) {
        ManhuntState s = new ManhuntState();
        s.active = nbt.getBoolean("Active");
        s.finished = nbt.getBoolean("Finished");
        s.won = nbt.getBoolean("Won");
        s.announced = nbt.getBoolean("Announced");
        s.dragonSeen = nbt.getBoolean("DragonSeen");
        s.difficulty = ManhuntDifficulty.byIndex(nbt.getInt("Difficulty"));
        s.chosenArmor = nbt.getInt("ChosenArmor");
        s.chosenSword = nbt.getInt("ChosenSword");
        s.strategy = nbt.getInt("Strategy");
        s.gameTicks = nbt.getLong("GameTicks");
        s.headStartTicks = nbt.getInt("HeadStart");
        s.headStartChoice = nbt.contains("HeadStartChoice") ? nbt.getInt("HeadStartChoice") : 30;
        s.waiting = nbt.getBoolean("Waiting");
        s.initialSpawned = nbt.getBoolean("InitialSpawned");
        s.startPos = nbt.getLong("StartPos");
        NbtList list = nbt.getList("Hunters", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < list.size(); i++) s.hunters.add(HunterRecord.fromNbt(list.getCompound(i)));
        NbtCompound p = nbt.getCompound("Portals");
        for (String k : p.getKeys()) s.portals.put(k, p.getLong(k));
        NbtCompound a = nbt.getCompound("Arrivals");
        for (String k : a.getKeys()) s.arrivals.put(k, a.getLong(k));
        return s;
    }

    public static ManhuntState get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager()
                .getOrCreate(ManhuntState::fromNbt, ManhuntState::new, "manhunt");
    }
}
