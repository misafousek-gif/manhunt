package cz.manhunt.client;

import cz.manhunt.HunterEntity;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

/** Hunter vypadá jako hráč (Steve) a zobrazuje zbroj i meč v ruce. */
public class HunterRenderer extends BipedEntityRenderer<HunterEntity, PlayerEntityModel<HunterEntity>> {
    private static final Identifier TEXTURE = new Identifier("textures/entity/steve.png");

    public HunterRenderer(EntityRendererFactory.Context ctx) {
        super(ctx, new PlayerEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER), false), 0.5f);
        this.addFeature(new ArmorFeatureRenderer<>(this,
                new BipedEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER_INNER_ARMOR)),
                new BipedEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER_OUTER_ARMOR))));
    }

    @Override
    public void render(HunterEntity entity, float yaw, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider vertexConsumers, int light) {
        this.getModel().sneaking = entity.isInSneakingPose(); // krčení (shift) kolem hráče na startu
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light);
    }

    @Override
    public Vec3d getPositionOffset(HunterEntity entity, float tickDelta) {
        return entity.isInSneakingPose() ? new Vec3d(0.0, -0.125, 0.0) : super.getPositionOffset(entity, tickDelta);
    }

    @Override
    public Identifier getTexture(HunterEntity entity) {
        return TEXTURE;
    }
}
