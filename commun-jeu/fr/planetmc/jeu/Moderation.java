package fr.planetmc.jeu;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Modération (/moderation, staff : tag pmc_staff ou opérateur), signalements (/signaler), chat du staff (/sc), /lier.
 * Sanctions temporaires et prison gardées dans world/planetmc/moderation.json ; copie lisible par l'écran du mod
 * PlanetMC dans le stockage planetmc:moderation (champ « json »).
 */
final class Moderation {
    static final List<String> RAISONS = List.of("Triche / client modifié", "Insultes / irrespect", "Grief / vol", "Spam / publicité", "Comportement", "Autre");
    private static final Map<String, Long> SIGNAL = new HashMap<>();

    static JsonObject etat(MinecraftServer s) {
        JsonObject E = Stock.lire(s, "moderation", x -> Stock.kubejsJson(x, "pmc_moderation"));
        for (String k : new String[] { "bans", "prisons", "muets", "historique" }) if (!E.has(k) || !E.get(k).isJsonObject()) E.add(k, new JsonObject());
        if (!E.has("signalements") || !E.get("signalements").isJsonArray()) E.add("signalements", new JsonArray());
        return E;
    }
    static void sauver(MinecraftServer s) { Stock.sale("moderation"); stockage(s); }
    /** Copie pour l'écran de modération du mod PlanetMC. */
    static void stockage(MinecraftServer s) {
        try {
            CompoundTag t = new CompoundTag();
            t.putString("json", etat(s).toString());
            s.getCommandStorage().set(ResourceLocation.tryParse("planetmc:moderation"), t);
        } catch (Exception ignored) { }
    }

    static String nom(ServerPlayer p) { return p.getGameProfile().getName(); }
    static boolean estStaff(ServerPlayer p) { return p.hasPermissions(2) || p.getTags().contains("pmc_staff"); }
    static List<ServerPlayer> joueurs(MinecraftServer s) {
        List<ServerPlayer> l = new ArrayList<>(s.getPlayerList().getPlayers());
        l.sort(Comparator.comparing(x -> nom(x).toLowerCase(Locale.ROOT)));
        return l;
    }
    static ServerPlayer joueur(MinecraftServer s, String n) { return s.getPlayerList().getPlayerByName(n); }
    static String dim(ServerPlayer p) { return p.level().dimension().location().toString(); }
    static long maintenant() { return System.currentTimeMillis(); }
    static long fin(JsonObject o, String k) { return o.has(k) ? o.get(k).getAsLong() : 0; }
    static String pos(ServerPlayer c) { return Math.round(c.getX()) + " " + Math.round(c.getY()) + " " + Math.round(c.getZ()); }

    static void log(ServerPlayer m, String txt) {
        Jeu.LOG.info("[Moderation] {} : {}", nom(m), txt);
        JsonArray j = Txt.l(Txt.t("🛡 ", "red"), Txt.t(nom(m) + " ", "yellow"), Txt.t(txt, "gray"));
        for (ServerPlayer s : m.server.getPlayerList().getPlayers()) if (s.getTags().contains("pmc_staff")) Txt.dit(s, j);
    }

    static void historique(ServerPlayer m, ServerPlayer c, String action, long duree, String raison) {
        JsonObject H = etat(m.server).getAsJsonObject("historique");
        String nl = nom(c).toLowerCase(Locale.ROOT);
        if (!H.has(nl)) H.add(nl, new JsonArray());
        JsonArray h = H.getAsJsonArray(nl);
        JsonObject x = new JsonObject();
        x.addProperty("t", maintenant()); x.addProperty("action", action); x.addProperty("duree", duree); x.addProperty("raison", raison); x.addProperty("par", nom(m));
        h.add(x);
        while (h.size() > 15) h.remove(0);
    }

