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
import net.minecraft.world.entity.EquipmentSlot;

/**
 * Dessine les cosmétiques 3D sur les joueurs : ailes, halo, chapeaux et familiers.
 * Repère du modèle : unités = blocs, y vers le BAS, le dos du joueur est du côté +z.
 */
public class CosmetiquesLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

    public CosmetiquesLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) { super(parent); }

    private static ResourceLocation texture(String id) {
        return ResourceLocation.fromNamespaceAndPath(PlanetMC.MODID, "textures/cosmetiques/" + id + ".png");
    }

    @Override
    public void render(PoseStack ps, MultiBufferSource buffers, int lumiere, AbstractClientPlayer joueur,
                       float limbSwing, float limbSwingAmount, float partialTick, float age, float netHeadYaw, float headPitch) {
        if (joueur.isInvisible()) return;
        String aura = ClientEtat.porte(joueur.getUUID(), "aura");
        Cosmetiques.Cosmetique c = aura == null ? null : Cosmetiques.parId(aura);
        if (c != null) {
            int lum = c.id().equals("ailes_ange") || c.id().equals("ailes_feu") || c.forme() == Cosmetiques.Forme.HALO ? LightTexture.FULL_BRIGHT : lumiere;
            if (c.forme() == Cosmetiques.Forme.AILES) ailes(ps, buffers, lum, joueur, c, age);
            else if (c.forme() == Cosmetiques.Forme.HALO) halo(ps, buffers, lum, age);
        }
        String chapeau = ClientEtat.porte(joueur.getUUID(), "chapeau");
        // pas de chapeau par-dessus un casque
        if (chapeau != null && joueur.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) chapeau(ps, buffers, lumiere, chapeau, age);
        String fam = ClientEtat.porte(joueur.getUUID(), "familier");
        if (fam != null) familier(ps, buffers, lumiere, fam, age + partialTick);
    }

    // ------------------------------------------------------------------ ailes et halo
    private void ailes(PoseStack ps, MultiBufferSource buffers, int lum, AbstractClientPlayer joueur, Cosmetiques.Cosmetique c, float age) {
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(texture(c.id())));
        boolean enVol = joueur.getAbilities().flying || joueur.isFallFlying() || !joueur.onGround();
        float vitesse = enVol ? 0.35f : 0.12f, amplitude = enVol ? 28f : 9f;
        float angle = 22f + Mth.sin(age * vitesse) * amplitude;
        ps.pushPose();
        getParentModel().body.translateAndRotate(ps);
        if (joueur.isCrouching()) ps.translate(0, 0.05, 0);
        for (int cote = -1; cote <= 1; cote += 2) {
            ps.pushPose();
            ps.translate(cote * 0.08, 0.15, 0.14);
            ps.mulPose(Axis.YP.rotationDegrees(-cote * angle));
            ps.mulPose(Axis.ZP.rotationDegrees(cote * 8f));
            PoseStack.Pose pose = ps.last();
            float l = 1.05f, haut = -0.55f, bas = 0.75f;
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
        ps.translate(0, -0.62 + Mth.sin(age * 0.08f) * 0.03, 0);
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

    // ------------------------------------------------------------------ chapeaux (repère de la tête, en pixels : tête de -4 à 4 en x/z, de -8 à 0 en y)
    private void chapeau(PoseStack ps, MultiBufferSource buffers, int lum, String id, float age) {
        VertexConsumer vc = Formes.tampon(buffers);
        ps.pushPose();
        getParentModel().head.translateAndRotate(ps);
        switch (id) {
            case "couronne" -> {
                int or = 0xFFF2C230, orf = 0xFFC8901A;
                Formes.cube(vc, ps, -4.5f, -9.5f, -4.5f, 4.5f, -8f, -3.9f, or, lum);
                Formes.cube(vc, ps, -4.5f, -9.5f, 3.9f, 4.5f, -8f, 4.5f, or, lum);
                Formes.cube(vc, ps, -4.5f, -9.5f, -4.5f, -3.9f, -8f, 4.5f, or, lum);
                Formes.cube(vc, ps, 3.9f, -9.5f, -4.5f, 4.5f, -8f, 4.5f, or, lum);
                for (float x : new float[] { -4.5f, -0.5f, 3.5f }) for (float z : new float[] { -4.5f, 3.5f }) Formes.cube(vc, ps, x, -11f, z, x + 1f, -9.5f, z + 1f, orf, lum);
                Formes.cube(vc, ps, -4.5f, -11f, -0.5f, -3.5f, -9.5f, 0.5f, orf, lum);
                Formes.cube(vc, ps, 3.5f, -11f, -0.5f, 4.5f, -9.5f, 0.5f, orf, lum);
                Formes.cube(vc, ps, -0.6f, -9.3f, -4.8f, 0.6f, -8.2f, -4.4f, 0xFFE0203A, LightTexture.FULL_BRIGHT);   // rubis
                Formes.cube(vc, ps, -3f, -9.1f, -4.7f, -2.2f, -8.4f, -4.4f, 0xFF2A7BE0, LightTexture.FULL_BRIGHT);    // saphirs
                Formes.cube(vc, ps, 2.2f, -9.1f, -4.7f, 3f, -8.4f, -4.4f, 0xFF2A7BE0, LightTexture.FULL_BRIGHT);
            }
            case "cornes" -> {
                for (int s = -1; s <= 1; s += 2) {
                    int c1 = 0xFF3A0A0A, c2 = 0xFF6E1414, c3 = 0xFFB02020;
                    Formes.cube(vc, ps, s * 3f - 1f, -9.5f, -2f, s * 3f + 1f, -7.5f, 0f, c1, lum);
                    Formes.cube(vc, ps, s * 3.8f - 0.8f, -11.5f, -1.6f, s * 3.8f + 0.8f, -9.5f, -0.2f, c2, lum);
                    Formes.cube(vc, ps, s * 4.8f - 0.6f, -13f, -1.2f, s * 4.8f + 0.6f, -11.5f, -0.4f, c2, lum);
                    Formes.cube(vc, ps, s * 5.6f - 0.4f, -14.2f, -1f, s * 5.6f + 0.4f, -13f, -0.6f, c3, lum);
                }
            }
            case "oreilles_chat" -> {
                for (int s = -1; s <= 1; s += 2) {
                    int ext = 0xFF2B2B2B, rose = 0xFFFF9BC0;
                    Formes.cube(vc, ps, s * 2.8f - 1.6f, -9.2f, -1f, s * 2.8f + 1.6f, -8f, 0.5f, ext, lum);
                    Formes.cube(vc, ps, s * 2.8f - 1.1f, -10.4f, -1f, s * 2.8f + 1.1f, -9.2f, 0.5f, ext, lum);
                    Formes.cube(vc, ps, s * 2.8f - 0.5f, -11.4f, -1f, s * 2.8f + 0.5f, -10.4f, 0.5f, ext, lum);
                    Formes.cube(vc, ps, s * 2.8f - 0.9f, -10.2f, -1.1f, s * 2.8f + 0.9f, -8.4f, -0.9f, rose, lum);
                }
            }
            case "haut_de_forme" -> {
                Formes.cube(vc, ps, -5.5f, -8.6f, -5.5f, 5.5f, -8f, 5.5f, 0xFF1A1A1A, lum);
                Formes.cube(vc, ps, -3.6f, -14.5f, -3.6f, 3.6f, -8.6f, 3.6f, 0xFF222222, lum);
                Formes.cube(vc, ps, -3.8f, -10f, -3.8f, 3.8f, -8.6f, 3.8f, 0xFFB01E2E, lum);
            }
            case "chapeau_sorcier" -> {
                int v = 0xFF5B2A86, vf = 0xFF43206A;
                Formes.cube(vc, ps, -6f, -8.6f, -6f, 6f, -8f, 6f, vf, lum);
                Formes.cube(vc, ps, -3.8f, -11f, -3.8f, 3.8f, -8.6f, 3.8f, v, lum);
                Formes.cube(vc, ps, -4f, -9.6f, -4f, 4f, -8.6f, 4f, 0xFFE8C040, lum);
                ps.pushPose();
                ps.mulPose(Axis.XP.rotationDegrees(12f));
                Formes.cube(vc, ps, -2.7f, -13.5f, -2.2f, 2.7f, -11f, 3.2f, v, lum);
                Formes.cube(vc, ps, -1.7f, -15.8f, -1f, 1.7f, -13.5f, 2.4f, v, lum);
                Formes.cube(vc, ps, -0.8f, -17.5f, 0f, 0.8f, -15.8f, 1.6f, vf, lum);
                Formes.cube(vc, ps, -0.4f, -18.4f, 0.4f, 0.4f, -17.5f, 1.2f, 0xFFFFE27A, LightTexture.FULL_BRIGHT);
                ps.popPose();
            }
            default -> { }
        }
        ps.popPose();
    }

    // ------------------------------------------------------------------ familiers (flottent à côté de l'épaule)
    private void familier(PoseStack ps, MultiBufferSource buffers, int lum, String id, float t) {
        VertexConsumer vc = Formes.tampon(buffers);
        ps.pushPose();
        float flotte = Mth.sin(t * 0.1f) * 0.08f;
        ps.translate(0.75, -0.45 + flotte, 0.15);
        ps.mulPose(Axis.YP.rotationDegrees(Mth.sin(t * 0.03f) * 20f));
        switch (id) {
            case "fam_fee" -> {
                int lumi = LightTexture.FULL_BRIGHT;
                Formes.cube(vc, ps, -1.2f, -1.2f, -1.2f, 1.2f, 1.2f, 1.2f, 0xFFFFF4B0, lumi);
                Formes.cube(vc, ps, -2f, -2f, -2f, 2f, 2f, 2f, 0x55FFE87A, lumi);
                float b = Mth.sin(t * 0.8f) * 35f;
                for (int s = -1; s <= 1; s += 2) {
                    ps.pushPose();
                    ps.mulPose(Axis.YP.rotationDegrees(s * b));
                    Formes.cube(vc, ps, s > 0 ? 1.2f : -5f, -3f, 1f, s > 0 ? 5f : -1.2f, 0.5f, 1.3f, 0x99C8F0FF, lumi);
                    ps.popPose();
                }
            }
            case "fam_fantome" -> {
                Formes.cube(vc, ps, -2.5f, -3f, -2.5f, 2.5f, 2f, 2.5f, 0xDDF4F7FF, lum);
                for (int k = 0; k < 3; k++) Formes.cube(vc, ps, -2.5f + k * 1.8f, 2f, -2.5f, -1.3f + k * 1.8f, 3f + Mth.sin(t * 0.3f + k) * 0.5f, 2.5f, 0xDDF4F7FF, lum);
                Formes.cube(vc, ps, -1.6f, -1.6f, -2.6f, -0.6f, -0.4f, -2.5f, 0xFF202030, lum);
                Formes.cube(vc, ps, 0.6f, -1.6f, -2.6f, 1.6f, -0.4f, -2.5f, 0xFF202030, lum);
            }
            case "fam_slime" -> {
                float h = 1f + Mth.abs(Mth.sin(t * 0.15f)) * 0.25f;
                ps.pushPose();
                ps.scale(1.1f - (h - 1f) * 0.4f, h, 1.1f - (h - 1f) * 0.4f);
                Formes.cube(vc, ps, -1.6f, -1.2f, -1.6f, 1.6f, 1.6f, 1.6f, 0xFF3C9A3C, lum);
                Formes.cube(vc, ps, -2.5f, -2.5f, -2.5f, 2.5f, 2.5f, 2.5f, 0x8870D870, lum);
                Formes.cube(vc, ps, -1.6f, -1.2f, -2.6f, -0.6f, -0.2f, -2.5f, 0xFF143014, lum);
                Formes.cube(vc, ps, 0.6f, -1.2f, -2.6f, 1.6f, -0.2f, -2.5f, 0xFF143014, lum);
                ps.popPose();
            }
            case "fam_planete" -> {
                ps.mulPose(Axis.YP.rotationDegrees(t * 3f));
                Formes.cube(vc, ps, -2f, -2f, -2f, 2f, 2f, 2f, 0xFF2F6FD0, lum);
                Formes.cube(vc, ps, -2.05f, -0.8f, -1f, 2.05f, 0.6f, 1.2f, 0xFF3FAA4A, lum);
                Formes.cube(vc, ps, -1f, -2.05f, -1.5f, 1f, -1f, 0.5f, 0xFFF0F0F0, lum);
                ps.mulPose(Axis.ZP.rotationDegrees(20f));
                Formes.cube(vc, ps, -4.5f, -0.15f, -4.5f, 4.5f, 0.15f, 4.5f, 0x99F0D070, LightTexture.FULL_BRIGHT);
            }
            case "fam_dragon" -> {
                int corps = 0xFF6B2FB0, ventre = 0xFFB090E0, aile = 0xCC8A50D0;
                Formes.cube(vc, ps, -1.5f, -1.5f, -2.5f, 1.5f, 1.2f, 2.5f, corps, lum);
                Formes.cube(vc, ps, -1.2f, 1.2f, -2f, 1.2f, 1.5f, 2f, ventre, lum);
                Formes.cube(vc, ps, -1.3f, -2.6f, -5f, 1.3f, -0.2f, -2.5f, corps, lum);           // tête
                Formes.cube(vc, ps, -0.9f, -1.6f, -6.2f, 0.9f, -0.4f, -5f, corps, lum);           // museau
                Formes.cube(vc, ps, -1.1f, -2.2f, -5.05f, -0.5f, -1.6f, -4.9f, 0xFFFFD040, LightTexture.FULL_BRIGHT);
                Formes.cube(vc, ps, 0.5f, -2.2f, -5.05f, 1.1f, -1.6f, -4.9f, 0xFFFFD040, LightTexture.FULL_BRIGHT);
                Formes.cube(vc, ps, -0.6f, -0.6f, 2.5f, 0.6f, 0.4f, 5.5f, corps, lum);            // queue
                float b = Mth.sin(t * 0.4f) * 30f;
                for (int s = -1; s <= 1; s += 2) {
                    ps.pushPose();
                    ps.translate(s * 1.5f / 16f, -1.2f / 16f, 0);
                    ps.mulPose(Axis.ZP.rotationDegrees(-s * b));
                    Formes.cube(vc, ps, s > 0 ? 0f : -5.5f, -0.2f, -1.5f, s > 0 ? 5.5f : 0f, 0.2f, 2.5f, aile, lum);
                    ps.popPose();
                }
            }
            default -> { }
        }
        ps.popPose();
    }
}
