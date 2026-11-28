package cz.manhunt;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityTypeBuilder;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.registry.Registry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ManhuntMod implements ModInitializer {
    public static final String MOD_ID = "manhunt";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static final EntityType<HunterEntity> HUNTER = Registry.register(
            Registry.ENTITY_TYPE,
            new Identifier(MOD_ID, "hunter"),
            FabricEntityTypeBuilder.<HunterEntity>create(SpawnGroup.MONSTER, HunterEntity::new)
                    .dimensions(EntityDimensions.fixed(0.6f, 1.8f))
                    .trackRangeBlocks(128)
                    .trackedUpdateRate(2)
                    .build());

    @Override
    public void onInitialize() {
        FabricDefaultAttributeRegistry.register(HUNTER, HunterEntity.createHunterAttributes());

        ServerLifecycleEvents.SERVER_STARTED.register(ManhuntGame::onServerStarted);
        ServerTickEvents.END_SERVER_TICK.register(ManhuntGame::tick);
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) ->
                !(entity instanceof ServerPlayerEntity player) || ManhuntGame.onPlayerAboutToDie(player, source));

        LOGGER.info("Manhunt AI načten.");
    }
}
