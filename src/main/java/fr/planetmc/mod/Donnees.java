package fr.planetmc.mod;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Données PlanetMC du serveur, lues dans le script KubeJS écrit par le panneau
 * (kubejs/server_scripts/planetmc_panneau.js, ligne « const PMC = {...}; ») : kits, grades, box.
 * Les règles des kits (accès, délai) sont les mêmes que dans le script KubeJS.
 */
public final class Donnees {
    private static JsonObject pmc = null;
    private static long lu = -1;

    static JsonObject pmc(MinecraftServer serveur) {
        // menus en Java (jeu.json) : plus de script KubeJS
        JsonObject j = fr.planetmc.jeu.Jeu.menus();
        if (j.size() > 0) return j;
        try {
            Path f = serveur.getServerDirectory().resolve("kubejs").resolve("server_scripts").resolve("planetmc_panneau.js");
            if (!Files.exists(f)) return new JsonObject();
            long t = Files.getLastModifiedTime(f).toMillis();
            if (pmc == null || t != lu) {
                for (String l : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                    if (l.startsWith("const PMC = ")) {
                        String json = l.substring("const PMC = ".length()).trim();
                        if (json.endsWith(";")) json = json.substring(0, json.length() - 1);
                        pmc = JsonParser.parseString(json).getAsJsonObject();
                        lu = t;
                        break;
                    }
                }
            }
        } catch (Exception e) {
            PlanetMC.LOGGER.warn("Lecture des données PlanetMC impossible : {}", e.toString());
        }
        return pmc == null ? new JsonObject() : pmc;
    }

    private static JsonObject obj(JsonObject o, String k) { return o.has(k) && o.get(k).isJsonObject() ? o.getAsJsonObject(k) : new JsonObject(); }
    private static JsonArray arr(JsonObject o, String k) { return o.has(k) && o.get(k).isJsonArray() ? o.getAsJsonArray(k) : new JsonArray(); }
    private static String str(JsonObject o, String k, String def) { return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : def; }

    /** Grade affiché du joueur (tag pmc_g_<grade> posé par le panneau). */
    static JsonObject grade(ServerPlayer p, JsonObject d) {
        JsonObject grades = obj(d, "grades"), meilleur = null;
        for (String id : grades.keySet()) {
            JsonObject g = grades.getAsJsonObject(id);
            if (p.getTags().contains("pmc_g_" + id)) meilleur = g;
        }
        if (meilleur == null) for (String id : grades.keySet()) if (obj(grades, id).has("tous") && obj(grades, id).get("tous").getAsBoolean()) meilleur = obj(grades, id);
        return meilleur == null ? new JsonObject() : meilleur;
    }

    /** Clés de box dans l'inventaire (objets avec custom_data pmc_cle). */
    static int cles(ServerPlayer p, String type) {
        int n = 0;
        for (ItemStack s : p.getInventory().items) {
            if (s.isEmpty()) continue;
            CustomData cd = s.get(DataComponents.CUSTOM_DATA);
            if (cd != null && type.equals(cd.copyTag().getString("pmc_cle"))) n += s.getCount();
        }
        return n;
    }

    // ---- kits : mêmes règles que pmcKitAcces / pmcKitReste du script KubeJS
    static boolean acces(ServerPlayer p, JsonObject kit, JsonObject d) {
        JsonObject grades = obj(d, "grades");
        for (JsonElement g : arr(kit, "grades")) {
            JsonObject gr = obj(grades, g.getAsString());
            if (gr.has("tous") && gr.get("tous").getAsBoolean()) return true;
        }
        if (p.hasPermissions(2)) return true;
        for (JsonElement g : arr(kit, "grades")) if (p.getTags().contains("pmc_g_" + g.getAsString())) return true;
        return false;
    }

    /** 0 = disponible, -1 = déjà pris (kit unique), sinon millisecondes restantes. */
    static long reste(ServerPlayer p, JsonObject kit) {
        if (fr.planetmc.jeu.Jeu.menusJava()) return fr.planetmc.jeu.Jeu.kitReste(p, kit);
        String v = p.getPersistentData().getString("pmc_kit_" + str(kit, "id", ""));
        long t;
        try { t = v.isEmpty() ? 0 : (long) Double.parseDouble(v); } catch (NumberFormatException e) { t = 0; }
        if (t == 0) return 0;
        double delai = kit.has("delai") ? kit.get("delai").getAsDouble() : 0;
        if (delai <= 0) return -1;
        return Math.max(0, t + (long) (delai * 3600000L) - System.currentTimeMillis());
    }

