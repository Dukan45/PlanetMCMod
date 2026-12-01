package fr.planetmc.mod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import fr.planetmc.mod.PlanetMC;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Traînées de particules derrière les joueurs, et émotes affichées au-dessus de leur tête. */
@EventBusSubscriber(modid = PlanetMC.MODID, value = Dist.CLIENT)
public final class Effets {
    private static int tick = 0;

    @SubscribeEvent
    public static void trainees(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.isPaused() || ++tick % 2 != 0) return;
        for (Player p : level.players()) {
            String tr = ClientEtat.porte(p.getUUID(), "trainee");
            if (tr == null || p.isInvisible() || p.isSpectator()) continue;
            double dx = p.getX() - p.xo, dz = p.getZ() - p.zo, dy = p.getY() - p.yo;
            if (dx * dx + dz * dz + dy * dy < 0.0004) continue;            // immobile : pas de traînée
            ParticleOptions part = switch (tr) {
                case "tr_etoiles" -> ParticleTypes.END_ROD;
                case "tr_flammes" -> ParticleTypes.FLAME;
                case "tr_petales" -> ParticleTypes.CHERRY_LEAVES;
                case "tr_coeurs" -> ParticleTypes.HEART;
                case "tr_ames" -> ParticleTypes.SOUL_FIRE_FLAME;
                case "tr_neige" -> ParticleTypes.SNOWFLAKE;
                case "tr_arcenciel" -> {
                    float h = (tick % 60) / 60f;
                    int rgb = Mth.hsvToRgb(h, 0.9f, 1f);
                    yield new DustParticleOptions(new Vector3f(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f), 1.2f);
                }
                default -> null;
            };
            if (part == null) continue;
            if (tr.equals("tr_coeurs") && tick % 6 != 0) continue;          // cœurs : plus espacés
            double x = p.getX() - dx * 2 + (level.random.nextDouble() - 0.5) * 0.3;
            double z = p.getZ() - dz * 2 + (level.random.nextDouble() - 0.5) * 0.3;
            level.addParticle(part, x, p.getY() + 0.15, z, 0, 0.01, 0);
        }
    }

    @SubscribeEvent
    public static void emote(RenderPlayerEvent.Post e) {
        Player p = e.getEntity();
        Object[] em = ClientEtat.emote(p.getUUID());
        if (em == null) return;
        long age = (Long) em[1];
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        Component texte = Component.literal((String) em[0]);
        float monte = Math.min(1f, age / 200f);                              // apparition en montant
        int alpha = age > 3000 ? (int) (255 * (1 - (age - 3000) / 500f)) : 255;
        if (alpha <= 4) return;
        PoseStack ps = e.getPoseStack();
        ps.pushPose();
        ps.translate(0, p.getBbHeight() + 0.55 + 0.25 * monte, 0);
        ps.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        float s = 0.025f * (0.6f + 0.6f * monte);
        ps.scale(s, -s, s);
        Matrix4f m = ps.last().pose();
        float x = -font.width(texte) / 2f;
        font.drawInBatch(texte, x, 0, (alpha << 24) | 0xFFFFFF, false, m, e.getMultiBufferSource(), Font.DisplayMode.NORMAL, (alpha / 3) << 24, e.getPackedLight());
        ps.popPose();
    }

    private Effets() {}
}
