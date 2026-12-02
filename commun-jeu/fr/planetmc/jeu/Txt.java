package fr.planetmc.jeu;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * Textes du jeu au format JSON de Minecraft ({text, color, bold…}), comme dans les anciens scripts KubeJS :
 * les messages gardés pour plus tard (joueur absent) restent du JSON, et le même code marche en 1.20.1 et 1.21.1.
 */
final class Txt {
    /** Morceau de texte coloré. */
    static JsonObject t(String s, String couleur) {
        JsonObject o = new JsonObject();
        o.addProperty("text", s);
        if (couleur != null) o.addProperty("color", couleur);
        return o;
    }
    /** Morceau en gras. */
    static JsonObject g(String s, String couleur) { JsonObject o = t(s, couleur); o.addProperty("bold", true); return o; }
    static JsonObject souligne(JsonObject o) { o.addProperty("underlined", true); return o; }
    /** Lien qui lance une commande. */
    static JsonObject clic(String s, String couleur, String cmd) {
        JsonObject o = souligne(t(s, couleur)), c = new JsonObject();
        c.addProperty("action", "run_command"); c.addProperty("value", cmd);
        o.add("clickEvent", c);
        return o;
    }
    static JsonObject copier(String s, String couleur, String valeur) {
        JsonObject o = souligne(t(s, couleur)), c = new JsonObject();
        c.addProperty("action", "copy_to_clipboard"); c.addProperty("value", valeur);
        o.add("clickEvent", c);
        return bulle(o, "Clique pour copier");
    }
    static JsonObject bulle(JsonObject o, String texte) {
        JsonObject h = new JsonObject();
        h.addProperty("action", "show_text"); h.addProperty("contents", texte);
        o.add("hoverEvent", h);
        return o;
    }
    /** Liste de morceaux : ["", a, b, …] (le premier élément vide évite que le style du premier déteigne sur les autres). */
    static JsonArray l(JsonObject... morceaux) {
        JsonArray a = new JsonArray();
        a.add("");
        for (JsonObject m : morceaux) a.add(m);
        return a;
    }

    static Component c(MinecraftServer s, JsonElement j) {
        try { return Moteur.Ici.M.texte(s, j.toString()); } catch (Exception e) { return Component.literal(j.toString()); }
    }
    static void dit(ServerPlayer p, JsonElement j) { p.sendSystemMessage(c(p.server, j)); }
    static void tous(MinecraftServer s, JsonElement j) { s.getPlayerList().broadcastSystemMessage(c(s, j), false); }

    // ---- noms et descriptions des objets des menus : pas d'italique, description grise par défaut
    static Component nom(MinecraftServer s, JsonObject o) {
        JsonObject x = o.deepCopy();
        if (!x.has("italic")) x.addProperty("italic", false);
        return c(s, x);
    }
    static List<Component> lignes(MinecraftServer s, List<?> lignes) {
        List<Component> l = new ArrayList<>();
        if (lignes == null) return l;
        for (Object o : lignes) {
            JsonObject x = o instanceof JsonObject j ? j.deepCopy() : t(String.valueOf(o), null);
            if (!x.has("italic")) x.addProperty("italic", false);
            if (!x.has("color")) x.addProperty("color", "gray");
            l.add(c(s, x));
        }
        return l;
    }

    private Txt() {}
}
