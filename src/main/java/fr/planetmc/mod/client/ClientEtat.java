package fr.planetmc.mod.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.planetmc.mod.Reseau;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Ce que le client sait : cosmétiques portés, émotes en cours, barre d'infos, préférences. */
public final class ClientEtat {
    private static Map<UUID, JsonObject> portes = new HashMap<>();
    private static final Map<UUID, Object[]> emotes = new HashMap<>();   // joueur -> { texte, heure de début }
    private static JsonObject infos = null;
    private static Boolean barre = null;

    public static void recevoir(Reseau.Portes p) {
        Map<UUID, JsonObject> m = new HashMap<>();
        try {
            JsonObject o = JsonParser.parseString(p.json()).getAsJsonObject();
            for (String k : o.keySet()) m.put(UUID.fromString(k), o.getAsJsonObject(k));
        } catch (Exception ignored) { }
        portes = m;
    }

    /** Identifiant du cosmétique porté dans un emplacement (« aura », « cape »…), ou null. */
    public static String porte(UUID joueur, String emplacement) {
        JsonObject o = portes.get(joueur);
        return o != null && o.has(emplacement) ? o.get(emplacement).getAsString() : null;
    }

    public static void emote(Reseau.Emote e) {
        String t = fr.planetmc.mod.Cosmetiques.texteEmote(e.emote());
        if (t != null) emotes.put(e.joueur(), new Object[] { t, System.currentTimeMillis() });
    }

    /** Émote en cours (texte, âge en ms) ou null. */
    public static Object[] emote(UUID joueur) {
        Object[] e = emotes.get(joueur);
        if (e == null) return null;
        long age = System.currentTimeMillis() - (Long) e[1];
        if (age > 3500) { emotes.remove(joueur); return null; }
        return new Object[] { e[0], age };
    }

    public static void infos(Reseau.Infos i) {
        try { infos = JsonParser.parseString(i.json()).getAsJsonObject(); } catch (Exception ignored) { }
        if (infos != null && infos.has("serveur")) DiscordRpc.maj(infos.get("serveur").getAsString());
    }

    public static JsonObject infos() { return infos; }

    public static void notif(Reseau.Notif n) {
        Minecraft.getInstance().getToasts().addToast(new PlanetToast(n.titre(), n.texte(), n.icone()));
    }

    public static void ouvrirEcran(Reseau.Ecran e) {
        JsonObject d;
        try { d = JsonParser.parseString(e.json()).getAsJsonObject(); } catch (Exception ex) { return; }
        Minecraft mc = Minecraft.getInstance();
        switch (e.nom()) {
            case "menu" -> mc.setScreen(new MenuScreen(d));
            case "kits" -> mc.setScreen(new KitsScreen(d, 0));
            case "moderation" -> mc.setScreen(new ModerationScreen(d));
            case "cosmetiques" -> mc.setScreen(new CosmetiquesScreen(d));
            case "serveurs" -> mc.setScreen(new ServeursScreen(d));
            case "profil" -> mc.setScreen(new ProfilScreen(d));
            case "quetes" -> mc.setScreen(new QuetesScreen(d));
            case "signaler" -> mc.setScreen(new SignalerScreen(d));
            case "boxes" -> mc.setScreen(new BoxesScreen(d));
            case "cadeau" -> mc.setScreen(new CadeauScreen(d));
            case "succes" -> mc.setScreen(new SuccesScreen(d));
            case "pass" -> mc.setScreen(new PassScreen(d));
            case "amis" -> mc.setScreen(new AmisScreen(d));
            case "enchants" -> mc.setScreen(new EnchantsScreen(d));
            default -> { }
        }
    }

    // ---- préférence : barre d'infos affichée ou non (fichier config/planetmc-client.txt)
    private static Path fichier() { return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("planetmc-client.txt"); }

    public static boolean barre() {
        if (barre == null) {
            try { barre = !Files.exists(fichier()) || !Files.readString(fichier()).contains("barre=non"); } catch (IOException ex) { barre = true; }
        }
        return barre;
    }

    public static void barre(boolean v) {
        barre = v;
        try { Files.createDirectories(fichier().getParent()); Files.writeString(fichier(), "barre=" + (v ? "oui" : "non") + "\n"); } catch (IOException ignored) { }
    }

    /** Déconnexion : on oublie tout. */
    public static void vider() { portes = new HashMap<>(); emotes.clear(); infos = null; DiscordRpc.maj(null); }

    private ClientEtat() {}
}
