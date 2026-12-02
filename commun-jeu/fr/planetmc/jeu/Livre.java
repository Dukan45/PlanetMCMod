package fr.planetmc.jeu;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Livre « Menu PlanetMC » des serveurs sans KubeJS : donné à l'arrivée, rendu après une mort ou une déconnexion, infos à jour. */
final class Livre {
    private static final Map<UUID, String> DERNIER = new HashMap<>();

    static void oublier() { DERNIER.clear(); }
    static void deconnexion(UUID u) { DERNIER.remove(u); }
    static Moteur M() { return Moteur.Ici.M; }

    private static ItemStack neuf(MinecraftServer s) { return M().objet(s, Jeu.txt(Jeu.D, "livre"), 1); }
    private static boolean estLivre(ItemStack st) { return !st.isEmpty() && !M().donnee(st, "pmc_livre").isEmpty(); }
    private static boolean aLivre(ServerPlayer p) {
        for (ItemStack st : p.getInventory().items) if (estLivre(st)) return true;
        return estLivre(p.getOffhandItem());
    }

    static void boucle(ServerPlayer p) {
        if (!p.isAlive()) return;
        if (!p.getTags().contains("pmc_livre_ok") && M().score(p, "pmc_livre_ok") != 1) {
            verifier(p);
            p.addTag("pmc_livre_ok");
            Jeu.dire(p, Jeu.t("📖 ", "gold").append(Component.literal("Voici ton Menu PlanetMC ! ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
                .append(Jeu.t("Prends le livre en main et fais clic droit pour l'ouvrir.", "yellow")));
        }
        if (M().score(p, "pmc_quit") >= 1) { M().score(p, "pmc_quit", 0); verifier(p); }
        if (M().score(p, "pmc_mort") >= 1) { M().score(p, "pmc_mort", 0); verifier(p); }
        if (M().score(p, "pmc_livre_u") >= 1) {   // après lecture : un exemplaire neuf, pour des infos à jour à la prochaine ouverture
            M().score(p, "pmc_livre_u", 0);
            if (estLivre(p.getMainHandItem())) p.setItemInHand(InteractionHand.MAIN_HAND, neuf(p.server));
            else if (estLivre(p.getOffhandItem())) p.setItemInHand(InteractionHand.OFF_HAND, neuf(p.server));
        }
        if (estLivre(p.getMainHandItem()) || estLivre(p.getOffhandItem())) infos(p);
    }

    static void verifier(ServerPlayer p) {
        if (aLivre(p)) return;
        ItemStack l = neuf(p.server);
        if (!p.getInventory().add(l)) p.drop(l, false);
        infos(p);
    }

    static void menu(ServerPlayer p) {
        verifier(p);
        Jeu.dire(p, Jeu.t("📖 ", "gold").append(Jeu.t("Ton menu PlanetMC est le livre « Menu PlanetMC » : ", "gold")).append(Jeu.t("prends-le en main et fais clic droit.", "yellow")));
    }

    private static String json(String texte, String couleur, boolean gras, boolean italique) {
        JsonObject o = new JsonObject();
        o.addProperty("text", texte);
        o.addProperty("color", couleur);
        if (gras) o.addProperty("bold", true);
        if (italique) o.addProperty("italic", true);
        return o.toString();
    }

    /** Valeurs affichées dans le livre (scores lus au moment où il est ouvert). */
    private static void infos(ServerPlayer p) {
        StringBuilder etat = new StringBuilder();
        int tot = 0;
        for (JsonElement e : Jeu.arr(Jeu.D, "boxes")) {
            String t = Jeu.txt(e.getAsJsonObject(), "id");
            int n = Boxes.cles(p, t);
            tot += n;
            etat.append(t).append('=').append(n).append(';');
        }
        int aura = M().score(p, "pmc_aura");
        etat.append("aura=").append(aura).append(';');
        for (JsonElement e : Jeu.arr(Jeu.D, "auras")) etat.append(p.getTags().contains("pmc_a_" + Jeu.txt(e.getAsJsonObject(), "id")) ? '1' : '0');
        if (etat.toString().equals(DERNIER.get(p.getUUID()))) return;
        DERNIER.put(p.getUUID(), etat.toString());
        for (JsonElement e : Jeu.arr(Jeu.D, "boxes")) { String t = Jeu.txt(e.getAsJsonObject(), "id"); M().score(p, "pmc_cle_" + t, Boxes.cles(p, t)); }
        M().score(p, "pmc_cle_tot", tot);
        if (!Jeu.oui(Jeu.D, "livreFormats")) return;
        String nom = p.getGameProfile().getName();
        if (!M().aScore(p, "pmc_aura")) M().score(p, "pmc_aura", 0);
        JsonObject a = Jeu.AURAS.get(aura);
        Jeu.serveur(p.server, "scoreboard players display numberformat " + nom + " pmc_aura fixed "
            + (a == null ? json("aucune", "#7a7466", false, true) : json(Jeu.txt(a, "nom"), "#6a1b9a", true, false)));
        int n = 0;
        for (JsonElement e : Jeu.arr(Jeu.D, "auras")) {
            boolean ok = p.getTags().contains("pmc_a_" + Jeu.txt(e.getAsJsonObject(), "id"));
            if (!M().aScore(p, "pmc_av_" + n)) M().score(p, "pmc_av_" + n, 0);
            Jeu.serveur(p.server, "scoreboard players display numberformat " + nom + " pmc_av_" + n + " fixed " + (ok ? json("✔ ", "#2e7d32", false, false) : json("✖ ", "#b0aaa0", false, false)));
            n++;
        }
    }

    private Livre() {}
}
