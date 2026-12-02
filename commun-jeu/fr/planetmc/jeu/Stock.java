package fr.planetmc.jeu;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Données gardées par le jeu dans le monde (world/planetmc/*.json) : économie, modération, kits déjà pris.
 * Au premier lancement en Java, elles sont reprises de l'ancien script KubeJS (world/kubejs_persistent_data.nbt
 * et « KubeJSPersistentData » des joueurs) : rien n'est perdu au passage.
 */
final class Stock {
    private static final Map<String, JsonObject> DONNEES = new HashMap<>();
    private static final Map<String, Boolean> SALE = new HashMap<>();
    private static MinecraftServer serveur;

    static Path dossier(MinecraftServer s) { return s.getWorldPath(LevelResource.ROOT).resolve("planetmc"); }

    /** Données « nom » (chargées une fois, puis gardées en mémoire) ; « importer » fabrique le contenu de départ. */
    static JsonObject lire(MinecraftServer s, String nom, Function<MinecraftServer, JsonObject> importer) {
        if (serveur != s) { DONNEES.clear(); SALE.clear(); serveur = s; }
        JsonObject d = DONNEES.get(nom);
        if (d != null) return d;
        Path f = dossier(s).resolve(nom + ".json");
        try {
            if (Files.exists(f)) d = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            Jeu.LOG.error("[PlanetMC] {} illisible ({}) : copie gardée en {}.illisible", f, e.toString(), f.getFileName());
            try { Files.copy(f, f.resolveSibling(nom + ".json.illisible"), StandardCopyOption.REPLACE_EXISTING); } catch (Exception ignored) { }
        }
        if (d == null) {
            try { d = importer == null ? null : importer.apply(s); } catch (Exception e) { Jeu.LOG.warn("[PlanetMC] Reprise des données KubeJS ({}) impossible : {}", nom, e.toString()); }
            if (d == null) d = new JsonObject();
            DONNEES.put(nom, d);
            SALE.put(nom, true);
            sauver(s);
        }
        DONNEES.put(nom, d);
        return d;
    }

    static void sale(String nom) { SALE.put(nom, true); }

    /** Toutes les secondes : écrit ce qui a changé (fichier temporaire puis renommage, jamais de fichier à moitié écrit). */
    static void sauver(MinecraftServer s) {
        if (serveur != s) return;
        for (Map.Entry<String, Boolean> e : SALE.entrySet()) {
            if (!e.getValue()) continue;
            JsonObject d = DONNEES.get(e.getKey());
            if (d == null) continue;
            try {
                Path f = dossier(s).resolve(e.getKey() + ".json"), t = dossier(s).resolve(e.getKey() + ".json.tmp");
                Files.createDirectories(f.getParent());
                Files.writeString(t, d.toString(), StandardCharsets.UTF_8);
                Files.move(t, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                e.setValue(false);
            } catch (Exception ex) { Jeu.LOG.warn("[PlanetMC] Écriture de {} impossible : {}", e.getKey(), ex.toString()); }
        }
    }

    // ------------------------------------------------------------ reprise des données de l'ancien script KubeJS
    static CompoundTag kubejsServeur(MinecraftServer s) {
        Path f = s.getWorldPath(LevelResource.ROOT).resolve("kubejs_persistent_data.nbt");
        if (!Files.exists(f)) return new CompoundTag();
        try { return Moteur.Ici.M.lireNbt(f); } catch (Exception e) { Jeu.LOG.warn("[PlanetMC] Lecture de {} impossible : {}", f, e.toString()); return new CompoundTag(); }
    }

    /** Texte JSON gardé par KubeJS (en un ou plusieurs morceaux de 20 000 caractères). */
    static JsonObject kubejsJson(MinecraftServer s, String cle) {
        CompoundTag t = kubejsServeur(s);
        String txt;
        if (t.contains(cle + "_n")) {
            StringBuilder b = new StringBuilder();
            for (int k = 0; k < t.getInt(cle + "_n"); k++) b.append(t.getString(cle + "_" + k));
            txt = b.toString();
        } else txt = t.getString(cle);
        if (txt.isEmpty()) return null;
        JsonObject o = JsonParser.parseString(txt).getAsJsonObject();
        Jeu.LOG.info("[PlanetMC] Données « {} » reprises de KubeJS ({} caractères)", cle, txt.length());
        return o;
    }

    // ------------------------------------------------------------ kits déjà pris : { uuid: { kit: date en ms } }
    static JsonObject kits(MinecraftServer s) { return lire(s, "kits", Stock::importerKits); }

    static long kitPris(MinecraftServer s, UUID u, String kit) {
        JsonObject j = Jeu.obj(kits(s), u.toString());
        return j.has(kit) ? j.get(kit).getAsLong() : 0;
    }
    static void kitPrendre(MinecraftServer s, UUID u, String kit, long t) {
        JsonObject k = kits(s);
        if (!k.has(u.toString())) k.add(u.toString(), new JsonObject());
        k.getAsJsonObject(u.toString()).addProperty(kit, t);
        sale("kits");
    }

    private static JsonObject importerKits(MinecraftServer s) {
        JsonObject out = new JsonObject();
        Path dir = s.getWorldPath(LevelResource.PLAYER_DATA_DIR);
        if (!Files.isDirectory(dir)) return out;
        int n = 0;
        try (Stream<Path> l = Files.list(dir)) {
            for (Path f : (Iterable<Path>) l.filter(x -> x.getFileName().toString().endsWith(".dat"))::iterator) {
                try {
                    CompoundTag k = Moteur.Ici.M.lireNbt(f).getCompound("KubeJSPersistentData");
                    JsonObject j = new JsonObject();
                    for (String cle : k.getAllKeys()) {
                        if (!cle.startsWith("pmc_kit_")) continue;
                        try { j.addProperty(cle.substring(8), (long) Double.parseDouble(k.getString(cle))); } catch (NumberFormatException ignored) { }
                    }
                    if (j.size() > 0) { out.add(f.getFileName().toString().replace(".dat", ""), j); n++; }
                } catch (Exception ignored) { }
            }
        } catch (Exception e) { Jeu.LOG.warn("[PlanetMC] Lecture des joueurs impossible : {}", e.toString()); }
        if (n > 0) Jeu.LOG.info("[PlanetMC] Kits déjà pris repris de KubeJS pour {} joueur(s)", n);
        return out;
    }

    private Stock() {}
}