    // ------------------------------------------------------------ signalements et chat du staff
    static int signaler(ServerPlayer p, String n, String motif) {
        MinecraftServer s = p.server;
        ServerPlayer c = joueur(s, n);
        long t = maintenant();
        String u = nom(p).toLowerCase(Locale.ROOT);
        if (c == null) { Txt.dit(p, Txt.t("Ce joueur n'est pas connecté.", "red")); return 0; }
        if (c == p) { Txt.dit(p, Txt.t("Tu ne peux pas te signaler toi-même.", "red")); return 0; }
        if (SIGNAL.containsKey(u) && t - SIGNAL.get(u) < 60000) { Txt.dit(p, Txt.t("Attends une minute avant un nouveau signalement.", "red")); return 0; }
        SIGNAL.put(u, t);
        if (!RAISONS.contains(motif)) motif = "Autre";
        JsonArray S = etat(s).getAsJsonArray("signalements");
        JsonObject x = new JsonObject();
        x.addProperty("t", t); x.addProperty("de", nom(p)); x.addProperty("contre", nom(c)); x.addProperty("motif", motif);
        x.addProperty("x", Math.round(c.getX())); x.addProperty("y", Math.round(c.getY())); x.addProperty("z", Math.round(c.getZ()));
        S.add(x);
        while (S.size() > 50) S.remove(0);
        sauver(s);
        Txt.dit(p, Txt.t("✔ Merci, ton signalement a été envoyé à l'équipe.", "green"));
        Jeu.LOG.info("[Signalement] {} signale {} : {}", nom(p), nom(c), motif);
        JsonArray j = Txt.l(Txt.g("📣 Signalement : ", "gold"), Txt.t(nom(p) + " signale " + nom(c) + " (" + motif + ")", "yellow"));
        for (ServerPlayer o : joueurs(s)) if (estStaff(o)) Txt.dit(o, j);
        return 1;
    }

    static int chatStaff(ServerPlayer p, String msg) {
        JsonArray j = Txt.l(Txt.g("[Staff] ", "red"), Txt.t(nom(p) + " : ", "gold"), Txt.t(msg, "white"));
        for (ServerPlayer o : joueurs(p.server)) if (estStaff(o)) Txt.dit(o, j);
        Jeu.LOG.info("[Staff] {} : {}", nom(p), msg);
        return 1;
    }

    static ItemStack tete(ServerPlayer c, JsonObject nom, List<?> lore) {
        ItemStack st = Gui.objet(c.server, "minecraft:player_head", 1, nom, lore, false);
        try { Gui.M().tete(st, c); } catch (Exception ignored) { }
        return st;
    }

    // ------------------------------------------------------------ liste des joueurs en ligne
    static void liste(ServerPlayer m) {
        MinecraftServer s = m.server;
        JsonObject E = etat(s);
        List<ServerPlayer> L = joueurs(s);
        Gui.ouvrir(m, Txt.c(s, Txt.t("🛡 Modération — " + L.size() + " joueur" + (L.size() > 1 ? "s" : ""), "dark_red")), 6, gui -> {
            for (int x = 0; x < 9; x++) gui.slot(x, 5, Gui.vitre(s, "red"));
            long t = maintenant();
            for (int k = 0; k < Math.min(45, L.size()); k++) {
                ServerPlayer c = L.get(k);
                String n = nom(c), nl = n.toLowerCase(Locale.ROOT);
                List<Object> lore = new ArrayList<>(List.of(Txt.t("Monde : " + dim(c).replace("minecraft:", ""), "gray"), Txt.t("Position : " + pos(c), "gray"),
                    Txt.t("Vie : " + Math.round(c.getHealth()) + " / " + Math.round(c.getMaxHealth()), "gray")));
                if (estStaff(c)) lore.add(Txt.t("🛡 Membre du staff", "gold"));
                if (fin(E.getAsJsonObject("muets"), nl) > t) lore.add(Txt.t("🔇 Muet encore " + Menus.duree(fin(E.getAsJsonObject("muets"), nl) - t), "yellow"));
                if (fin(E.getAsJsonObject("prisons"), nl) > t) lore.add(Txt.t("⛓ En prison encore " + Menus.duree(fin(E.getAsJsonObject("prisons"), nl) - t), "red"));
                lore.add(Txt.t("", "gray"));
                lore.add(Txt.t("Clic : actions", "yellow"));
                gui.slot(k % 9, k / 9, tete(c, Txt.g(n, "white"), lore), () -> joueurMenu(m, c));
            }
            int nb = E.getAsJsonObject("bans").size() + E.getAsJsonObject("prisons").size() + E.getAsJsonObject("muets").size();
            JsonObject P = E.has("prison") && E.get("prison").isJsonObject() ? E.getAsJsonObject("prison") : null;
            Gui.bouton2(s, gui, 2, 5, "minecraft:iron_bars", Txt.g("⛓ Définir la prison ici", "gray"),
                List.of(P != null ? "Actuelle : " + Jeu.nb(P, "x", 0) + " " + Jeu.nb(P, "y", 0) + " " + Jeu.nb(P, "z", 0) + " (" + Jeu.txt(P, "dim").replace("minecraft:", "") + ")" : "Pas encore définie",
                    "Place-toi à l'endroit voulu et clique"),
                () -> { definirPrison(m); liste(m); });
            Gui.bouton2(s, gui, 4, 5, "minecraft:book", Txt.g("📋 Sanctions en cours : " + nb, "yellow"), resume(s), null);
            Gui.bouton2(s, gui, 8, 5, "minecraft:barrier", Txt.t("Fermer", "red"), null, () -> Gui.fermer(m));
        });
    }

