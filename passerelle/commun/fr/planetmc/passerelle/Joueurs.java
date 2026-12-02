package fr.planetmc.passerelle;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Données d'un joueur communes à tout le réseau (cadeau du jour, succès, titre, pass, amis…).
 * Tous les serveurs sont sur la même machine : un fichier JSON par joueur dans
 * <dossier des serveurs>/_planetmc-reseau/joueurs/<uuid>.json (le panneau peut aussi le lire).
 */
public final class Joueurs {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<UUID, JsonObject> CACHE = new HashMap<>();

    static Path dossier(MinecraftServer s) {
        Path serveur = Plateforme.Ici.P.dossierServeur(s).toAbsolutePath().normalize();
        Path parent = serveur.getParent() != null ? serveur.getParent() : serveur;
        return parent.resolve("_planetmc-reseau");
    }

    private static Path fichier(MinecraftServer s, UUID u) { return dossier(s).resolve("joueurs").resolve(u + ".json"); }

    /** Données du joueur (chargées à la connexion, gardées en mémoire tant qu'il est là). */
    static JsonObject de(ServerPlayer p) {
        return CACHE.computeIfAbsent(p.getUUID(), u -> lire(p.server, u));
    }

    static JsonObject lire(MinecraftServer s, UUID u) {
        JsonObject o = CACHE.get(u);
        if (o != null) return o;
        try {
            Path f = fichier(s, u);
            if (Files.exists(f)) return JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) { Passerelle.LOGGER.warn("Lecture joueur {} : {}", u, e.toString()); }
        return new JsonObject();
    }

    /** Relit le fichier (à la connexion : le joueur a pu jouer sur un autre serveur entre-temps). */
    static void charger(ServerPlayer p) {
        CACHE.remove(p.getUUID());
        JsonObject o = lire(p.server, p.getUUID());
        o.addProperty("pseudo", p.getGameProfile().getName());
        CACHE.put(p.getUUID(), o);
    }

    static void sauver(ServerPlayer p) { sauver(p.server, p.getUUID(), de(p)); }

    static synchronized void sauver(MinecraftServer s, UUID u, JsonObject o) {
        try {
            Path f = fichier(s, u), t = f.resolveSibling(u + ".tmp");
            Files.createDirectories(f.getParent());
            Files.writeString(t, GSON.toJson(o), StandardCharsets.UTF_8);
            Files.move(t, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) { Passerelle.LOGGER.warn("Écriture joueur {} : {}", u, e.toString()); }
    }

    static void oublier(ServerPlayer p) { sauver(p); CACHE.remove(p.getUUID()); }

    // ---- petits accès
    static JsonObject sous(JsonObject o, String k) {
        if (!o.has(k) || !o.get(k).isJsonObject()) o.add(k, new JsonObject());
        return o.getAsJsonObject(k);
    }
    static JsonArray liste(JsonObject o, String k) {
        if (!o.has(k) || !o.get(k).isJsonArray()) o.add(k, new JsonArray());
        return o.getAsJsonArray(k);
    }
    static long nb(JsonObject o, String k) { return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsLong() : 0; }
    static String txt(JsonObject o, String k) { return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : ""; }
    static boolean contient(JsonArray a, String v) {
        for (JsonElement e : a) if (e.isJsonPrimitive() && e.getAsString().equals(v)) return true;
        return false;
    }

    /** Ajoute n à une statistique du joueur (enregistrée et vérifiée pour les succès chaque minute). */
    static void stat(ServerPlayer p, String k, long n) {
        JsonObject st = sous(de(p), "stats");
        st.addProperty(k, nb(st, k) + n);
    }

    private Joueurs() {}
}
