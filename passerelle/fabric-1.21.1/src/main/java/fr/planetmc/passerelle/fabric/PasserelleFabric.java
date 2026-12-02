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
        ServerTickEvents.END_SERVER_TICK.register(Passerelle::tick);
        CommandRegistrationCallback.EVENT.register((d, acces, env) -> Passerelle.commandes(d));
        ServerPlayConnectionEvents.JOIN.register((h, envoi, s) -> Passerelle.connexion(h.player));
        ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> Passerelle.deconnexion(h.player));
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
