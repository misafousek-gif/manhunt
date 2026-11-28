package cz.manhunt;

import net.minecraft.util.Formatting;
import net.minecraft.world.Difficulty;

/**
 * Obtížnosti Manhuntu. Určují, jak rychlí a chytří hunteři jsou.
 * Výbavu hunterů si vybíráš zvlášť v menu.
 */
public enum ManhuntDifficulty {
    //        jméno       barva                svět               rychl. dmg  regen náskok respawn dohánění(m) zpoždění(s) dimenze(s) upgrade(s) staví  kope   kopání maxZbroj maxMeč
    EASY    ("Easy",    Formatting.GREEN,    Difficulty.EASY,   0.30, 1.0, 80,   60,    60,     160,        30,         60,        600,       false, false, 0.0,   2,       3,
            "Pomalí hunteři, nestaví ani nekopou.", "60 s náskok."),
    MEDIUM  ("Medium",  Formatting.YELLOW,   Difficulty.NORMAL, 0.33, 1.0, 60,   30,    40,     120,        20,         30,        420,       true,  true,  1.0,   2,       3,
            "Hunteři staví mosty, pilíře a kopou.", "30 s náskok."),
    HARD    ("Hard",    Formatting.GOLD,     Difficulty.HARD,   0.36, 1.5, 40,   20,    25,     90,         12,         15,        300,       true,  true,  1.6,   3,       4,
            "Rychlí, kritické útoky, rychle kopou.", "20 s náskok."),
    EXTREME ("Extreme", Formatting.DARK_RED, Difficulty.HARD,   0.40, 2.0, 20,   10,    12,     64,         6,          6,         180,       true,  true,  2.5,   3,       4,
            "Skoro tak rychlí jako sprint. Hodně štěstí.", "10 s náskok.");

    public final String displayName;
    public final Formatting color;
    public final Difficulty worldDifficulty;
    public final double speed;
    public final double baseDamage;
    public final int regenTicks;
    public final int headStartSec;
    public final int respawnSec;
    public final double catchUpDistance;
    public final int catchUpDelaySec;
    public final int dimensionFollowSec;
    public final int upgradeSec;
    public final boolean canBuild;
    public final boolean canBreak;
    public final double breakSpeed;
    public final int maxArmor;
    public final int maxSword;
    public final String line1;
    public final String line2;

    ManhuntDifficulty(String displayName, Formatting color, Difficulty worldDifficulty, double speed, double baseDamage,
                      int regenTicks, int headStartSec, int respawnSec, double catchUpDistance, int catchUpDelaySec,
                      int dimensionFollowSec, int upgradeSec, boolean canBuild, boolean canBreak, double breakSpeed,
                      int maxArmor, int maxSword, String line1, String line2) {
        this.displayName = displayName;
        this.color = color;
        this.worldDifficulty = worldDifficulty;
        this.speed = speed;
        this.baseDamage = baseDamage;
        this.regenTicks = regenTicks;
        this.headStartSec = headStartSec;
        this.respawnSec = respawnSec;
        this.catchUpDistance = catchUpDistance;
        this.catchUpDelaySec = catchUpDelaySec;
        this.dimensionFollowSec = dimensionFollowSec;
        this.upgradeSec = upgradeSec;
        this.canBuild = canBuild;
        this.canBreak = canBreak;
        this.breakSpeed = breakSpeed;
        this.maxArmor = maxArmor;
        this.maxSword = maxSword;
        this.line1 = line1;
        this.line2 = line2;
    }

    public ManhuntDifficulty next() {
        ManhuntDifficulty[] v = values();
        return v[(ordinal() + 1) % v.length];
    }

    public static ManhuntDifficulty byIndex(int i) {
        ManhuntDifficulty[] v = values();
        return v[Math.max(0, Math.min(v.length - 1, i))];
    }
}
