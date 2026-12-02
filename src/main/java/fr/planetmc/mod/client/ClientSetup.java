package fr.planetmc.mod.client;

import com.mojang.blaze3d.platform.InputConstants;
import fr.planetmc.mod.PlanetMC;
import fr.planetmc.mod.Reseau;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.minecraft.commands.Commands;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** Côté client : touche du menu, couche de rendu des ailes. */
public final class ClientSetup {
    public static final KeyMapping TOUCHE_MENU = new KeyMapping("key.planetmc.cosmetiques",
        InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, "key.categories.planetmc");
    public static final KeyMapping TOUCHE_EMOTES = new KeyMapping("key.planetmc.emotes",
        InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Y, "key.categories.planetmc");

    @EventBusSubscriber(modid = PlanetMC.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Mod {
        @SubscribeEvent
        public static void touches(RegisterKeyMappingsEvent event) { event.register(TOUCHE_MENU); event.register(TOUCHE_EMOTES); }

        @SubscribeEvent
        public static void barre(RegisterGuiLayersEvent event) {
            event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(PlanetMC.MODID, "barre"), Barre::dessiner);
        }

        @SubscribeEvent
        public static void couches(EntityRenderersEvent.AddLayers event) {
            for (PlayerSkin.Model modele : event.getSkins()) {
                EntityRenderer<? extends Player> r = event.getSkin(modele);
                if (r instanceof PlayerRenderer pr) { pr.addLayer(new CapeLayer(pr)); pr.addLayer(new CosmetiquesLayer(pr)); }
            }
        }
    }

    @EventBusSubscriber(modid = PlanetMC.MODID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class Jeu {
        @SubscribeEvent
        public static void tick(ClientTickEvent.Post event) {
            while (TOUCHE_MENU.consumeClick()) {
                Minecraft mc = Minecraft.getInstance();
                ClientPacketListener co = mc.getConnection();
                if (co == null || mc.player == null || mc.screen != null) return;
                if (co.hasChannel(Reseau.Demande.TYPE)) PacketDistributor.sendToServer(new Reseau.Demande("menu"));
                else mc.player.displayClientMessage(Component.literal("Ce serveur n'a pas encore le mod PlanetMC : utilise /menu.").withStyle(ChatFormatting.GRAY), true);
            }
            while (TOUCHE_EMOTES.consumeClick()) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null && mc.screen == null) mc.setScreen(new EmotesScreen());
            }
        }

        /** /menu, /kits, /cosmetiques et /moderation ouvrent les écrans du mod (sinon : commande normale du serveur). */
        @SubscribeEvent
        public static void commandes(RegisterClientCommandsEvent event) {
            String[][] c = { { "menu", "menu" }, { "kits", "kits" }, { "cosmetiques", "ouvrir" }, { "moderation", "moderation" }, { "quetes", "quetes" }, { "profil", "profil" }, { "boxes", "boxes" } };
            for (String[] x : c) {
                event.getDispatcher().register(Commands.literal(x[0]).executes(ctx -> {
                    // laisse le temps au chat de se fermer avant d'ouvrir l'écran
                    Minecraft.getInstance().tell(() -> Outils.demander(x[1], x[0]));
                    return 1;
                }));
            }
        }

        @SubscribeEvent
        public static void deconnexion(ClientPlayerNetworkEvent.LoggingOut event) { ClientEtat.vider(); }
    }

    private ClientSetup() {}
}