    static String gradesTexte(JsonObject kit, JsonObject d) {
        JsonObject grades = obj(d, "grades");
        StringBuilder b = new StringBuilder();
        for (JsonElement g : arr(kit, "grades")) {
            if (b.length() > 0) b.append(", ");
            b.append(str(obj(grades, g.getAsString()), "nom", g.getAsString()));
        }
        return b.length() == 0 ? "personne" : b.toString();
    }

    static String duree(long ms) {
        long m = Math.round(ms / 60000.0);
        if (m < 60) return m + " min";
        long h = Math.round(m / 60.0);
        if (h < 48) return h + " h";
        return Math.round(h / 24.0) + " jours";
    }

    static String frequence(JsonObject kit) {
        double delai = kit.has("delai") ? kit.get("delai").getAsDouble() : 0;
        if (delai <= 0) return "Une seule fois par joueur";
        if (delai == 24) return "Chaque jour";
        if (delai == 168) return "Chaque semaine";
        String d = duree((long) (delai * 3600000L));
        return (d.endsWith("jours") ? "Tous les " : "Toutes les ") + d;
    }

    /** JSON envoyé au client pour l'écran des kits. */
    static String kitsJson(ServerPlayer p) {
        JsonObject d = pmc(p.server), out = new JsonObject();
        JsonArray liste = new JsonArray();
        for (JsonElement e : arr(d, "kits")) {
            JsonObject k = e.getAsJsonObject(), o = new JsonObject();
            boolean a = acces(p, k, d);
            o.addProperty("id", str(k, "id", ""));
            o.addProperty("nom", str(k, "nom", "Kit"));
            o.addProperty("frequence", frequence(k));
            o.addProperty("grades", gradesTexte(k, d));
            o.addProperty("acces", a);
            long r = a ? reste(p, k) : 0;
            o.addProperty("reste", r);
            o.addProperty("resteTexte", r > 0 ? duree(r) : "");
            JsonArray items = new JsonArray();
            for (JsonElement ie : arr(k, "items")) {
                JsonObject it = ie.getAsJsonObject(), x = new JsonObject();
                x.addProperty("give", str(it, "give", "minecraft:barrier"));
                x.addProperty("n", it.has("n") ? it.get("n").getAsInt() : 1);
                x.addProperty("nom", str(it, "nom", ""));
                items.add(x);
            }
            o.add("items", items);
            liste.add(o);
        }
        out.add("kits", liste);
        return out.toString();
    }

