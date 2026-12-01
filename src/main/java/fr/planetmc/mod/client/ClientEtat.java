package fr.planetmc.mod.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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

    public static void ouvrirEcran(Reseau.Ecran e) {
        JsonObject d;
        try { d = JsonParser.parseString(e.json()).getAsJsonObject(); } catch (Exception ex) { return; }
        Minecraft mc = Minecraft.getInstance();
        switch (e.nom()) {
            case "menu" -> mc.setScreen(new MenuScreen(d));
            case "kits" -> mc.setScreen(new KitsScreen(d, 0));
            case "moderation" -> mc.setScreen(new ModerationScreen(d));
            default -> { }
        }
    }

    /** Déconnexion : on oublie tout. */
    public static void vider() { scores = new HashMap<>(); }

    private ClientEtat() {}
}
