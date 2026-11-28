package cz.manhunt;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.PersistentState;

import java.util.ArrayList;
import java.util.List;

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
    public boolean upgrades;
    public long gameTicks;
    public int headStartTicks;
    public final List<HunterRecord> hunters = new ArrayList<>();

    public static class HunterRecord {
        public int index;
        public int armorTier;   // 0 nic, 1 kůže, 2 železo, 3 diamant
        public int swordTier;   // 0 nic, 1 dřevo, 2 kámen, 3 železo, 4 diamant
        public int generation;
        public int respawnTicks;
        public int awayTicks;
        public int upgradeTicks;
        public boolean spawned;

        NbtCompound toNbt() {
            NbtCompound n = new NbtCompound();
            n.putInt("Index", index);
            n.putInt("Armor", armorTier);
            n.putInt("Sword", swordTier);
            n.putInt("Gen", generation);
            n.putInt("Respawn", respawnTicks);
            n.putInt("Away", awayTicks);
            n.putInt("Upgrade", upgradeTicks);
            n.putBoolean("Spawned", spawned);
            return n;
        }

        static HunterRecord fromNbt(NbtCompound n) {
            HunterRecord r = new HunterRecord();
            r.index = n.getInt("Index");
            r.armorTier = n.getInt("Armor");
            r.swordTier = n.getInt("Sword");
            r.generation = n.getInt("Gen");
            r.respawnTicks = n.getInt("Respawn");
            r.awayTicks = n.getInt("Away");
            r.upgradeTicks = n.getInt("Upgrade");
            r.spawned = n.getBoolean("Spawned");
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
        nbt.putBoolean("Upgrades", upgrades);
        nbt.putLong("GameTicks", gameTicks);
        nbt.putInt("HeadStart", headStartTicks);
        NbtList list = new NbtList();
        for (HunterRecord r : hunters) list.add(r.toNbt());
        nbt.put("Hunters", list);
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
        s.upgrades = nbt.getBoolean("Upgrades");
        s.gameTicks = nbt.getLong("GameTicks");
        s.headStartTicks = nbt.getInt("HeadStart");
        NbtList list = nbt.getList("Hunters", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < list.size(); i++) s.hunters.add(HunterRecord.fromNbt(list.getCompound(i)));
        return s;
    }

    public static ManhuntState get(MinecraftServer server) {
        return server.getOverworld().getPersistentStateManager()
                .getOrCreate(ManhuntState::fromNbt, ManhuntState::new, "manhunt");
    }
}