    /** JSON de l'écran des box : chaque box, ses clés dans l'inventaire et les chances de chaque lot. */
    static String boxesJson(ServerPlayer p) {
        JsonObject d = pmc(p.server), boxes = obj(d, "boxes"), out = new JsonObject();
        java.util.Map<String, JsonObject> auras = new java.util.HashMap<>();
        for (JsonElement e : arr(d, "auras")) auras.put(str(e.getAsJsonObject(), "id", ""), e.getAsJsonObject());
        JsonArray liste = new JsonArray();
        for (String t : boxes.keySet()) {
            JsonObject b = obj(boxes, t), o = new JsonObject();
            o.addProperty("type", t);
            o.addProperty("nom", str(b, "nom", t));
            o.addProperty("couleur", str(b, "couleur", "white"));
            o.addProperty("cle", str(b, "cle", "Clé"));
            o.addProperty("n", cles(p, t));
            double total = 0;
            for (JsonElement e : arr(b, "loot")) total += e.getAsJsonObject().has("poids") ? e.getAsJsonObject().get("poids").getAsDouble() : 0;
            java.util.List<JsonObject> lots = new java.util.ArrayList<>();
            for (JsonElement e : arr(b, "loot")) {
                JsonObject l = e.getAsJsonObject(), x = new JsonObject();
                double poids = l.has("poids") ? l.get("poids").getAsDouble() : 0;
                if (l.has("aura")) {
                    JsonObject a = auras.getOrDefault(str(l, "aura", ""), new JsonObject());
                    x.addProperty("nom", "✨ " + str(a, "nom", str(l, "aura", "")));
                    x.addProperty("icone", str(a, "icone", "minecraft:firework_star"));
                } else if (l.has("kit")) {
                    x.addProperty("nom", "Kit « " + str(l, "kit", "") + " »");
                    x.addProperty("icone", "minecraft:chest");
                } else {
                    String item = str(l, "item", "minecraft:barrier");
                    int min = l.has("min") ? l.get("min").getAsInt() : 1, max = l.has("max") ? l.get("max").getAsInt() : min;
                    x.addProperty("objet", item);
                    x.addProperty("quantite", min == max ? (min > 1 ? "×" + min : "") : "×" + min + "-" + max);
                    x.addProperty("icone", item);
                }
                double pct = total > 0 ? poids * 100 / total : 0;
                x.addProperty("pct", (pct < 1 ? String.format("%.2f", pct) : String.format("%.1f", pct)).replace('.', ',') + " %");
                x.addProperty("poids", poids);
                lots.add(x);
            }
            lots.sort((a, c) -> Double.compare(c.get("poids").getAsDouble(), a.get("poids").getAsDouble()));
            JsonArray la = new JsonArray();
            lots.forEach(la::add);
            o.add("lots", la);
            liste.add(o);
        }
        out.add("boxes", liste);
        return out.toString();
    }

    static boolean boxExiste(MinecraftServer s, String type) { return obj(pmc(s), "boxes").has(type); }

    /** Objets « clé de box » à donner (commande give), par type de box. */
    static JsonObject clesGive(MinecraftServer s) { return obj(pmc(s), "clesGive"); }

    /** Profil d'un joueur écrit par le panneau (votes, série, temps de jeu) : stockage planetmc:profils. */
    static JsonObject profil(MinecraftServer s, String pseudo) {
        try {
            String json = s.getCommandStorage().get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("planetmc", "profils")).getString("json");
            if (!json.isEmpty()) {
                JsonObject o = JsonParser.parseString(json).getAsJsonObject();
                String k = pseudo.toLowerCase();
                if (o.has(k)) return o.getAsJsonObject(k);
            }
        } catch (Exception ignored) { }
        return null;
    }

    /** JSON envoyé au client pour le menu principal. */
    static String menuJson(ServerPlayer p) {
        JsonObject d = pmc(p.server), out = new JsonObject(), g = grade(p, d);
        out.addProperty("grade", str(g, "nom", "Joueur"));
        out.addProperty("couleurGrade", str(g, "couleur", "gray"));
        JsonArray cles = new JsonArray();
        JsonObject boxes = obj(d, "boxes");
        int total = 0;
        for (String t : boxes.keySet()) {
            JsonObject b = obj(boxes, t), c = new JsonObject();
            int n = cles(p, t);
            total += n;
            c.addProperty("nom", str(b, "cle", t));
            c.addProperty("couleur", str(b, "couleur", "white"));
            c.addProperty("n", n);
            c.addProperty("id", t);
            c.addProperty("box", str(b, "nom", t));
            cles.add(c);
        }
        out.add("cles", cles);
        out.addProperty("totalCles", total);
        int dispo = 0;
        for (JsonElement e : arr(d, "kits")) {
            JsonObject k = e.getAsJsonObject();
            if (acces(p, k, d) && reste(p, k) == 0) dispo++;
        }
        out.addProperty("kitsDispo", dispo);
        out.addProperty("staff", Serveur.estStaff(p));
        out.addProperty("fondateur", Serveur.estFondateur(p));
        out.addProperty("cadeau", Progression.cadeauDispo(p));
        out.addProperty("passPrendre", Progression.aPrendre(p));
        out.addProperty("palier", Progression.palier(p));
        out.addProperty("evenement", Evenements.enCoursTexte());
        out.addProperty("dansArene", p.level().dimension() == Evenements.ARENE);
        out.addProperty("donnees", d.size() > 0);
        return out.toString();
    }

    private Donnees() {}
}
