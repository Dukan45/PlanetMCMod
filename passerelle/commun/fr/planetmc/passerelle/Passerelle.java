package fr.planetmc.passerelle;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Passerelle PlanetMC pour les serveurs Forge et Fabric (côté serveur seulement, rien à installer pour les joueurs) :
 * cadeau du jour, succès et titres, pass de saison, amis et Discord, communs à tout le réseau.
 * Chaque moteur appelle ces points d'entrée depuis ses propres événements.
 */
public final class Passerelle {
    public static final Logger LOGGER = LoggerFactory.getLogger("PlanetMC");
    private static int ticks = 0, secondes = 0;

    public static void tick(MinecraftServer s) {
        if (++ticks % 20 != 0) return;
        secondes++;
        Amis.seconde(s);
        if (secondes % 60 == 0) Progression.minute(s);
    }

    public static void connexion(ServerPlayer p) { Progression.connexion(p); }
    public static void deconnexion(ServerPlayer p) { Progression.deconnexion(p); }

    public static void commandes(CommandDispatcher<CommandSourceStack> d) {
        Progression.commandes(d);
        Amis.commandes(d);
    }

    public static void blocCasse(ServerPlayer p) { Joueurs.stat(p, "blocs", 1); }
    public static void monstreTue(ServerPlayer p) { Joueurs.stat(p, "monstres", 1); }

    /** Titre à ajouter après le pseudo (null = aucun). */
    public static MutableComponent titre(ServerPlayer p) { return Progression.titreAffiche(p); }

    private Passerelle() {}
}
