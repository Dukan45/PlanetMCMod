package fr.planetmc.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import fr.planetmc.mod.Cosmetiques;
import fr.planetmc.mod.PlanetMC;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Dessine les cosmétiques 3D sur les joueurs : ailes (deux plans texturés qui battent doucement) et halo.
 * Repère du corps : unités = blocs, y vers le BAS, le dos du joueur est du côté +z.
 */
public class CosmetiquesLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

    public CosmetiquesLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) { super(parent); }

    private static ResourceLocation texture(String id) {
        return ResourceLocation.fromNamespaceAndPath(PlanetMC.MODID, "textures/cosmetiques/" + id + ".png");
    }

    @Override
    public void render(PoseStack ps, MultiBufferSource buffers, int lumiere, AbstractClientPlayer joueur,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        if (joueur.isInvisible()) return;
        Cosmetiques.Cosmetique c = Cosmetiques.parScore(ClientEtat.porte(joueur.getUUID()));
        if (c == null) return;
        // ailes d'ange et de feu : lumineuses même dans le noir
        int lum = c.id().equals("ailes_ange") || c.id().equals("ailes_feu") || c.forme() == Cosmetiques.Forme.HALO ? LightTexture.FULL_BRIGHT : lumiere;
        if (c.forme() == Cosmetiques.Forme.AILES) ailes(ps, buffers, lum, joueur, c, ageInTicks);
        else if (c.forme() == Cosmetiques.Forme.HALO) halo(ps, buffers, lum, ageInTicks);
    }

    private void ailes(PoseStack ps, MultiBufferSource buffers, int lum, AbstractClientPlayer joueur, Cosmetiques.Cosmetique c, float age) {
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(texture(c.id())));
        // battement : plus ample quand le joueur vole ou tombe
        boolean enVol = joueur.getAbilities().flying || joueur.isFallFlying() || !joueur.onGround();
        float vitesse = enVol ? 0.35f : 0.12f, amplitude = enVol ? 28f : 9f;
        float angle = 22f + Mth.sin(age * vitesse) * amplitude;
        ps.pushPose();
        getParentModel().body.translateAndRotate(ps);
        if (joueur.isCrouching()) ps.translate(0, 0.05, 0);
        for (int cote = -1; cote <= 1; cote += 2) {
            ps.pushPose();
            ps.translate(cote * 0.08, 0.15, 0.14);          // charnière entre les omoplates
            ps.mulPose(Axis.YP.rotationDegrees(-cote * angle)); // le bout de l'aile part vers l'arrière
            ps.mulPose(Axis.ZP.rotationDegrees(cote * 8f));     // légèrement relevée
            PoseStack.Pose pose = ps.last();
            float l = 1.05f, haut = -0.55f, bas = 0.75f;      // 1 bloc d'envergure par aile
            // texture : bord gauche = charnière, bord droit = bout de l'aile
            sommet(vc, pose, 0, haut, 0, 0, 0, lum);
            sommet(vc, pose, cote * l, haut, 0, 1, 0, lum);
            sommet(vc, pose, cote * l, bas, 0, 1, 1, lum);
            sommet(vc, pose, 0, bas, 0, 0, 1, lum);
            ps.popPose();
        }
        ps.popPose();
    }

    private void halo(PoseStack ps, MultiBufferSource buffers, int lum, float age) {
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(texture("halo")));
        ps.pushPose();
        getParentModel().head.translateAndRotate(ps);
        ps.translate(0, -0.62 + Mth.sin(age * 0.08f) * 0.03, 0);   // au-dessus de la tête, flotte un peu
        ps.mulPose(Axis.YP.rotationDegrees(age * 2f));
        PoseStack.Pose pose = ps.last();
        float r = 0.32f;
        sommet(vc, pose, -r, 0, -r, 0, 0, lum);
        sommet(vc, pose, r, 0, -r, 1, 0, lum);
        sommet(vc, pose, r, 0, r, 1, 1, lum);
        sommet(vc, pose, -r, 0, r, 0, 1, lum);
        ps.popPose();
    }

    private static void sommet(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, float u, float v, int lum) {
        vc.addVertex(pose, x, y, z).setColor(255, 255, 255, 255).setUv(u, v)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(lum).setNormal(pose, 0, -1, 0);
    }
}