    static void definirPrison(ServerPlayer m) {
        JsonObject P = new JsonObject();
        P.addProperty("x", Math.floor(m.getX()) + 0.5); P.addProperty("y", Math.floor(m.getY())); P.addProperty("z", Math.floor(m.getZ()) + 0.5); P.addProperty("dim", dim(m));
        etat(m.server).add("prison", P);
        sauver(m.server);
        log(m, "a défini la prison en " + Jeu.nb(P, "x", 0) + " " + Jeu.nb(P, "y", 0) + " " + Jeu.nb(P, "z", 0));
    }

    static List<Object> resume(MinecraftServer s) {
        JsonObject E = etat(s);
        List<Object> L = new ArrayList<>();
        long t = maintenant();
        for (String n : E.getAsJsonObject("bans").keySet()) L.add(Txt.t("⛔ " + n + " : banni encore " + Menus.duree(fin(E.getAsJsonObject("bans"), n) - t), "red"));
        for (String n : E.getAsJsonObject("prisons").keySet()) L.add(Txt.t("⛓ " + n + " : prison encore " + Menus.duree(fin(E.getAsJsonObject("prisons"), n) - t), "gold"));
        for (String n : E.getAsJsonObject("muets").keySet()) L.add(Txt.t("🔇 " + n + " : muet encore " + Menus.duree(fin(E.getAsJsonObject("muets"), n) - t), "yellow"));
        if (L.isEmpty()) L.add("Aucune sanction temporaire en cours");
        return L.size() > 15 ? L.subList(0, 15) : L;
    }

    // ------------------------------------------------------------ actions sur un joueur
    static boolean protege(ServerPlayer m, ServerPlayer c) { return estStaff(c) && !m.hasPermissions(3) && c != m; }

