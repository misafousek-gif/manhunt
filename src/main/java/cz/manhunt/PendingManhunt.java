package cz.manhunt;

/**
 * Most mezi menu (klient) a integrovaným serverem (singleplayer běží ve stejném JVM).
 * Nastavení se použije jen na svět se stejným jménem, který menu právě vytvořilo.
 */
public final class PendingManhunt {
    public static volatile ManhuntDifficulty difficulty;
    public static volatile int hunters;
    public static volatile int armorTier;   // startovní zbroj: 0 nic, 1 kůže, 2 železo, 3 diamant
    public static volatile int swordTier;   // startovní meč: 0 nic, 1 dřevo, 2 kámen, 3 železo, 4 diamant
    public static volatile int strategy;
    public static volatile int headStart = 30; // náskok v sekundách, 0 = bez náskoku (krčí se kolem tebe)    // 0 rozhodne se sám, 1 nejdřív vybavení, 2 hned za tebou
    public static volatile String levelName;
    public static volatile boolean autoCreate;

    private PendingManhunt() {}

    public static void set(ManhuntDifficulty d, int count, int armor, int sword, int strat, int head, String name) {
        headStart = head;
        strategy = strat;
        difficulty = d;
        hunters = count;
        armorTier = armor;
        swordTier = sword;
        levelName = name;
        autoCreate = true;
    }

    public static void clear() {
        difficulty = null;
        hunters = 0;
        armorTier = 0;
        swordTier = 0;
        strategy = 0;
        headStart = 30;
        levelName = null;
        autoCreate = false;
    }
}
