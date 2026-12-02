package fr.planetmc.jeu;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.nio.file.Path;

/**
 * Ce qui change selon la version de Minecraft (1.20.1 / 1.21.1) et le moteur (NeoForge, Forge, Fabric).
 * Tout le reste du jeu PlanetMC (box, roulette, auras, commandes, livre, spawn) est commun : fr.planetmc.jeu.
 */
public interface Moteur {
    Path dossierServeur(MinecraftServer s);

    /** Objet décrit comme dans /give (ex. « minecraft:chest[...] » en 1.21, « minecraft:chest{...} » en 1.20.1). */
    ItemStack objet(MinecraftServer s, String spec, int n);

    /** Donne un nom affiché à un objet. */
    void nommer(ItemStack st, Component nom);

    /** Valeur d'une étiquette texte des données personnalisées de l'objet (pmc_cle, …), "" sinon. */
    String donnee(ItemStack st, String cle);

    /** Composant de texte depuis du JSON. */
    Component texte(MinecraftServer s, String json);

    /** Particule décrite comme dans /particle (ex. « minecraft:dust 1 0 0 1 » ou « minecraft:dust{color:[1,0,0],scale:1} »). */
    ParticleOptions particule(MinecraftServer s, String spec);

    // ---- tableau des scores
    void objectif(MinecraftServer s, String nom, String critere);
    /** Score du joueur (0 s'il n'en a pas). */
    int score(ServerPlayer p, String objectif);
    boolean aScore(ServerPlayer p, String objectif);
    void score(ServerPlayer p, String objectif, int v);
    /** Autorise /trigger pour ce joueur. */
    void activer(ServerPlayer p, String objectif);

    /** Envoie le joueur sur un autre serveur ; false si la version ne sait pas faire (1.20.1). */
    boolean transferer(ServerPlayer p, String hote, int port);

    final class Ici { public static Moteur M; private Ici() {} }
}
