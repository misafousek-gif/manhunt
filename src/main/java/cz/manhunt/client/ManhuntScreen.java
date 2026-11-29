package cz.manhunt.client;

import cz.manhunt.ManhuntDifficulty;
import cz.manhunt.ManhuntMod;
import cz.manhunt.PendingManhunt;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Menu Manhuntu: obtížnost, počet hunterů (1-6), výbava hunterů, start. */
public class ManhuntScreen extends Screen {
    private static final String[] ARMOR = {"Žádná", "Kožená", "Železná", "Diamantová"};
    private static final String[] SWORD = {"Žádný", "Dřevěný", "Kamenný", "Železný", "Diamantový"};

    private final Screen parent;
    private ManhuntDifficulty difficulty = ManhuntDifficulty.MEDIUM;
    private int hunters = 1;
    private int armor = 1;      // výchozí: kožená zbroj
    private int sword = 0;      // výchozí: bez meče
    private int strategy = 0;   // výchozí: rozhodne se sám
    private static final String[] STRATEGY = {"Rozhodne se sám", "Nejdřív vybavení", "Hned za tebou"};
    private static final int[] HEAD_START = {0, 10, 15, 30, 45, 60};
    private int headIdx = 3;    // výchozí: 30 s

    public ManhuntScreen(Screen parent) {
        super(Text.literal("Manhunt"));
        this.parent = parent;
    }

    private Text difficultyText() {
        return Text.literal("Obtížnost: ").append(Text.literal(difficulty.displayName).formatted(difficulty.color, Formatting.BOLD));
    }

    private Text huntersText() {
        return Text.literal("Hunteři: ").append(Text.literal(String.valueOf(hunters)).formatted(Formatting.RED, Formatting.BOLD));
    }

    private Text headText() {
        int s = HEAD_START[headIdx];
        return Text.literal("Náskok: ").append(Text.literal(s == 0 ? "Bez" : s + " s").formatted(Formatting.GOLD, Formatting.BOLD));
    }

    private Text armorText() {
        return Text.literal("Zbroj: ").append(Text.literal(ARMOR[armor]).formatted(Formatting.AQUA));
    }

    private Text swordText() {
        return Text.literal("Meč: ").append(Text.literal(SWORD[sword]).formatted(Formatting.AQUA));
    }

    private Text strategyText() {
        return Text.literal("Strategie: ").append(Text.literal(STRATEGY[strategy]).formatted(Formatting.LIGHT_PURPLE));
    }

    private int baseY() {
        return 45 + Math.max(0, (this.height - 240) / 4);
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int y = baseY();

        this.addDrawableChild(new ButtonWidget(cx - 100, y, 200, 20, difficultyText(), b -> {
            difficulty = difficulty.next();
            b.setMessage(difficultyText());
        }));

        this.addDrawableChild(new ButtonWidget(cx - 100, y + 49, 98, 20, huntersText(), b -> {
            hunters = hunters % 6 + 1;
            b.setMessage(huntersText());
        }));
        this.addDrawableChild(new ButtonWidget(cx + 2, y + 49, 98, 20, headText(), b -> {
            headIdx = (headIdx + 1) % HEAD_START.length;
            b.setMessage(headText());
        }));

        this.addDrawableChild(new ButtonWidget(cx - 100, y + 87, 98, 20, armorText(), b -> {
            armor = (armor + 1) % ARMOR.length;
            b.setMessage(armorText());
        }));
        this.addDrawableChild(new ButtonWidget(cx + 2, y + 87, 98, 20, swordText(), b -> {
            sword = (sword + 1) % SWORD.length;
            b.setMessage(swordText());
        }));
        this.addDrawableChild(new ButtonWidget(cx - 100, y + 111, 200, 20, strategyText(), b -> {
            strategy = (strategy + 1) % STRATEGY.length;
            b.setMessage(strategyText());
        }));

        this.addDrawableChild(new ButtonWidget(cx - 100, y + 141, 200, 20,
                Text.literal("Spustit Manhunt").formatted(Formatting.GREEN, Formatting.BOLD), b -> start()));
        this.addDrawableChild(new ButtonWidget(cx - 100, y + 165, 200, 20, Text.literal("Zpět"),
                b -> this.client.setScreen(parent)));
    }

    private void start() {
        String name = "Manhunt " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM HH-mm-ss"));
        PendingManhunt.set(difficulty, hunters, armor, sword, strategy, HEAD_START[headIdx], name);
        openCreateWorld(this.client, parent);
    }

    /**
     * Otevře vanilla obrazovku "Create New World" (survival je výchozí) a ManhuntClient ji
     * hned automaticky potvrdí. Volá se podle signatury, ne jména, aby to fungovalo
     * v dev prostředí i ve hře.
     */
    private static void openCreateWorld(MinecraftClient client, Screen parent) {
        try {
            for (Method m : CreateWorldScreen.class.getDeclaredMethods()) {
                int mod = m.getModifiers();
                if (!Modifier.isStatic(mod) || !Modifier.isPublic(mod)) continue;
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 1 && p[0] == Screen.class && CreateWorldScreen.class.isAssignableFrom(m.getReturnType())) {
                    client.setScreen((Screen) m.invoke(null, parent));
                    return;
                }
                if (p.length == 2 && p[0] == MinecraftClient.class && p[1] == Screen.class) {
                    m.invoke(null, client, parent);
                    return;
                }
            }
        } catch (ReflectiveOperationException e) {
            ManhuntMod.LOGGER.error("Nepodařilo se otevřít Create World", e);
        }
        client.setScreen(new SelectWorldScreen(parent));
    }

    @Override
    public void render(MatrixStack matrices, int mouseX, int mouseY, float delta) {
        this.renderBackground(matrices);
        int cx = this.width / 2;
        int y = baseY();
        drawCenteredText(matrices, this.textRenderer, Text.literal("MANHUNT").formatted(Formatting.RED, Formatting.BOLD), cx, y - 30, 0xFFFFFF);
        drawCenteredText(matrices, this.textRenderer, Text.literal("Zabij Ender Draka dřív, než tě hunteři dostanou!"), cx, y - 18, 0xAAAAAA);
        drawCenteredText(matrices, this.textRenderer, Text.literal(difficulty.description), cx, y + 26, 0xDDDDDD);
        drawCenteredText(matrices, this.textRenderer, Text.literal("Startovní výbava hunterů (pak si craftí sami):"), cx, y + 76, 0xAAAAAA);
        super.render(matrices, mouseX, mouseY, delta);
    }

    @Override
    public void close() {
        this.client.setScreen(parent);
    }
}
