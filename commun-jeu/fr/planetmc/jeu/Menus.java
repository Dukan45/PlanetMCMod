package fr.planetmc.jeu;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Menus coffre PlanetMC (autrefois le script KubeJS du panneau) : menu principal, box et aperçu des lots, roulette,
 * cosmétiques, kits. Données : « menus » dans config/planetmc/jeu.json (même contenu que l'ancien objet PMC du script).
 */
final class Menus {
    private static final Random R = new Random();
    private static final int[] DELAIS = { 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 5, 5, 6, 7, 8, 10, 12 };

    static JsonObject P() { return Jeu.obj(Jeu.D, "menus"); }
    static JsonObject boxes() { return Jeu.obj(P(), "boxes"); }
    static JsonArray auras() { return Jeu.arr(P(), "auras"); }
    static boolean fond() { return Jeu.oui(P(), "fond"); }
    static boolean ancien() { return Jeu.oui(P(), "ancien"); }
    static String nomJ(ServerPlayer p) { return p.getGameProfile().getName(); }

    // ------------------------------------------------------------ petits outils (mêmes règles que l'ancien script)
    static JsonObject aura(String id) {
        for (JsonElement e : auras()) if (Jeu.txt(e.getAsJsonObject(), "id").equals(id)) return e.getAsJsonObject();
        return null;
    }
    static boolean tag(ServerPlayer p, String t) { return p.getTags().contains(t); }
    static int cles(ServerPlayer p, String type) { return Boxes.cles(p, type); }
    static int clesTotal(ServerPlayer p) { int n = 0; for (String t : boxes().keySet()) n += cles(p, t); return n; }
    static String nomFr(String id) {
        String b = id.contains(":") ? id.substring(id.lastIndexOf(':') + 1) : id;
        b = b.split("[\\[{]")[0].replace('_', ' ');
        return b.isEmpty() ? id : Character.toUpperCase(b.charAt(0)) + b.substring(1);
    }
    static double total(JsonObject box) { double t = 0; for (JsonElement e : Jeu.arr(box, "loot")) t += Jeu.nb(e.getAsJsonObject(), "poids", 0); return t; }
    static String pct(JsonObject box, JsonObject l) {
        double t = total(box);
        return String.format(Locale.ROOT, "%.1f", t > 0 ? Jeu.nb(l, "poids", 0) * 100 / t : 0).replace('.', ',') + " %";
    }
    static JsonObject tirer(JsonObject box) {
        JsonArray loot = Jeu.arr(box, "loot");
        double r = R.nextDouble() * total(box);
        for (JsonElement e : loot) { r -= Jeu.nb(e.getAsJsonObject(), "poids", 0); if (r < 0) return e.getAsJsonObject(); }
        return loot.size() > 0 ? loot.get(loot.size() - 1).getAsJsonObject() : new JsonObject();
    }
    static String nomLot(JsonObject l) {
        if (l.has("aura")) { JsonObject a = aura(Jeu.txt(l, "aura")); return "Aura " + (a != null ? Jeu.txt(a, "nom") : Jeu.txt(l, "aura")); }
        if (l.has("kit")) return "Kit " + Jeu.txt(l, "kit");
        return nomFr(Jeu.txt(l, "item"));
    }
    static int min(JsonObject l) { return (int) Jeu.nb(l, "min", 1); }
    static int max(JsonObject l) { return (int) Math.max(min(l), Jeu.nb(l, "max", min(l))); }

    static ItemStack icone(MinecraftServer s, JsonObject l, int n, List<?> lore, boolean brille) {
        if (l.has("aura")) {
            JsonObject a = aura(Jeu.txt(l, "aura"));
            return Gui.objet(s, a != null ? Jeu.txt(a, "icone") : "minecraft:firework_star", 1, Txt.t("✨ " + nomLot(l), "aqua"), lore, true);
        }
        if (l.has("kit")) return Gui.objet(s, "minecraft:chest", 1, Txt.t("🎁 " + nomLot(l), "gold"), lore, true);
        String id = Jeu.txt(l, "item");
        ItemStack st;
        try { st = Gui.M().objet(s, id, Math.max(1, n > 0 ? n : min(l))); } catch (Exception e) { st = ItemStack.EMPTY; }
        if (st.isEmpty()) return Gui.objet(s, "minecraft:barrier", 1, Txt.t(id, "red"), List.of("Objet introuvable sur ce serveur"), false);
        if (lore != null && !lore.isEmpty()) Gui.M().lore(st, Txt.lignes(s, lore), true);
        if (brille) Gui.M().brille(st);
        return st;
    }

    static void son(ServerPlayer p, String son, double pitch) {
        Jeu.serveur(p.server, String.format(Locale.ROOT, "execute as %s at @s run playsound %s master @s ~ ~ ~ 0.8 %.2f", nomJ(p), son, pitch));
    }
    static boolean enLigne(ServerPlayer p) { return !p.hasDisconnected() && p.server.getPlayerList().getPlayer(p.getUUID()) == p; }
    /** Commandes /box, /vote… et actions des box (même chemin que les clics sur les coffres). */
    static void fn(ServerPlayer p, String f) { Jeu.action(p, f); }
    static Runnable fermerPuis(ServerPlayer p, String f) { return () -> { Gui.fermer(p); fn(p, f); }; }

    // ------------------------------------------------------------ roulette (tirage d'une box, en menu coffre)
    private static final class Tirage { int pas = 0; boolean fini = false, ferme = false; Gui.Ecran gui; }
    static final Map<UUID, Tirage> TIRAGES = new HashMap<>();

    /** La clé a déjà été prise (Boxes.ouvrir). */
    static void roulette(ServerPlayer p, String type) {
        JsonObject box = Jeu.obj(boxes(), type);
        if (Jeu.arr(box, "loot").size() == 0) return;
        MinecraftServer s = p.server;
        String nomJ = nomJ(p);
        p.addTag("pmc_tirage");
        JsonObject gagne = tirer(box);
        int qte = gagne.has("item") ? min(gagne) + R.nextInt(max(gagne) - min(gagne) + 1) : 1;
        int etapes = DELAIS.length;
        List<ItemStack> bande = new ArrayList<>();
        for (int k = 0; k < etapes + 9; k++) { JsonObject l = tirer(box); bande.add(icone(s, l, l.has("item") ? max(l) : 1, null, false)); }
        bande.set(etapes + 4, icone(s, gagne, qte, null, false));
        Tirage etat = new Tirage();
        TIRAGES.put(p.getUUID(), etat);
        String vitre = Jeu.txt(box, "vitre").isEmpty() ? "white" : Jeu.txt(box, "vitre");

        Runnable[] finir = new Runnable[1];
        java.util.function.BiConsumer<Gui.Ecran, Boolean> dessiner = (gui, gagnant) -> {
            if (fond()) {   // écran dessiné : seule la bande d'objets bouge
                for (int x = 0; x < 9; x++) gui.objet(x, 1, bande.get(etat.pas + x).copy());
                if (gagnant) {
                    ItemStack et = Gui.objet(s, "minecraft:nether_star", 1, Txt.g("🎉 Gagné !", "yellow"), null, true);
                    gui.objet(4, 0, et); gui.objet(4, 2, et.copy());
                }
                return;
            }
            for (int x = 0; x < 9; x++) {
                ItemStack v = Gui.vitre(s, gagnant ? "lime" : vitre);
                gui.objet(x, 0, v); gui.objet(x, 2, v.copy());
                gui.objet(x, 1, bande.get(etat.pas + x).copy());
            }
            gui.objet(4, 0, Gui.objet(s, gagnant ? "minecraft:nether_star" : "minecraft:hopper", 1, Txt.g(gagnant ? "🎉 Gagné !" : "▼", "yellow")));
            gui.objet(4, 2, Gui.objet(s, gagnant ? "minecraft:nether_star" : "minecraft:end_rod", 1, Txt.g(gagnant ? "🎉 Gagné !" : "▲", "yellow")));
        };
        finir[0] = () -> {
            if (etat.fini) return;
            etat.fini = true;
            etat.pas = etapes;
            TIRAGES.remove(p.getUUID());
            p.removeTag("pmc_tirage");
            if (!enLigne(p)) return;   // déconnecté : impossible de donner le lot
            if (!etat.ferme && etat.gui != null) dessiner.accept(etat.gui, true);
            son(p, "minecraft:entity.player.levelup", 1);
            son(p, "minecraft:entity.firework_rocket.twinkle", 1);
            Jeu.serveur(s, "execute at " + nomJ + " run particle minecraft:totem_of_undying ~ ~1 ~ 0.5 0.8 0.5 0.4 40");
            if (gagne.has("aura")) {
                String id = Jeu.txt(gagne, "aura");
                JsonObject a = aura(id);
                String nom = a != null ? Jeu.txt(a, "nom") : id;
                if (tag(p, "pmc_a_" + id)) Txt.dit(p, Txt.l(Txt.t("✨ Aura " + nom + " : tu l'avais déjà ! ", "aqua"), Txt.t("Pas de chance cette fois.", "gray")));
                else {
                    p.addTag("pmc_a_" + id);
                    Txt.dit(p, Txt.l(Txt.g("✨ Nouvelle aura débloquée : ", "aqua"), Txt.t(nom, "yellow"), Txt.t("  ", null), Txt.clic("[Mes cosmétiques]", "gold", "/cosmetiques")));
                }
            } else if (gagne.has("kit")) {
                Jeu.serveur(s, "kit give " + nomJ + " " + Jeu.txt(gagne, "kit"));
                Txt.dit(p, Txt.l(Txt.g("🎉 Tu as gagné le kit ", "gold"), Txt.t(Jeu.txt(gagne, "kit"), "yellow"), Txt.t(" !", "gold")));
            } else {
                // directement dans l'inventaire (au sol s'il est plein) : le lot ne peut pas se perdre
                int reste = qte;
                try {
                    while (reste > 0) {
                        ItemStack st = Gui.M().objet(s, Jeu.txt(gagne, "item"), 1);
                        int n = Math.min(reste, st.getMaxStackSize());
                        st.setCount(n);
                        reste -= n;
                        if (!p.getInventory().add(st)) p.drop(st, false);
                    }
                } catch (Exception e) {
                    Jeu.LOG.warn("[PlanetMC] Lot {} : {} ; remis par /give", Jeu.txt(gagne, "item"), e.toString());
                    if (reste > 0) Jeu.serveur(s, "give " + nomJ + " " + Jeu.txt(gagne, "item") + " " + reste);
                }
                p.containerMenu.broadcastChanges();
                Txt.dit(p, Txt.l(Txt.g("🎉 Tu as gagné : ", "gold"), Txt.t(nomLot(gagne) + " ×" + qte, "yellow")));
            }
            Jeu.LOG.info("[PlanetMC] Tirage {} : {} gagne {}", type, nomJ, gagne.has("item") ? qte + " × " + Jeu.txt(gagne, "item") : nomLot(gagne));
            if (Jeu.oui(box, "annonce")) {
                String c = Jeu.txt(box, "couleur");
                Txt.tous(s, Txt.l(Txt.t("🌟 ", c), Txt.t(nomJ, "yellow"), Txt.t(" a gagné ", c), Txt.t(nomLot(gagne) + (gagne.has("item") ? " ×" + qte : ""), "gold"),
                    Txt.t(" dans la " + Jeu.txt(box, "nom").toLowerCase(Locale.ROOT) + " !", c)));
            }
            Jeu.plusTard(50, () -> { if (enLigne(p) && !etat.ferme && p.containerMenu != p.inventoryMenu) Gui.fermer(p); });
        };
        Runnable[] avancer = new Runnable[1];
        avancer[0] = () -> {
            if (etat.fini) return;
            if (!enLigne(p) || etat.pas >= etapes) { finir[0].run(); return; }
            etat.pas++;
            if (!etat.ferme && etat.gui != null) { dessiner.accept(etat.gui, false); son(p, "minecraft:block.note_block.hat", 0.6 + etat.pas * 0.04); }
            if (etat.pas >= etapes) Jeu.plusTard(8, finir[0]);
            else Jeu.plusTard(DELAIS[etat.pas], avancer[0]);
        };
        Component titre = fond() ? Gui.titreEcran(s, "roulette") : Txt.c(s, Txt.t("📦 " + Jeu.txt(box, "nom"), "dark_gray"));
        Gui.ouvrir(p, titre, 3, gui -> {
            etat.gui = gui;
            dessiner.accept(gui, false);
            // fermer le menu ne fait pas perdre le lot : le tirage se termine tout de suite
            gui.ferme = () -> { etat.ferme = true; if (!etat.fini) Jeu.plusTard(1, finir[0]); };
        });
        Jeu.plusTard(DELAIS[0], avancer[0]);
    }

    /** Déconnexion pendant un tirage : le lot n'est pas perdu pour rien, le tirage est simplement arrêté. */
    static void deconnexion(ServerPlayer p) { TIRAGES.remove(p.getUUID()); p.removeTag("pmc_tirage"); }

    // ------------------------------------------------------------ aperçu d'une box (clic gauche sur le coffre)
    static void apercu(ServerPlayer p, String type) {
        JsonObject box = Jeu.obj(boxes(), type);
        if (!boxes().has(type)) return;
        MinecraftServer s = p.server;
        JsonArray loot = Jeu.arr(box, "loot");
        int lignes = (loot.size() + 6) / 7;
        int rows = Math.max(3, Math.min(6, lignes + 2));
        String cle = Jeu.txt(box, "cle").toLowerCase(Locale.ROOT);
        Component titre = fond() ? Gui.titreEcran(s, "apercu_" + rows) : Txt.c(s, Txt.t("📦 " + Jeu.txt(box, "nom") + " : lots possibles", "dark_gray"));
        Gui.ouvrir(p, titre, rows, gui -> {
            int n = cles(p, type);
            List<Object> loreLancer = List.of(n > 0 ? "Tu as " + n + " " + cle + (n > 1 ? "s" : "") : "Il te faut une " + cle, "Les clés se gagnent en votant : /vote");
            if (fond()) {
                Gui.bouton(s, gui, 0, rows - 1, 3, 1, Txt.t("◀ Toutes les box", "yellow"), null, () -> boxesMenu(p), null);
                Gui.bouton(s, gui, 3, rows - 1, 3, 1, Txt.g("▶ Lancer un tirage", n > 0 ? "green" : "red"), loreLancer, fermerPuis(p, "ouvrir_" + type), null);
                Gui.bouton(s, gui, 6, rows - 1, 3, 1, Txt.t("Fermer", "red"), null, () -> Gui.fermer(p), null);
            } else for (int x = 0; x < 9; x++) { gui.slot(x, 0, Gui.vitre(s, Jeu.txt(box, "vitre").isEmpty() ? "white" : Jeu.txt(box, "vitre"))); gui.slot(x, rows - 1, Gui.vitre(s, "black")); }
            int k = 0;
            for (JsonElement e : loot) {
                if (k >= (rows - 2) * 7) break;
                JsonObject l = e.getAsJsonObject();
                List<Object> lore = new ArrayList<>();
                lore.add(Txt.t("Chance : " + pct(box, l), "yellow"));
                if (l.has("item")) lore.add("Quantité : " + (min(l) == max(l) ? String.valueOf(min(l)) : min(l) + " à " + max(l)));
                if (l.has("aura")) lore.add(tag(p, "pmc_a_" + Jeu.txt(l, "aura")) ? Txt.t("✔ Tu l'as déjà", "green") : Txt.t("🔒 Pas encore débloquée", "red"));
                if (l.has("kit")) lore.add("Kit du serveur");
                gui.slot(1 + (k % 7), 1 + k / 7, icone(s, l, l.has("item") ? max(l) : 1, lore, false));
                k++;
            }
            if (fond()) return;
            gui.slot(4, rows - 1, Gui.objet(s, "minecraft:tripwire_hook", 1, Txt.g("▶ Lancer un tirage", n > 0 ? "green" : "red"), loreLancer, n > 0), fermerPuis(p, "ouvrir_" + type));
            gui.slot(8, rows - 1, Gui.objet(s, "minecraft:barrier", 1, Txt.t("Fermer", "red")), () -> Gui.fermer(p));
            gui.slot(0, rows - 1, Gui.objet(s, "minecraft:arrow", 1, Txt.t("◀ Toutes les box", "yellow")), () -> boxesMenu(p));
        });
    }

    // ------------------------------------------------------------ liste des box
    static void boxesMenu(ServerPlayer p) {
        MinecraftServer s = p.server;
        List<String> types = new ArrayList<>(boxes().keySet());
        if (fond() && Jeu.oui(P(), "boxesDessin")) {
            Gui.ouvrir(p, Gui.titreEcran(s, "boxes"), 6, gui -> {
                for (int k = 0; k < Math.min(4, types.size()); k++) {
                    String t = types.get(k);
                    JsonObject box = Jeu.obj(boxes(), t);
                    int n = cles(p, t);
                    String cle = Jeu.txt(box, "cle").toLowerCase(Locale.ROOT);
                    Gui.bouton(s, gui, 0, 1 + k, 8, 1, Txt.g(Jeu.txt(box, "nom"), Jeu.txt(box, "couleur")),
                        List.of("Tes clés : " + n, "", Txt.t("Clic gauche : voir les lots", "yellow"), Txt.t("Clic droit : lancer un tirage", "yellow")),
                        () -> apercu(p, t), fermerPuis(p, "ouvrir_" + t));
                    ItemStack c = n > 0 ? Gui.objet(s, "minecraft:tripwire_hook", Math.min(64, n), Txt.t(n + " " + cle + (n > 1 ? "s" : ""), Jeu.txt(box, "couleur")), null, true)
                        : Gui.objet(s, "minecraft:gray_dye", 1, Txt.t("Aucune " + cle, "gray"), List.of("Les clés se gagnent en votant : /vote"), false);
                    gui.slot(8, 1 + k, c, () -> apercu(p, t));
                }
                Gui.bouton(s, gui, 0, 5, 4, 1, Txt.t("◀ Menu principal", "yellow"), null, () -> menu(p), null);
                Gui.bouton(s, gui, 5, 5, 4, 1, Txt.t("Aller aux box", "aqua"), List.of("Te téléporte devant les coffres"), fermerPuis(p, "cmd_box"), null);
            });
            return;
        }
        // jusqu'à 4 box : espacées sur une ligne ; au-delà : 7 par ligne
        int parLigne = types.size() <= 4 ? 4 : 7, lignesBox = (types.size() + parLigne - 1) / parLigne, rowsB = Math.min(6, Math.max(1, lignesBox) + 2);
        Gui.ouvrir(p, Txt.c(s, Txt.t("📦 Les box PlanetMC", "dark_gray")), rowsB, gui -> {
            for (int x = 0; x < 9; x++) { gui.slot(x, 0, Gui.vitre(s, "gray")); gui.slot(x, rowsB - 1, Gui.vitre(s, "gray")); }
            for (int k = 0; k < Math.min(types.size(), (rowsB - 2) * parLigne); k++) {
                String t = types.get(k);
                JsonObject box = Jeu.obj(boxes(), t);
                int n = cles(p, t);
                int bx = parLigne == 4 ? 1 + (k % 4) * 2 : 1 + (k % 7), by = 1 + k / parLigne;
                gui.slot(bx, by, Gui.objet(s, "minecraft:chest", Math.max(1, Math.min(64, n)), Txt.g(Jeu.txt(box, "nom"), Jeu.txt(box, "couleur")),
                    List.of("Tes clés : " + n, "", Txt.t("Clic gauche : voir les lots", "yellow"), Txt.t("Clic droit : lancer un tirage", "yellow")), n > 0),
                    () -> apercu(p, t), fermerPuis(p, "ouvrir_" + t));
            }
            gui.slot(4, rowsB - 1, Gui.objet(s, "minecraft:compass", 1, Txt.t("◀ Menu principal", "yellow")), () -> menu(p));
            gui.slot(8, rowsB - 1, Gui.objet(s, "minecraft:ender_pearl", 1, Txt.t("Aller aux box", "aqua")), fermerPuis(p, "cmd_box"));
        });
    }

    // ------------------------------------------------------------ cosmétiques : toutes les auras, débloquées ou non
    static void cosmetiques(ServerPlayer p, int page0) {
        MinecraftServer s = p.server;
        JsonArray A = auras();
        int actuel = Gui.M().score(p, "pmc_aura");
        int parPage = fond() ? 14 : 28;
        int pages = Math.max(1, (A.size() + parPage - 1) / parPage);
        int page = Math.max(0, Math.min(pages - 1, page0));
        int lignes = (Math.min(A.size(), parPage) + 6) / 7;
        int rows = fond() ? 4 : Math.min(6, Math.max(1, lignes) + 2);
        int nb = 0;
        JsonObject porte = null;
        for (JsonElement e : A) {
            JsonObject a = e.getAsJsonObject();
            if (tag(p, "pmc_a_" + Jeu.txt(a, "id"))) nb++;
            if ((int) Jeu.nb(a, "score", -1) == actuel) porte = a;
        }
        final int nbF = nb;
        final JsonObject porteF = porte;
        Component titre = fond() ? Gui.titreEcran(s, "cosmetiques")
            : Txt.c(s, Txt.t("✨ Cosmétiques (" + nb + "/" + A.size() + ")" + (pages > 1 ? " " + (page + 1) + "/" + pages : ""), "dark_gray"));
        Runnable retirer = () -> { Gui.M().score(p, "pmc_aura", 0); Txt.dit(p, Txt.t("Aura retirée.", "gray")); cosmetiques(p, page); };
        Gui.ouvrir(p, titre, rows, gui -> {
            if (!fond()) for (int x = 0; x < 9; x++) { gui.slot(x, 0, Gui.vitre(s, "light_blue")); gui.slot(x, rows - 1, Gui.vitre(s, "black")); }
            if (page > 0) gui.slot(0, 0, Gui.objet(s, "minecraft:arrow", 1, Txt.t("◀ Page " + page + "/" + pages, "yellow")), () -> cosmetiques(p, page - 1));
            if (page < pages - 1) gui.slot(8, 0, Gui.objet(s, "minecraft:arrow", 1, Txt.t("Page " + (page + 2) + "/" + pages + " ▶", "yellow")), () -> cosmetiques(p, page + 1));
            gui.slot(4, 0, Gui.objet(s, "minecraft:nether_star", 1, Txt.g("✨ Mes auras", "aqua"),
                List.of(nbF + " / " + A.size() + " débloquées", "Aura portée : " + (porteF != null ? Jeu.txt(porteF, "nom") : "aucune")), true));
            for (int k = 0; k < parPage && page * parPage + k < A.size(); k++) {
                JsonObject a = A.get(page * parPage + k).getAsJsonObject();
                String id = Jeu.txt(a, "id"), nom = Jeu.txt(a, "nom");
                int score = (int) Jeu.nb(a, "score", -1);
                boolean ok = tag(p, "pmc_a_" + id), equipe = score == actuel, slot = !Jeu.txt(a, "slot").isEmpty();
                List<Object> ou = new ArrayList<>();
                for (String t : boxes().keySet()) {
                    JsonObject b = Jeu.obj(boxes(), t);
                    for (JsonElement le : Jeu.arr(b, "loot")) if (Jeu.txt(le.getAsJsonObject(), "aura").equals(id)) ou.add(Txt.t(" • " + Jeu.txt(b, "nom") + " (" + pct(b, le.getAsJsonObject()) + ")", Jeu.txt(b, "couleur")));
                }
                List<Object> lore = new ArrayList<>();
                if (equipe) { lore.add(Txt.t("★ Équipée", "gold")); lore.add(Txt.t("Clic : retirer", "yellow")); }
                else if (ok && slot) { lore.add(Txt.t("✔ Débloqué", "green")); lore.add(Txt.t("Visible avec le mod PlanetMC :", "gray")); lore.add(Txt.t("équipe-le avec la touche K", "yellow")); }
                else if (ok) { lore.add(Txt.t("✔ Débloquée", "green")); lore.add(Txt.t("Clic : équiper", "yellow")); }
                else {
                    lore.add(Txt.t("🔒 Pas encore débloquée", "red"));
                    if (!ou.isEmpty()) { lore.add(Txt.t("À gagner dans :", "gray")); lore.addAll(ou); } else lore.add("Pas disponible pour le moment");
                }
                if (slot && !ok) lore.add(Txt.t("(visible avec le mod PlanetMC)", "dark_gray"));
                JsonObject n = Txt.t((ok ? "" : "🔒 ") + nom, equipe ? "gold" : ok ? "aqua" : "gray");
                if (equipe) n.addProperty("bold", true);
                gui.slot(1 + (k % 7), 1 + k / 7, Gui.objet(s, ok ? Jeu.txt(a, "icone") : "minecraft:gray_dye", 1, n, lore, equipe), () -> {
                    if (!ok) { son(p, "minecraft:block.note_block.bass", 0.6); return; }
                    if (slot) { Txt.dit(p, Txt.t(nom + " : installe le mod PlanetMC et appuie sur K pour l'équiper.", "yellow")); return; }
                    if (Gui.M().score(p, "pmc_aura") == score) { Gui.M().score(p, "pmc_aura", 0); Txt.dit(p, Txt.t("Aura retirée.", "gray")); }
                    else { Gui.M().score(p, "pmc_aura", score); Txt.dit(p, Txt.t("✨ Aura " + nom + " équipée !", "aqua")); son(p, "minecraft:entity.experience_orb.pickup", 1.2); }
                    cosmetiques(p, page);
                });
            }
            if (fond()) {
                Gui.bouton(s, gui, 0, 3, 3, 1, Txt.t("Retirer mon aura", "red"), null, retirer, null);
                Gui.bouton(s, gui, 3, 3, 3, 1, Txt.t("◀ Menu principal", "yellow"), null, () -> menu(p), null);
                Gui.bouton(s, gui, 6, 3, 3, 1, Txt.t("Les box", "gold"), List.of("Les auras se gagnent dans la Box Cosmétique", "et la Box Planète. Clés : /vote"), () -> boxesMenu(p), null);
                return;
            }
            gui.slot(3, rows - 1, Gui.objet(s, "minecraft:barrier", 1, Txt.t("Retirer mon aura", "red")), retirer);
            gui.slot(4, rows - 1, Gui.objet(s, "minecraft:compass", 1, Txt.t("◀ Menu principal", "yellow")), () -> menu(p));
            gui.slot(5, rows - 1, Gui.objet(s, "minecraft:book", 1, Txt.t("Comment gagner des auras ?", "aqua"),
                List.of("Ouvre la Box Cosmétique ou la Box Planète", "avec la clé qui va avec.", "Les clés se gagnent en votant : /vote"), false), () -> boxesMenu(p));
        });
    }

    // ------------------------------------------------------------ menu principal
    static void menu(ServerPlayer p) {
        MinecraftServer s = p.server;
        boolean kits = Jeu.arr(P(), "kits").size() > 0;
        String sac = ancien() ? "minecraft:chest" : "minecraft:bundle";
        if (fond()) {
            Gui.ouvrir(p, Gui.titreEcran(s, "principal"), 6, gui -> {
                List<Object> detail = new ArrayList<>();
                for (String t : boxes().keySet()) { JsonObject b = Jeu.obj(boxes(), t); detail.add(Txt.t(Jeu.txt(b, "cle") + " : " + cles(p, t), Jeu.txt(b, "couleur"))); }
                int n = clesTotal(p);
                gui.slot(8, 0, Gui.objet(s, n > 0 ? "minecraft:tripwire_hook" : "minecraft:gray_dye", Math.max(1, Math.min(64, n)), Txt.g("🔑 Mes clés : " + n, "yellow"), detail, n > 0), () -> boxesMenu(p));
                if (kits) gui.slot(0, 0, Gui.objet(s, sac, 1, Txt.g("🎒 Kits", "gold"), List.of("Tes kits gratuits et ceux de ton grade"), false), () -> kitsMenu(p));
                Gui.bouton(s, gui, 0, 1, 4, 2, Txt.g("✨ Cosmétiques", "aqua"), List.of("Tes auras, débloquées ou non"), () -> cosmetiques(p, 0), null);
                Gui.bouton(s, gui, 5, 1, 4, 2, Txt.g("📦 Les box", "gold"), List.of("Voir les lots et lancer un tirage"), () -> boxesMenu(p), null);
                Gui.bouton(s, gui, 0, 3, 3, 2, Txt.g("🗳 Voter", "gold"), List.of("Chaque vote = une clé de vote !"), fermerPuis(p, "cmd_vote"), null);
                Gui.bouton(s, gui, 3, 3, 3, 2, Txt.g("🛒 Boutique", "green"), List.of("Grades et cosmétiques"), fermerPuis(p, "cmd_boutique"), null);
                Gui.bouton(s, gui, 6, 3, 3, 2, Txt.g("📜 Règlement", "white"), List.of("Le résumé des règles"), fermerPuis(p, "cmd_regles"), null);
                Gui.bouton(s, gui, 0, 5, 3, 1, Txt.g("💬 Discord", "light_purple"), List.of("Rejoindre la communauté"), fermerPuis(p, "cmd_discord"), null);
                Gui.bouton(s, gui, 3, 5, 3, 1, Txt.g("👥 Staff en ligne", "yellow"), List.of("Qui peut t'aider maintenant"), fermerPuis(p, "cmd_staff"), null);
                Gui.bouton(s, gui, 6, 5, 3, 1, Txt.g("🌐 Le site", "aqua"), List.of("planetmc.fr"), fermerPuis(p, "cmd_site"), null);
            });
            return;
        }
        Gui.ouvrir(p, Txt.c(s, Txt.t("🌍 PlanetMC", "dark_gray")), 3, gui -> {
            for (int x = 0; x < 9; x++) { gui.slot(x, 0, Gui.vitre(s, "blue")); gui.slot(x, 2, Gui.vitre(s, "light_blue")); }
            int cles = clesTotal(p);
            Object[][] B = {
                { 1, "minecraft:nether_star", "✨ Cosmétiques", "aqua", "Tes auras, débloquées ou non", (Runnable) () -> cosmetiques(p, 0) },
                { 2, "minecraft:chest", "📦 Les box", "gold", "Voir les lots et lancer un tirage", (Runnable) () -> boxesMenu(p) },
                { 3, "minecraft:tripwire_hook", "🔑 Mes clés : " + cles, "yellow", "Détail de tes clés", fermerPuis(p, "cmd_cles") },
                { 4, "minecraft:paper", "🗳 Voter", "gold", "Chaque vote = une clé de vote !", fermerPuis(p, "cmd_vote") },
                { 5, "minecraft:emerald", "🛒 Boutique", "green", "Grades et cosmétiques", fermerPuis(p, "cmd_boutique") },
                { 6, "minecraft:writable_book", "📜 Règlement", "white", "Le résumé des règles", fermerPuis(p, "cmd_regles") },
                { 7, "minecraft:amethyst_shard", "💬 Discord", "light_purple", "Rejoindre la communauté", fermerPuis(p, "cmd_discord") },
            };
            for (Object[] b : B) gui.slot((int) b[0], 1, Gui.objet(s, (String) b[1], 1, Txt.g((String) b[2], (String) b[3]), List.of(b[4]), false), (Runnable) b[5]);
            if (kits) gui.slot(0, 2, Gui.objet(s, sac, 1, Txt.g("🎒 Kits", "gold"), List.of("Tes kits gratuits et ceux de ton grade"), false), () -> kitsMenu(p));
            gui.slot(2, 2, Gui.objet(s, "minecraft:ender_pearl", 1, Txt.t("Aller aux box", "aqua")), fermerPuis(p, "cmd_box"));
            gui.slot(4, 2, Gui.objet(s, "minecraft:player_head", 1, Txt.t("👥 Staff en ligne", "yellow")), fermerPuis(p, "cmd_staff"));
            gui.slot(6, 2, Gui.objet(s, "minecraft:map", 1, Txt.t("🌐 Le site", "aqua")), fermerPuis(p, "cmd_site"));
            gui.slot(8, 2, Gui.objet(s, "minecraft:barrier", 1, Txt.t("Fermer", "red")), () -> Gui.fermer(p));
        });
    }

    // ------------------------------------------------------------ kits (/kits)
    // accès : grade coché dans le panneau (tag pmc_g_<grade>), « Joueur » = tout le monde, opérateurs = tout
    static JsonObject grades() { return Jeu.obj(P(), "grades"); }
    static boolean kitAcces(ServerPlayer p, JsonObject k) {
        for (JsonElement g : Jeu.arr(k, "grades")) if (Jeu.oui(Jeu.obj(grades(), g.getAsString()), "tous")) return true;
        if (p.hasPermissions(2)) return true;
        for (JsonElement g : Jeu.arr(k, "grades")) if (tag(p, "pmc_g_" + g.getAsString())) return true;
        return false;
    }
    /** 0 = disponible, -1 = déjà pris (kit unique), sinon millisecondes avant de pouvoir le reprendre. */
    public static long kitReste(ServerPlayer p, JsonObject k) {
        long t = Stock.kitPris(p.server, p.getUUID(), Jeu.txt(k, "id"));
        if (t == 0) return 0;
        double delai = Jeu.nb(k, "delai", 0);
        if (delai <= 0) return -1;
        return Math.max(0, t + (long) (delai * 3600000L) - System.currentTimeMillis());
    }
    static String duree(long ms) {
        long m = Math.round(ms / 60000.0);
        if (m < 60) return m + " min";
        long h = Math.round(m / 60.0);
        if (h < 48) return h + " h";
        return Math.round(h / 24.0) + " jours";
    }
    static String kitFreq(JsonObject k) {
        double d = Jeu.nb(k, "delai", 0);
        if (d <= 0) return "Une seule fois par joueur";
        if (d == 24) return "Chaque jour";
        if (d == 168) return "Chaque semaine";
        String x = duree((long) (d * 3600000L));
        return (x.endsWith("jours") ? "Tous les " : "Toutes les ") + x;
    }
    static String kitGrades(JsonObject k) {
        List<String> l = new ArrayList<>();
        for (JsonElement g : Jeu.arr(k, "grades")) { JsonObject gr = Jeu.obj(grades(), g.getAsString()); l.add(gr.has("nom") ? Jeu.txt(gr, "nom") : g.getAsString()); }
        return l.isEmpty() ? "personne" : String.join(", ", l);
    }
    static JsonObject kit(String id) {
        for (JsonElement e : Jeu.arr(P(), "kits")) if (Jeu.txt(e.getAsJsonObject(), "id").equals(id)) return e.getAsJsonObject();
        return null;
    }

    static void kitsChat(ServerPlayer p) {
        Txt.dit(p, Txt.g("🎒 Kits PlanetMC", "gold"));
        JsonArray kits = Jeu.arr(P(), "kits");
        if (kits.size() == 0) { Txt.dit(p, Txt.t("Aucun kit pour le moment.", "gray")); return; }
        for (JsonElement e : kits) {
            JsonObject k = e.getAsJsonObject();
            boolean acces = kitAcces(p, k);
            long reste = acces ? kitReste(p, k) : 0;
            StringBuilder contenu = new StringBuilder();
            for (JsonElement x : Jeu.arr(k, "items")) contenu.append((int) Jeu.nb(x.getAsJsonObject(), "n", 1)).append(" × ").append(Jeu.txt(x.getAsJsonObject(), "nom")).append('\n');
            contenu.append(kitFreq(k));
            JsonObject nom = Txt.bulle(Txt.t(Jeu.txt(k, "nom"), acces ? "yellow" : "dark_gray"), contenu.toString());
            JsonObject etat;
            if (!acces) etat = Txt.t("🔒 " + kitGrades(k), "red");
            else if (reste < 0) etat = Txt.t("✔ déjà pris", "gray");
            else if (reste > 0) etat = Txt.t("⏳ dans " + duree(reste), "gray");
            else { etat = Txt.bulle(Txt.clic("[Prendre]", "green", "/kits prendre " + Jeu.txt(k, "id")), "Clique pour recevoir le kit"); etat.addProperty("bold", true); etat.addProperty("underlined", false); }
            Txt.dit(p, Txt.l(Txt.t(" • ", "gray"), nom, Txt.t("  ", null), etat));
        }
        JsonObject fin = Txt.t("Passe la souris sur un kit pour voir son contenu.", "dark_gray");
        fin.addProperty("italic", true);
        Txt.dit(p, fin);
    }

    static void kitPrendre(ServerPlayer p, JsonObject k) {
        String nom = Jeu.txt(k, "nom");
        if (!kitAcces(p, k)) { Txt.dit(p, Txt.t("🔒 Le " + nom + " est réservé à : " + kitGrades(k), "red")); return; }
        long reste = kitReste(p, k);
        if (reste < 0) { Txt.dit(p, Txt.t("Tu as déjà pris le " + nom + " (une seule fois).", "red")); return; }
        if (reste > 0) { Txt.dit(p, Txt.t("⏳ Tu pourras reprendre le " + nom + " dans " + duree(reste) + ".", "red")); return; }
        Stock.kitPrendre(p.server, p.getUUID(), Jeu.txt(k, "id"), System.currentTimeMillis());
        for (JsonElement x : Jeu.arr(k, "items")) Jeu.serveur(p.server, "give " + nomJ(p) + " " + Jeu.txt(x.getAsJsonObject(), "give") + " " + (int) Jeu.nb(x.getAsJsonObject(), "n", 1));
        Txt.dit(p, Txt.t("🎒 Tu as reçu le " + nom + " !", "green"));
        Jeu.serveur(p.server, "playsound minecraft:entity.player.levelup player " + nomJ(p));
    }

    static ItemStack kitIcone(ServerPlayer p, JsonObject k) {
        MinecraftServer s = p.server;
        boolean acces = kitAcces(p, k);
        long reste = acces ? kitReste(p, k) : 0;
        boolean dispo = acces && reste == 0;
        List<Object> lore = new ArrayList<>();
        lore.add(Txt.t("Contenu :", "gold"));
        for (JsonElement x : Jeu.arr(k, "items")) lore.add(Txt.t(" • " + (int) Jeu.nb(x.getAsJsonObject(), "n", 1) + " × " + Jeu.txt(x.getAsJsonObject(), "nom"), "white"));
        lore.add(" ");
        lore.add(Txt.t("🔁 " + kitFreq(k), "aqua"));
        lore.add(Txt.t("👥 Accès : " + kitGrades(k), "gray"));
        lore.add(" ");
        String id, couleur;
        if (!acces) { id = "minecraft:iron_bars"; couleur = "dark_gray"; lore.add(Txt.t("🔒 Réservé à : " + kitGrades(k), "red")); }
        else if (reste < 0) { id = "minecraft:minecart"; couleur = "gray"; lore.add(Txt.t("✔ Déjà pris", "gray")); }
        else if (reste > 0) { id = "minecraft:clock"; couleur = "gray"; lore.add(Txt.t("⏳ Disponible dans " + duree(reste), "yellow")); }
        else {
            JsonArray items = Jeu.arr(k, "items");
            id = items.size() > 0 ? Jeu.txt(items.get(0).getAsJsonObject(), "give").split("[\\[{]")[0] : "minecraft:chest";
            couleur = "green";
            lore.add(Txt.g("▶ Clique pour prendre !", "green"));
        }
        return Gui.objet(s, id, 1, Txt.g("🎒 " + Jeu.txt(k, "nom"), couleur), lore, dispo);
    }

    static void kitsMenu(ServerPlayer p) {
        MinecraftServer s = p.server;
        JsonArray kits = Jeu.arr(P(), "kits");
        int rows = Math.min(6, 2 + Math.max(1, (kits.size() + 6) / 7));
        Gui.ouvrir(p, Txt.c(s, Txt.t("🎒 Kits", "dark_gray")), rows, gui -> {
            for (int x = 0; x < 9; x++) { gui.slot(x, 0, Gui.vitre(s, "orange")); gui.slot(x, rows - 1, Gui.vitre(s, "black")); }
            for (int y = 1; y < rows - 1; y++) { gui.slot(0, y, Gui.vitre(s, "orange")); gui.slot(8, y, Gui.vitre(s, "orange")); }
            if (kits.size() == 0) gui.slot(4, 1, Gui.objet(s, "minecraft:barrier", 1, Txt.t("Aucun kit pour le moment", "gray")));
            for (int n = 0; n < Math.min(kits.size(), (rows - 2) * 7); n++) {
                JsonObject k = kits.get(n).getAsJsonObject();
                gui.slot(1 + (n % 7), 1 + n / 7, kitIcone(p, k), () -> { kitPrendre(p, k); kitsMenu(p); });
            }
            gui.slot(0, rows - 1, Gui.objet(s, "minecraft:compass", 1, Txt.t("◀ Menu principal", "yellow")), () -> menu(p));
            gui.slot(8, rows - 1, Gui.objet(s, "minecraft:barrier", 1, Txt.t("Fermer", "red")), () -> Gui.fermer(p));
        });
    }

    private Menus() {}
}
