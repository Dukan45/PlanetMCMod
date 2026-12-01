package fr.planetmc.mod.client;

import fr.planetmc.mod.Reseau;
import net.minecraft.client.Minecraft;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Ce que le client sait des cosmétiques portés par les joueurs (envoyé par le serveur chaque seconde). */
public final class ClientEtat {
    private static Map<UUID, Integer> scores = new HashMap<>();

    public static void recevoir(Reseau.Portes p) { scores = new HashMap<>(p.scores()); }

    public static int porte(UUID joueur) { return scores.getOrDefault(joueur, 0); }

    public static void ouvrirMenu(Reseau.Menu m) {
        Minecraft.getInstance().setScreen(new CosmetiquesScreen(m.porte(), m.debloques()));
    }

    /** Déconnexion : on oublie tout. */
    public static void vider() { scores = new HashMap<>(); }

    private ClientEtat() {}
}
