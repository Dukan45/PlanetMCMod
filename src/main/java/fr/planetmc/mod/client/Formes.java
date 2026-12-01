package fr.planetmc.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import fr.planetmc.mod.PlanetMC;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Petits cubes colorés (chapeaux, familiers), dessinés avec une texture blanche teintée. Unités : pixels (1/16 de bloc). */
public final class Formes {
    public static final ResourceLocation BLANC = ResourceLocation.fromNamespaceAndPath(PlanetMC.MODID, "textures/cosmetiques/blanc.png");

    public static VertexConsumer tampon(MultiBufferSource b) { return b.getBuffer(RenderType.entityTranslucent(BLANC)); }

    /** Pavé de (x0,y0,z0) à (x1,y1,z1) en pixels, couleur ARGB. */
    public static void cube(VertexConsumer vc, PoseStack ps, float x0, float y0, float z0, float x1, float y1, float z1, int argb, int lum) {
        PoseStack.Pose p = ps.last();
        float a = x0 / 16f, b = y0 / 16f, c = z0 / 16f, d = x1 / 16f, e = y1 / 16f, f = z1 / 16f;
        int A = (argb >>> 24) & 255, R = (argb >> 16) & 255, G = (argb >> 8) & 255, B = argb & 255;
        // ombrage léger selon la face (comme les blocs) pour donner du relief
        face(vc, p, A, R, G, B, 1.00f, lum, 0, -1, 0, a, b, c, d, b, c, d, b, f, a, b, f);   // dessus (y vers le bas : y0 = haut)
        face(vc, p, A, R, G, B, 0.55f, lum, 0, 1, 0, a, e, f, d, e, f, d, e, c, a, e, c);    // dessous
        face(vc, p, A, R, G, B, 0.80f, lum, 0, 0, -1, a, b, c, a, e, c, d, e, c, d, b, c);   // avant
        face(vc, p, A, R, G, B, 0.80f, lum, 0, 0, 1, d, b, f, d, e, f, a, e, f, a, b, f);    // arrière
        face(vc, p, A, R, G, B, 0.65f, lum, -1, 0, 0, a, b, f, a, e, f, a, e, c, a, b, c);   // gauche
        face(vc, p, A, R, G, B, 0.65f, lum, 1, 0, 0, d, b, c, d, e, c, d, e, f, d, b, f);    // droite
    }

    private static void face(VertexConsumer vc, PoseStack.Pose p, int A, int R, int G, int B, float k, int lum, float nx, float ny, float nz,
                             float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3, float x4, float y4, float z4) {
        int r = (int) (R * k), g = (int) (G * k), b = (int) (B * k);
        v(vc, p, x1, y1, z1, r, g, b, A, 0, 0, lum, nx, ny, nz);
        v(vc, p, x2, y2, z2, r, g, b, A, 1, 0, lum, nx, ny, nz);
        v(vc, p, x3, y3, z3, r, g, b, A, 1, 1, lum, nx, ny, nz);
        v(vc, p, x4, y4, z4, r, g, b, A, 0, 1, lum, nx, ny, nz);
    }

    private static void v(VertexConsumer vc, PoseStack.Pose p, float x, float y, float z, int r, int g, int b, int a, float u, float w, int lum, float nx, float ny, float nz) {
        vc.addVertex(p, x, y, z).setColor(r, g, b, a).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(lum).setNormal(p, nx, ny, nz);
    }

    private Formes() {}
}