    static void joueurMenu(ServerPlayer m, ServerPlayer c) {
        MinecraftServer s = m.server;
        if (c == null || !Menus.enLigne(c)) { Txt.dit(m, Txt.t("Ce joueur n'est plus connecté.", "red")); liste(m); return; }
        JsonObject E = etat(s);
        String n = nom(c), nl = n.toLowerCase(Locale.ROOT);
        boolean soi = c == m, prot = protege(m, c);
        long t = maintenant();
        Gui.ouvrir(m, Txt.c(s, Txt.t("🛡 " + n, "dark_red")), 4, gui -> {
            for (int x = 0; x < 9; x++) gui.slot(x, 0, Gui.vitre(s, "red"));
            gui.slot(4, 0, tete(c, Txt.g(n, "white"), List.of(Txt.t("Position : " + pos(c), "gray"), Txt.t("Monde : " + dim(c).replace("minecraft:", ""), "gray"))));
            Gui.bouton2(s, gui, 1, 1, "minecraft:chest", Txt.g("🎒 Voir l'inventaire", "gold"), List.of("Clic droit sur un objet : le confisquer"), () -> inventaire(m, c, false));
            Gui.bouton2(s, gui, 2, 1, "minecraft:ender_chest", Txt.g("🟣 Voir l'ender chest", "light_purple"), null, () -> inventaire(m, c, true));
            Gui.bouton2(s, gui, 4, 1, "minecraft:ender_pearl", Txt.g("➜ Aller à lui", "aqua"), null, () -> { Gui.fermer(m); Jeu.serveur(s, "tp " + nom(m) + " " + n); log(m, "s'est téléporté à " + n); });
            Gui.bouton2(s, gui, 5, 1, "minecraft:lead", Txt.g("⬅ L'amener à moi", "aqua"), null, () -> { Gui.fermer(m); Jeu.serveur(s, "tp " + n + " " + nom(m)); log(m, "a téléporté " + n + " à lui"); });
            Gui.bouton2(s, gui, 7, 1, "minecraft:paper", Txt.g("⚠ Avertir", "yellow"), List.of("Choisir le motif"), () -> raison(m, c, "avertir", 0));
            if (soi) gui.slot(4, 2, Gui.objet(s, "minecraft:gray_dye", 1, Txt.t("C'est toi : pas de sanction possible", "gray")));
            else if (prot) gui.slot(4, 2, Gui.objet(s, "minecraft:shield", 1, Txt.t("🛡 Membre du staff", "gold"), List.of("Seul un administrateur peut le sanctionner"), false));
            else {
                long mu = fin(E.getAsJsonObject("muets"), nl), pr = fin(E.getAsJsonObject("prisons"), nl);
                if (mu > t) Gui.bouton2(s, gui, 1, 2, "minecraft:bell", Txt.g("🔊 Rendre la parole", "green"), List.of("Muet encore " + Menus.duree(mu - t)),
                    () -> { E.getAsJsonObject("muets").remove(nl); sauver(s); Txt.dit(c, Txt.t("Tu peux de nouveau parler dans le chat.", "green")); log(m, "a rendu la parole à " + n); joueurMenu(m, c); });
                else Gui.bouton2(s, gui, 1, 2, "minecraft:book", Txt.g("🔇 Rendre muet", "yellow"), List.of(Txt.t("Clic gauche : 10 minutes", "gray"), Txt.t("Clic droit : 1 heure", "gray")),
                    () -> raison(m, c, "muet", 600000), () -> raison(m, c, "muet", 3600000), false);
                if (pr > t) Gui.bouton2(s, gui, 3, 2, "minecraft:oak_door", Txt.g("🔓 Libérer de prison", "green"), List.of("Encore " + Menus.duree(pr - t)),
                    () -> { liberer(c, n); log(m, "a libéré " + n + " de prison"); joueurMenu(m, c); });
                else {
                    boolean ok = E.has("prison") && E.get("prison").isJsonObject();
                    Gui.bouton2(s, gui, 3, 2, "minecraft:iron_bars", Txt.g("⛓ Prison", "gold"),
                        ok ? List.of(Txt.t("Clic gauche : 15 minutes", "gray"), Txt.t("Clic droit : 1 heure", "gray")) : List.of(Txt.t("Définis d'abord la prison (menu des joueurs)", "red")),
                        () -> { if (ok) raison(m, c, "prison", 900000); }, () -> { if (ok) raison(m, c, "prison", 3600000); }, false);
                }
                Gui.bouton2(s, gui, 5, 2, "minecraft:iron_door", Txt.g("👢 Expulser", "red"), List.of("Choisir le motif"), () -> raison(m, c, "kick", 0));
                Gui.bouton2(s, gui, 7, 2, "minecraft:netherite_axe", Txt.g("⛔ Bannir", "dark_red"), List.of("Choisir la durée puis le motif"), () -> ban(m, c));
            }
            Gui.bouton2(s, gui, 0, 3, "minecraft:arrow", Txt.t("◀ Tous les joueurs", "yellow"), null, () -> liste(m));
            Gui.bouton2(s, gui, 8, 3, "minecraft:barrier", Txt.t("Fermer", "red"), null, () -> Gui.fermer(m));
        });
    }

