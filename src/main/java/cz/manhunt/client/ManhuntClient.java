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
            // 1) Tlačítko "Manhunt" v hlavním menu (nad Singleplayer)
            if (screen instanceof TitleScreen) {
                PendingManhunt.clear();
                int y = height / 4 + 48 - 24;
                Screens.getButtons(screen).add(new ButtonWidget(width / 2 - 100, y, 200, 20,
                        Text.literal("Manhunt").formatted(Formatting.GOLD, Formatting.BOLD),
                        b -> client.setScreen(new ManhuntScreen(screen))));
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
