package cz.manhunt;

/**
 * Most mezi menu (klient) a integrovaným serverem (singleplayer běží ve stejném JVM).
 * Nastavení se použije jen na svět se stejným jménem, který menu právě vytvořilo.
 */
public final class PendingManhunt {
    public static volatile ManhuntDifficulty difficulty;
    public static volatile int hunters;
    public static volatile int armorTier;   // 0 nic, 1 kůže, 2 železo, 3 diamant
    public static volatile int swordTier;   // 0 nic, 1 dřevo, 2 kámen, 3 železo, 4 diamant
    public static volatile boolean upgrades;
    public static volatile String levelName;
    public static volatile boolean autoCreate;

    private PendingManhunt() {}

    public static void set(ManhuntDifficulty d, int count, int armor, int sword, boolean upgrade, String name) {
        difficulty = d;
        hunters = count;
        armorTier = armor;
        swordTier = sword;
        upgrades = upgrade;
        levelName = name;
        autoCreate = true;
    }

    public static void clear() {
        difficulty = null;
        hunters = 0;
        armorTier = 0;
        swordTier = 0;
        upgrades = false;
        levelName = null;
        autoCreate = false;
    }
}