    static void ban(ServerPlayer m, ServerPlayer c) {
        MinecraftServer s = m.server;
        Object[][] D = { { "1 heure", 3600000L, "minecraft:clock" }, { "1 jour", 86400000L, "minecraft:sunflower" }, { "7 jours", 604800000L, "minecraft:redstone_torch" },
            { "30 jours", 2592000000L, "minecraft:tnt" }, { "Définitif", 0L, "minecraft:wither_skeleton_skull" } };
        Gui.ouvrir(m, Txt.c(s, Txt.t("⛔ Bannir " + nom(c) + " : durée", "dark_red")), 3, gui -> {
            for (int k = 0; k < D.length; k++) {
                long d = (long) D[k][1];
                Gui.bouton2(s, gui, 2 + k, 1, (String) D[k][2], Txt.g((String) D[k][0], d > 0 ? "gold" : "dark_red"), null, () -> raison(m, c, "ban", d));
            }
            Gui.bouton2(s, gui, 0, 2, "minecraft:arrow", Txt.t("◀ Retour", "yellow"), null, () -> joueurMenu(m, c));
        });
    }

    static void raison(ServerPlayer m, ServerPlayer c, String action, long duree) {
        MinecraftServer s = m.server;
        String titre = switch (action) { case "avertir" -> "⚠ Avertir"; case "muet" -> "🔇 Rendre muet"; case "prison" -> "⛓ Prison"; case "kick" -> "👢 Expulser"; default -> "⛔ Bannir"; };
        Gui.ouvrir(m, Txt.c(s, Txt.t(titre + " " + nom(c) + " : motif", "dark_red")), 3, gui -> {
            for (int k = 0; k < RAISONS.size(); k++) {
                String r = RAISONS.get(k);
                Gui.bouton2(s, gui, 1 + k + (k > 2 ? 1 : 0), 1, "minecraft:name_tag", Txt.g(r, "yellow"), null, () -> { Gui.fermer(m); appliquer(m, c, action, duree, r); });
            }
            Gui.bouton2(s, gui, 0, 2, "minecraft:arrow", Txt.t("◀ Retour", "yellow"), null, () -> joueurMenu(m, c));
        });
    }

    static void appliquer(ServerPlayer m, ServerPlayer c, String action, long duree, String raison) {
        MinecraftServer s = m.server;
        JsonObject E = etat(s);
        String n = nom(c), nl = n.toLowerCase(Locale.ROOT);
        long fin = duree > 0 ? maintenant() + duree : 0;
        String pour = duree > 0 ? " (" + Menus.duree(duree) + ")" : "";
        historique(m, c, action, duree, raison);
        switch (action) {
            case "avertir" -> {
                sauver(s);
                Jeu.serveur(s, "title " + n + " times 10 80 20");
                Jeu.serveur(s, "title " + n + " subtitle " + Txt.t(raison, "yellow"));
                Jeu.serveur(s, "title " + n + " title " + Txt.g("⚠ Avertissement", "red"));
                Txt.dit(c, Txt.l(Txt.g("⚠ Avertissement de la modération : ", "red"), Txt.t(raison + ". Merci de respecter le règlement.", "yellow")));
                log(m, "a averti " + n + " : " + raison);
            }
            case "muet" -> {
                E.getAsJsonObject("muets").addProperty(nl, fin); sauver(s);
                Txt.dit(c, Txt.t("🔇 Tu es muet pendant " + Menus.duree(duree) + " : " + raison, "red"));
                log(m, "a rendu muet " + n + pour + " : " + raison);
            }
            case "prison" -> {
                E.getAsJsonObject("prisons").addProperty(nl, fin); sauver(s);
                emprisonner(c);
                Txt.dit(c, Txt.t("⛓ Tu es en prison pendant " + Menus.duree(duree) + " : " + raison, "red"));
                log(m, "a mis " + n + " en prison" + pour + " : " + raison);
            }
            case "kick" -> {
                sauver(s);
                Jeu.serveur(s, "kick " + n + " Expulsé par la modération : " + raison);
                log(m, "a expulsé " + n + " : " + raison);
            }
            case "ban" -> {
                if (fin > 0) E.getAsJsonObject("bans").addProperty(nl, fin);
                sauver(s);
                Jeu.serveur(s, "ban " + n + " " + raison + (duree > 0 ? " (pendant " + Menus.duree(duree) + ")" : " (définitif)"));
                log(m, "a banni " + n + (duree > 0 ? pour : " définitivement") + " : " + raison);
            }
            default -> { }
        }
    }

