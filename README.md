# Manhunt AI – Fabric mod pro Minecraft 1.19.2

## Jak získat .jar (2 možnosti)

**A) Na svém PC**
1. Nainstaluj **Java 17** (Temurin / Adoptium JDK 17).
2. Rozbal zip, otevři ve složce příkazový řádek a spusť:
   - Windows: `gradlew.bat build`
   - Mac/Linux: `./gradlew build`
3. Hotový mod je v `build/libs/manhunt-ai-1.0.0.jar` (ne ten s `-sources`).

**B) Přes GitHub (bez instalace Javy)**
Nahraj složku do nového repozitáře na GitHubu → záložka **Actions** → workflow `build`
→ po doběhnutí stáhni artefakt `manhunt-ai`.

## Instalace
1. Fabric Loader pro 1.19.2 (fabricmc.net).
2. Do `.minecraft/mods` dej `manhunt-ai-1.0.0.jar` **a** Fabric API pro 1.19.2.

## Jak se hraje
- V hlavním menu je tlačítko **Manhunt** (nad Singleplayer).
- Vyber obtížnost (Easy / Medium / Hard / Extreme), počet hunterů (1–6) a jejich výbavu:
  zbroj (žádná / kožená / železná / diamantová) a meč (žádný / dřevěný / kamenný / železný / diamantový).
  Volitelně zapni „Vylepšování výbavy časem“. Pak **Spustit Manhunt**.
- Automaticky se vytvoří survival svět.
- Hunteři vždy znají tvou přesnou polohu (jako v Dream manhuntu s kompasem).
- Máš náskok, pak hunteři vyrazí. Zabiješ Ender Draka → **VICTORY!** (do portálu skákat nemusíš).
  Zemřeš první → **PROHRÁL JSI** a přepneš se do diváka.

## Co hunteři umí
Vypadají jako hráči, stopují tě kdekoliv, sprintují, dělají kritické skoky (Hard+), staví mosty
přes díry a lávu, staví pilíře nahoru, prokopávají se zdí i dolů, otevírají dveře, plavou,
následují tě do Netheru i do Endu a když utečeš daleko, doženou tě. Když huntera zabiješ,
po chvíli se vrátí s výbavou, kterou jsi vybral. Se zapnutým vylepšováním si výbavu časem zlepšují.
Zbroj z nich nepadá.

| | Easy | Medium | Hard | Extreme |
|---|---|---|---|---|
| Náskok | 60 s | 30 s | 20 s | 10 s |
| Staví / kope | ne | ano | ano, rychle | ano, velmi rychle |
| Respawn huntera | 60 s | 40 s | 25 s | 12 s |

Funguje pro singleplayer. Hodnoty obtížností jdou upravit v `ManhuntDifficulty.java`.
