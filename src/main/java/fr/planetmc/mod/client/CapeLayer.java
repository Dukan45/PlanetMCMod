package fr.planetmc.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import fr.planetmc.mod.PlanetMC;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.Items;

/** Capes PlanetMC : mêmes mouvements que les capes de Minecraft (texture au format cape 64x32, ici en 4x). */
public class CapeLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

    public CapeLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) { super(parent); }

    @Override
    public void render(PoseStack ps, MultiBufferSource buffers, int lumiere, AbstractClientPlayer p,
                       float limbSwing, float limbSwingAmount, float pt, float age, float netHeadYaw, float headPitch) {
        String cape = ClientEtat.porte(p.getUUID(), "cape");
        if (cape == null || p.isInvisible() || !p.isModelPartShown(PlayerModelPart.CAPE)) return;
        if (p.getSkin().capeTexture() != null) return;                       // cape Mojang / Minecon : on la laisse
        if (p.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) return;
        if (ClientEtat.porte(p.getUUID(), "aura") != null && ClientEtat.porte(p.getUUID(), "aura").startsWith("ailes_")) return;   // ailes : pas de cape
        ps.pushPose();
        ps.translate(0.0F, 0.0F, 0.125F);
        double d0 = Mth.lerp(pt, p.xCloakO, p.xCloak) - Mth.lerp(pt, p.xo, p.getX());
        double d1 = Mth.lerp(pt, p.yCloakO, p.yCloak) - Mth.lerp(pt, p.yo, p.getY());
        double d2 = Mth.lerp(pt, p.zCloakO, p.zCloak) - Mth.lerp(pt, p.zo, p.getZ());
        float f = Mth.rotLerp(pt, p.yBodyRotO, p.yBodyRot);
        double d3 = Mth.sin(f * (float) (Math.PI / 180.0));
        double d4 = -Mth.cos(f * (float) (Math.PI / 180.0));
        float f1 = Mth.clamp((float) d1 * 10.0F, -6.0F, 32.0F);
        float f2 = Mth.clamp((float) (d0 * d3 + d2 * d4) * 100.0F, 0.0F, 150.0F);
        float f3 = Mth.clamp((float) (d0 * d4 - d2 * d3) * 100.0F, -20.0F, 20.0F);
        float f4 = Mth.lerp(pt, p.oBob, p.bob);
        f1 += Mth.sin(Mth.lerp(pt, p.walkDistO, p.walkDist) * 6.0F) * 32.0F * f4;
        if (p.isCrouching()) { f1 += 25.0F; ps.translate(0.0F, 0.15F, 0.0F); }
        ps.mulPose(Axis.XP.rotationDegrees(6.0F + f2 / 2.0F + f1));
        ps.mulPose(Axis.ZP.rotationDegrees(f3 / 2.0F));
        ps.mulPose(Axis.YP.rotationDegrees(180.0F - f3 / 2.0F));
        ResourceLocation tex = ResourceLocation.fromNamespaceAndPath(PlanetMC.MODID, "textures/cosmetiques/" + cape + ".png");
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(tex));
        getParentModel().renderCloak(ps, vc, lumiere, OverlayTexture.NO_OVERLAY);
        ps.popPose();
    }
}