    static void emprisonner(ServerPlayer c) {
        JsonObject E = etat(c.server);
        if (!E.has("prison") || !E.get("prison").isJsonObject()) return;
        JsonObject P = E.getAsJsonObject("prison");
        String n = nom(c);
        c.addTag("pmc_prison");
        Jeu.serveur(c.server, "gamemode adventure " + n);
        Jeu.serveur(c.server, String.format(Locale.ROOT, "execute in %s run tp %s %.2f %.2f %.2f", Jeu.txt(P, "dim"), n, Jeu.nb(P, "x", 0), Jeu.nb(P, "y", 64), Jeu.nb(P, "z", 0)));
    }

    static void liberer(ServerPlayer c, String n) {
        etat(c.server).getAsJsonObject("prisons").remove(n.toLowerCase(Locale.ROOT));
        sauver(c.server);
        c.removeTag("pmc_prison");
        Jeu.serveur(c.server, "gamemode survival " + n);
        Jeu.action(c, "cmd_box");
        Txt.dit(c, Txt.t("🔓 Tu es libéré de prison. Respecte le règlement !", "green"));
    }

    // inventaire ou ender chest (lecture ; clic droit = confisquer)
    static void inventaire(ServerPlayer m, ServerPlayer c, boolean ender) {
        MinecraftServer s = m.server;
        Container inv = ender ? c.getEnderChestInventory() : c.getInventory();
        String n = nom(c);
        Gui.ouvrir(m, Txt.c(s, Txt.t((ender ? "🟣 Ender chest de " : "🎒 Inventaire de ") + n, "dark_gray")), 6, gui -> {
            java.util.function.BiConsumer<Integer, int[]> place = (slot, xy) -> {
                ItemStack it = inv.getItem(slot);
                if (it.isEmpty()) return;
                gui.slot(xy[0], xy[1], it.copy(), null, () -> {
                    ItemStack actuel = inv.getItem(slot);
                    if (actuel.isEmpty()) return;
                    ItemStack copie = actuel.copy();
                    inv.setItem(slot, ItemStack.EMPTY);
                    if (!m.getInventory().add(copie)) m.drop(copie, false);
                    log(m, "a confisqué " + copie.getCount() + " × " + copie.getHoverName().getString() + " à " + n);
                    inventaire(m, c, ender);
                });
            };
            if (ender) for (int k = 0; k < 27; k++) place.accept(k, new int[] { k % 9, k / 9 });
            else {
                for (int k = 9; k < 36; k++) place.accept(k, new int[] { (k - 9) % 9, (k - 9) / 9 });
                for (int k = 0; k < 9; k++) place.accept(k, new int[] { k, 3 });
                for (int a = 0; a < 4; a++) place.accept(39 - a, new int[] { a, 4 });   // casque, plastron, jambières, bottes
                place.accept(40, new int[] { 5, 4 });                                  // main secondaire
            }
            for (int x = 0; x < 9; x++) gui.slot(x, 5, Gui.vitre(s, "gray"));
            Gui.bouton2(s, gui, 0, 5, "minecraft:arrow", Txt.t("◀ Retour", "yellow"), null, () -> joueurMenu(m, c));
            Gui.bouton2(s, gui, 4, 5, "minecraft:book", Txt.t("Clic droit sur un objet : le confisquer", "gray"), null, null);
        });
    }

