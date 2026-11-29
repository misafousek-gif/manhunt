package cz.manhunt;

import net.minecraft.util.Formatting;
import net.minecraft.world.Difficulty;

/**
 * Obtížnosti Manhuntu. Rychlost je na všech stejná (chůze / sprint jako hráč),
 * obtížnost mění reakce, těžbu, stavění a jak dobře hunter hraje.
 * Náskok se vybírá zvlášť v menu.
 */
public enum ManhuntDifficulty {
    //        jméno       barva                svět               dmg  regen útočíOd(m) portálZáloha(s) staví  tuneluje těžba(x) rozhled(m)
    EASY    ("Easy",    Formatting.GREEN,    Difficulty.EASY,   1.0, 160,  16,        300,            false, false,   1.4,     20,
            "Nestaví mosty ani netuneluje, pomaleji těží."),
    MEDIUM  ("Medium",  Formatting.YELLOW,   Difficulty.NORMAL, 1.0, 120,  24,        180,            true,  true,    1.0,     24,
            "Staví mosty a pilíře, prokopává se."),
    HARD    ("Hard",    Formatting.GOLD,     Difficulty.HARD,   1.0, 80,   32,        120,            true,  true,    0.85,    28,
            "Kritické útoky, štít, rychlejší těžba."),
    EXTREME ("Extreme", Formatting.DARK_RED, Difficulty.HARD,   1.0, 60,   40,        90,             true,  true,    0.7,     32,
            "Nejlepší reakce, štít i MLG. Hodně štěstí.");

    public final String displayName;
    public final Formatting color;
    public final Difficulty worldDifficulty;
    public final double baseDamage;
    public final int regenTicks;
    public final double engageRange;
    public final int portalFallbackSec;
    public final boolean canBuild;
    public final boolean canTunnel;
    public final double mineTimeMul;
    public final int scanRadius;
    public final String description;

    ManhuntDifficulty(String displayName, Formatting color, Difficulty worldDifficulty, double baseDamage,
                      int regenTicks, double engageRange, int portalFallbackSec, boolean canBuild,
                      boolean canTunnel, double mineTimeMul, int scanRadius, String description) {
        this.displayName = displayName;
        this.color = color;
        this.worldDifficulty = worldDifficulty;
        this.baseDamage = baseDamage;
        this.regenTicks = regenTicks;
        this.engageRange = engageRange;
        this.portalFallbackSec = portalFallbackSec;
        this.canBuild = canBuild;
        this.canTunnel = canTunnel;
        this.mineTimeMul = mineTimeMul;
        this.scanRadius = scanRadius;
        this.description = description;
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
