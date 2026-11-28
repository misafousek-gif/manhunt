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
    private boolean upgrades = false;
    private ButtonWidget huntersButton;

    public ManhuntScreen(Screen parent) {
        super(Text.literal("Manhunt"));
        this.parent = parent;
    }

    private Text difficultyText() {
        return Text.literal("Obtížnost: ").append(Text.literal(difficulty.displayName).formatted(difficulty.color, Formatting.BOLD));
    }

    private Text huntersText() {
        return Text.literal("Počet hunterů: ").append(Text.literal(String.valueOf(hunters)).formatted(Formatting.RED, Formatting.BOLD));
    }

    private Text armorText() {
        return Text.literal("Zbroj: ").append(Text.literal(ARMOR[armor]).formatted(Formatting.AQUA));
    }

    private Text swordText() {
        return Text.literal("Meč: ").append(Text.literal(SWORD[sword]).formatted(Formatting.AQUA));
    }

    private Text upgradesText() {
        return Text.literal("Vylepšování výbavy časem: ").append(upgrades
                ? Text.literal("ZAP").formatted(Formatting.GREEN)
                : Text.literal("VYP").formatted(Formatting.GRAY));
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

        this.addDrawableChild(new ButtonWidget(cx - 100, y + 49, 20, 20, Text.literal("-"), b -> changeHunters(-1)));
        huntersButton = this.addDrawableChild(new ButtonWidget(cx - 78, y + 49, 156, 20, huntersText(), b -> {
            hunters = hunters % 6 + 1;
            b.setMessage(huntersText());
        }));
        this.addDrawableChild(new ButtonWidget(cx + 80, y + 49, 20, 20, Text.literal("+"), b -> changeHunters(1)));

        this.addDrawableChild(new ButtonWidget(cx - 100, y + 73, 98, 20, armorText(), b -> {
            armor = (armor + 1) % ARMOR.length;
            b.setMessage(armorText());
        }));
        this.addDrawableChild(new ButtonWidget(cx + 2, y + 73, 98, 20, swordText(), b -> {
            sword = (sword + 1) % SWORD.length;
            b.setMessage(swordText());
        }));
        this.addDrawableChild(new ButtonWidget(cx - 100, y + 97, 200, 20, upgradesText(), b -> {
            upgrades = !upgrades;
            b.setMessage(upgradesText());
        }));

        this.addDrawableChild(new ButtonWidget(cx - 100, y + 127, 200, 20,
                Text.literal("Spustit Manhunt").formatted(Formatting.GREEN, Formatting.BOLD), b -> start()));
        this.addDrawableChild(new ButtonWidget(cx - 100, y + 151, 200, 20, Text.literal("Zpět"),
                b -> this.client.setScreen(parent)));
    }

    private void changeHunters(int delta) {
        hunters = Math.max(1, Math.min(6, hunters + delta));
        huntersButton.setMessage(huntersText());
    }

    private void start() {
        String name = "Manhunt " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM HH-mm-ss"));
        PendingManhunt.set(difficulty, hunters, armor, sword, upgrades, name);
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
        drawCenteredText(matrices, this.textRenderer, Text.literal(difficulty.line1 + " " + difficulty.line2), cx, y + 26, 0xDDDDDD);
        super.render(matrices, mouseX, mouseY, delta);
    }

    @Override
    public void close() {
        this.client.setScreen(parent);
    }
}