    // ------------------------------------------------------------ toutes les secondes : fins de sanctions, maintien en prison
    static void boucle(MinecraftServer s) {
        JsonObject E = etat(s);
        long t = maintenant();
        boolean change = false;
        for (String n : new ArrayList<>(E.getAsJsonObject("bans").keySet()))
            if (fin(E.getAsJsonObject("bans"), n) <= t) { Jeu.serveur(s, "pardon " + n); E.getAsJsonObject("bans").remove(n); change = true; Jeu.LOG.info("[Moderation] fin du bannissement de {}", n); }
        for (String n : new ArrayList<>(E.getAsJsonObject("muets").keySet()))
            if (fin(E.getAsJsonObject("muets"), n) <= t) {
                E.getAsJsonObject("muets").remove(n); change = true;
                ServerPlayer p = joueur(s, n);
                if (p != null) Txt.dit(p, Txt.t("Tu peux de nouveau parler dans le chat.", "green"));
            }
        for (String n : new ArrayList<>(E.getAsJsonObject("prisons").keySet())) {
            ServerPlayer p = joueur(s, n);
            if (p == null) continue;
            if (fin(E.getAsJsonObject("prisons"), n) <= t) { liberer(p, nom(p)); continue; }
            if (!E.has("prison") || !E.get("prison").isJsonObject()) continue;
            JsonObject P = E.getAsJsonObject("prison");
            if (!dim(p).equals(Jeu.txt(P, "dim")) || Math.abs(p.getX() - Jeu.nb(P, "x", 0)) > 12 || Math.abs(p.getZ() - Jeu.nb(P, "z", 0)) > 12 || Math.abs(p.getY() - Jeu.nb(P, "y", 0)) > 12) emprisonner(p);
        }
        if (change) sauver(s);
    }

    /** Chat : true si le joueur est muet (le message est bloqué). */
    static boolean muet(ServerPlayer p) {
        long mu = fin(etat(p.server).getAsJsonObject("muets"), nom(p).toLowerCase(Locale.ROOT));
        if (mu <= maintenant()) return false;
        Txt.dit(p, Txt.t("🔇 Tu es muet encore " + Menus.duree(mu - maintenant()) + ".", "red"));
        return true;
    }

    /** Actions par commande (utilisées par l'écran du mod PlanetMC) : mêmes règles que le menu en coffre. */
    static int agir(ServerPlayer m, String n, String action, long duree, String raison) {
        MinecraftServer s = m.server;
        JsonObject E = etat(s);
        if (action.equals("prisonici")) { definirPrison(m); return 1; }
        ServerPlayer c = joueur(s, n);
        if (c == null) { Txt.dit(m, Txt.t("Ce joueur n'est plus connecté.", "red")); return 0; }
        String cn = nom(c), nl = cn.toLowerCase(Locale.ROOT);
        boolean soi = c == m;
        if (action.equals("tpvers")) { Jeu.serveur(s, "tp " + nom(m) + " " + cn); log(m, "s'est téléporté à " + cn); return 1; }
        if (action.equals("tpici")) { Jeu.serveur(s, "tp " + cn + " " + nom(m)); log(m, "a téléporté " + cn + " à lui"); return 1; }
        if (action.equals("inv") || action.equals("ender")) { inventaire(m, c, action.equals("ender")); return 1; }
        if (soi || protege(m, c)) { Txt.dit(m, Txt.t(soi ? "Pas de sanction sur toi-même." : "Membre du staff : seul un administrateur peut le sanctionner.", "red")); return 0; }
        if (action.equals("parole")) { E.getAsJsonObject("muets").remove(nl); sauver(s); Txt.dit(c, Txt.t("Tu peux de nouveau parler dans le chat.", "green")); log(m, "a rendu la parole à " + cn); return 1; }
        if (action.equals("liberer")) { liberer(c, cn); log(m, "a libéré " + cn + " de prison"); return 1; }
        if (!List.of("avertir", "muet", "prison", "kick", "ban").contains(action)) return 0;
        if (action.equals("prison") && !(E.has("prison") && E.get("prison").isJsonObject())) { Txt.dit(m, Txt.t("Définis d'abord la prison.", "red")); return 0; }
        duree = Math.max(0, Math.min(2592000000L, duree));
        if ((action.equals("muet") || action.equals("prison")) && duree == 0) duree = 600000;
        if (!RAISONS.contains(raison)) raison = "Autre";
        appliquer(m, c, action, duree, raison);
        return 1;
    }

