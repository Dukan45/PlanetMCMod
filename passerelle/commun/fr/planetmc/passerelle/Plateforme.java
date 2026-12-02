package fr.planetmc.passerelle;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.nio.file.Path;

/** Ce qui change selon le moteur (Forge 1.20.1, Fabric 1.21.1…) : fourni par chaque version de la passerelle. */
public interface Plateforme {
    Path dossierServeur(MinecraftServer s);
    /** Met à jour le nom affiché (chat et liste des joueurs) après un changement de titre. */
    void rafraichirNom(ServerPlayer p);
    /** Envoie le joueur sur un autre serveur ; false si le moteur ne sait pas faire (1.20.1). */
    boolean transferer(ServerPlayer p, String hote, int port);

    final class Ici { public static Plateforme P; private Ici() {} }
}
