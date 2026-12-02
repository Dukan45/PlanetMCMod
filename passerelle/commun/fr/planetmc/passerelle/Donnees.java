package fr.planetmc.passerelle;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Données écrites par le panneau dans _planetmc-reseau (toutes les minutes) :
 * panneau.json (serveurs, grades), serveurs/<port>.json (nom, clés à donner, économie), profils.json (votes, temps de jeu).
 */
public final class Donnees {
    private static final Map<String, Object[]> CACHE = new HashMap<>();   // fichier -> { heure de lecture, contenu }

    private static JsonObject lire(MinecraftServer s, String nom) {
        Object[] c = CACHE.get(nom);
        if (c != null && System.currentTimeMillis() - (Long) c[0] < 30_000) return (JsonObject) c[1];
        JsonObject o = new JsonObject();
        try {
            Path f = Joueurs.dossier(s).resolve(nom);
            if (Files.exists(f)) o = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception ignored) { }
        CACHE.put(nom, new Object[] { System.currentTimeMillis(), o });
        return o;
    }

    static JsonObject panneau(MinecraftServer s) { return lire(s, "panneau.json"); }
    static JsonObject ceServeur(MinecraftServer s) { return lire(s, "serveurs/" + s.getPort() + ".json"); }

    static String nomServeur(MinecraftServer s) {
        String n = Joueurs.txt(ceServeur(s), "nom");
        return n.isEmpty() ? "PlanetMC" : n;
    }

    static JsonObject clesGive(MinecraftServer s) { return Joueurs.sous(ceServeur(s), "clesGive"); }

    static boolean economie(MinecraftServer s) {
        JsonObject c = ceServeur(s);
        return c.has("eco") && c.get("eco").getAsBoolean() && s.getCommands().getDispatcher().getRoot().getChild("eco") != null;
    }

    static JsonObject profil(MinecraftServer s, String pseudo) {
        JsonObject p = lire(s, "profils.json"), x = p.has(pseudo.toLowerCase()) && p.get(pseudo.toLowerCase()).isJsonObject() ? p.getAsJsonObject(pseudo.toLowerCase()) : null;
        return x;
    }

    /** Même appel que dans le mod NeoForge (les données du panneau). */
    static JsonObject pmc(MinecraftServer s) { return panneau(s); }
    static JsonObject grade(ServerPlayer p, JsonObject ignore) { return grade(p); }

    /** Grade du joueur (tags pmc_g_<id> posés par le panneau). */
    static JsonObject grade(ServerPlayer p) {
        JsonObject grades = Joueurs.sous(panneau(p.server), "grades"), meilleur = null;
        for (String id : grades.keySet()) if (p.getTags().contains("pmc_g_" + id)) meilleur = grades.getAsJsonObject(id);
        if (meilleur == null) for (Map.Entry<String, JsonElement> e : grades.entrySet()) {
            JsonObject g = e.getValue().getAsJsonObject();
            if (g.has("tous") && g.get("tous").getAsBoolean()) meilleur = g;
        }
        return meilleur == null ? new JsonObject() : meilleur;
    }

    /** Hôte et port d'un serveur du réseau. */
    static JsonObject serveur(MinecraftServer s, int port) {
        JsonObject pa = panneau(s);
        if (pa.has("serveurs")) for (JsonElement e : pa.getAsJsonArray("serveurs"))
            if (e.getAsJsonObject().get("port").getAsInt() == port) return e.getAsJsonObject();
        return null;
    }

    static String duree(long ms) {
        long m = Math.round(ms / 60000.0);
        if (m < 60) return m + " min";
        long h = Math.round(m / 60.0);
        if (h < 48) return h + " h";
        return Math.round(h / 24.0) + " jours";
    }

    private Donnees() {}
}