    // ------------------------------------------------------------ commandes
    private static ServerPlayer j(CommandContext<CommandSourceStack> ctx) { return ctx.getSource().getPlayer(); }
    private static boolean staff(CommandSourceStack src) {
        if (src.hasPermission(2)) return true;
        ServerPlayer p = src.getPlayer();
        return p != null && p.getTags().contains("pmc_staff");
    }

    static void commandes(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("moderation").requires(Moderation::staff)
            .executes(ctx -> { ServerPlayer p = j(ctx); if (p == null) return 0; liste(p); return 1; })
            .then(Commands.literal("prisonici").executes(ctx -> { ServerPlayer p = j(ctx); return p == null ? 0 : agir(p, "", "prisonici", 0, ""); }))
            .then(Commands.literal("signalements").then(Commands.literal("vider").executes(ctx -> {
                ServerPlayer p = j(ctx); if (p == null) return 0;
                etat(p.server).add("signalements", new JsonArray()); sauver(p.server); log(p, "a marqué les signalements comme traités"); return 1; })))
            .then(Commands.literal("agir").then(Commands.argument("joueur", StringArgumentType.word()).then(Commands.argument("action", StringArgumentType.word())
                .then(Commands.argument("duree", StringArgumentType.word()).then(Commands.argument("raison", StringArgumentType.greedyString()).executes(ctx -> {
                    ServerPlayer p = j(ctx); if (p == null) return 0;
                    long du; try { du = Long.parseLong(StringArgumentType.getString(ctx, "duree")); } catch (NumberFormatException e) { du = 0; }
                    return agir(p, StringArgumentType.getString(ctx, "joueur"), StringArgumentType.getString(ctx, "action"), du, StringArgumentType.getString(ctx, "raison"));
                })))))));
        d.register(Commands.literal("signaler").then(Commands.argument("joueur", StringArgumentType.word())
            .then(Commands.argument("motif", StringArgumentType.greedyString()).executes(ctx -> {
                ServerPlayer p = j(ctx); return p == null ? 0 : signaler(p, StringArgumentType.getString(ctx, "joueur"), StringArgumentType.getString(ctx, "motif")); }))
            .executes(ctx -> { ServerPlayer p = j(ctx); return p == null ? 0 : signaler(p, StringArgumentType.getString(ctx, "joueur"), "Autre"); })));
        d.register(Commands.literal("sc").requires(Moderation::staff).then(Commands.argument("message", StringArgumentType.greedyString()).executes(ctx -> {
            ServerPlayer p = j(ctx); return p == null ? 0 : chatStaff(p, StringArgumentType.getString(ctx, "message")); })));
        // compte du site : /lier <code> → le code va dans le score « lier », que le panneau vérifie
        d.register(Commands.literal("lier").then(Commands.argument("code", StringArgumentType.word()).executes(ctx -> {
            ServerPlayer p = j(ctx); if (p == null) return 0;
            String code = StringArgumentType.getString(ctx, "code").trim();
            if (!code.matches("\\d{6}")) { Txt.dit(p, Txt.t("✖ Le code fait 6 chiffres, par exemple : /lier 123456", "red")); return 0; }
            Jeu.serveur(p.server, "scoreboard players set " + nom(p) + " lier " + Integer.parseInt(code));
            Txt.dit(p, Txt.t("⏳ Code envoyé, vérification… (si rien ne se passe, demande d'abord un code sur le site, dans « Mon compte »)", "yellow"));
            return 1;
        })).executes(ctx -> { ServerPlayer p = j(ctx); if (p != null) Txt.dit(p, Txt.t("Tape /lier suivi du code à 6 chiffres affiché sur le site PlanetMC.", "yellow")); return 1; }));
    }

    private Moderation() {}
}
