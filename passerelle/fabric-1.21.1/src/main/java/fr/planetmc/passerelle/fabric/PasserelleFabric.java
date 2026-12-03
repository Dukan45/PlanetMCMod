package fr.planetmc.passerelle.fabric;

import fr.planetmc.passerelle.Passerelle;
import fr.planetmc.passerelle.Plateforme;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Enemy;

import java.nio.file.Path;

/** Passerelle PlanetMC pour Fabric 1.21.1 (Cobblemon…). */
public class PasserelleFabric implements ModInitializer, Plateforme {
    @Override
    public void onInitialize() {
        Plateforme.Ici.P = this;
        fr.planetmc.jeu.Moteur.Ici.M = new MoteurFabric();
        // chez un joueur, ce jar n'apporte que les textures : tout le reste se passe sur le serveur
        if (net.fabricmc.loader.api.FabricLoader.getInstance().getEnvironmentType() != net.fabricmc.api.EnvType.SERVER) return;
        ServerTickEvents.END_SERVER_TICK.register(s -> { Passerelle.tick(s); fr.planetmc.jeu.Jeu.tick(s); });
        CommandRegistrationCallback.EVENT.register((d, acces, env) -> { Passerelle.commandes(d); fr.planetmc.jeu.Jeu.commandes(d); });
        ServerPlayConnectionEvents.JOIN.register((h, envoi, s) -> { Passerelle.connexion(h.player); fr.planetmc.jeu.Jeu.connexion(h.player); });
        // joueur rendu muet par la modération : message bloqué
        net.fabricmc.fabric.api.message.v1.ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((msg, joueur, params) -> !fr.planetmc.jeu.Jeu.chatBloque(joueur));
        ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> { Passerelle.deconnexion(h.player); fr.planetmc.jeu.Jeu.deconnexion(h.player); });
        // coffres des box (entité « interaction ») : clic droit = tirage, clic gauche = lots possibles
        net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.register((joueur, monde, main, cible, touche) ->
            !monde.isClientSide() && main == net.minecraft.world.InteractionHand.MAIN_HAND && joueur instanceof ServerPlayer p && fr.planetmc.jeu.Jeu.clic(p, cible, true)
                ? net.minecraft.world.InteractionResult.SUCCESS : net.minecraft.world.InteractionResult.PASS);
        net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register((joueur, monde, main, cible, touche) ->
            !monde.isClientSide() && joueur instanceof ServerPlayer p && fr.planetmc.jeu.Jeu.clic(p, cible, false)
                ? net.minecraft.world.InteractionResult.SUCCESS : net.minecraft.world.InteractionResult.PASS);
        PlayerBlockBreakEvents.AFTER.register((monde, joueur, pos, etat, be) -> { if (joueur instanceof ServerPlayer p) Passerelle.blocCasse(p); });
        ServerLivingEntityEvents.AFTER_DEATH.register((mort, source) -> {
            if (mort instanceof Enemy && source.getEntity() instanceof ServerPlayer p) Passerelle.monstreTue(p);
        });
    }

    @Override public Path dossierServeur(MinecraftServer s) { return s.getServerDirectory(); }

    @Override public void rafraichirNom(ServerPlayer p) {
        p.server.getPlayerList().broadcastAll(new ClientboundPlayerInfoUpdatePacket(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME, p));
    }

    @Override public boolean transferer(ServerPlayer p, String hote, int port) {
        p.server.getCommands().performPrefixedCommand(p.server.createCommandSourceStack().withSuppressedOutput(),
            "transfer " + hote + " " + port + " " + p.getGameProfile().getName());
        return true;
    }
}
