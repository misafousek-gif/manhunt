package cz.manhunt.client;

import cz.manhunt.ManhuntMod;
import cz.manhunt.PendingManhunt;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.Formatting;

public class ManhuntClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(ManhuntMod.HUNTER, HunterRenderer::new);

        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            // 1) Tlačítko "Manhunt" v menu (funguje i s klienty, které mají vlastní hlavní menu)
            if (client.world == null && !(screen instanceof ManhuntScreen) && !(screen instanceof CreateWorldScreen)) {
                ClickableWidget singleplayer = null;
                for (ClickableWidget w : Screens.getButtons(screen)) {
                    if (w.getMessage().getContent() instanceof TranslatableTextContent t
                            && "menu.singleplayer".equals(t.getKey())) {
                        singleplayer = w;
                        break;
                    }
                }
                Text label = Text.literal("Manhunt").formatted(Formatting.GOLD, Formatting.BOLD);

                if (screen instanceof TitleScreen || singleplayer != null) {
                    PendingManhunt.clear();
                    int x = singleplayer != null ? singleplayer.x : width / 2 - 100;
                    int y = singleplayer != null ? singleplayer.y - 24 : height / 4 + 48 - 24;
                    int w = singleplayer != null ? singleplayer.getWidth() : 200;
                    Screens.getButtons(screen).add(new ButtonWidget(x, y, w, 20, label,
                            b -> client.setScreen(new ManhuntScreen(screen))));
                }

                // Singleplayer -> seznam světů: tlačítko vpravo vedle "Create New World"
                if (screen instanceof SelectWorldScreen) {
                    PendingManhunt.clear();
                    ClickableWidget create = null;
                    for (ClickableWidget w : Screens.getButtons(screen)) {
                        if (w.getMessage().getContent() instanceof TranslatableTextContent t
                                && "selectWorld.create".equals(t.getKey())) {
                            create = w;
                            break;
                        }
                    }
                    int bx, by, bw;
                    if (create == null) {
                        bx = width / 2 + 158; by = height - 52; bw = 80;
                    } else {
                        int space = width - (create.x + create.getWidth() + 4) - 4;
                        if (space >= 64) {
                            bx = create.x + create.getWidth() + 4; bw = Math.min(100, space);
                        } else {
                            // málo místa: zúžíme "Create New World" a Manhunt dáme hned za něj
                            int total = create.getWidth();
                            create.setWidth(total - 64);
                            bx = create.x + total - 60; bw = 60;
                        }
                        by = create.y;
                    }
                    Screens.getButtons(screen).add(new ButtonWidget(bx, by, bw, 20, label,
                            b -> client.setScreen(new ManhuntScreen(screen))));
                }
            }

            // 2) Automatické vytvoření survival světa po kliknutí na "Spustit Manhunt"
            if (screen instanceof CreateWorldScreen && PendingManhunt.autoCreate) {
                String defaultName = Text.translatable("selectWorld.newWorld").getString();
                TextFieldWidget nameField = null;
                for (Element e : screen.children()) {
                    if (e instanceof TextFieldWidget tf) {
                        if (nameField == null || defaultName.equals(tf.getText())) nameField = tf;
                    }
                }
                if (nameField != null && PendingManhunt.levelName != null) nameField.setText(PendingManhunt.levelName);

                ScreenEvents.afterTick(screen).register(s -> {
                    if (!PendingManhunt.autoCreate) return;
                    for (ClickableWidget w : Screens.getButtons(s)) {
                        if (w.active && w instanceof PressableWidget pw
                                && w.getMessage().getContent() instanceof TranslatableTextContent t
                                && "selectWorld.create".equals(t.getKey())) {
                            PendingManhunt.autoCreate = false;
                            pw.onPress();
                            return;
                        }
                    }
                });
            }
        });
    }
}
