package fr.planetmc.jeu;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Économie PlanetMC (autrefois kubejs-economie.js) : argent par serveur, hôtel des ventes entre joueurs (achat immédiat
 * et enchères), shop du serveur. Sur StoneBlock (mod SG Economy) l'argent est celui du modpack (« coins »), via son API.
 * Données : world/planetmc/economie.json (soldes, ventes en cours, colis, crédits en attente, messages).
 */
final class Economie {
    private static final Map<UUID, JsonObject> HDV = new HashMap<>();   // état des menus par joueur : page, filtre, mode du shop

    static JsonObject C() { return Jeu.obj(Menus.P(), "eco"); }
    static boolean actif() { return Menus.P().has("eco") && Menus.P().get("eco").isJsonObject(); }
    static boolean sg() { return Jeu.oui(C(), "sg"); }
    static int ci(String k, int def) { return (int) Jeu.nb(C(), k, def); }

    static JsonObject d(MinecraftServer s) {
        JsonObject d = Stock.lire(s, "economie", x -> Stock.kubejsJson(x, "pmc_eco"));
        for (String k : new String[] { "soldes", "noms", "colis", "attente", "msgs" }) if (!d.has(k) || !d.get(k).isJsonObject()) d.add(k, new JsonObject());
        if (!d.has("ventes") || !d.get("ventes").isJsonArray()) d.add("ventes", new JsonArray());
        if (!d.has("seq")) d.addProperty("seq", 0);
        return d;
    }
    static void sauver() { Stock.sale("economie"); }
    static String uid(ServerPlayer p) { return p.getUUID().toString(); }
    static ServerPlayer joueurUid(MinecraftServer s, String u) { try { return s.getPlayerList().getPlayer(UUID.fromString(u)); } catch (Exception e) { return null; } }
    static String fmt(double n) {
        String x = String.format(Locale.ROOT, "%,d", (long) Math.floor(n)).replace(',', ' ');
        return x + " " + Jeu.txt(C(), "symbole");
    }
    static void journal(String t) { Jeu.LOG.info("[Economie] {}", t); }
    static void msg(MinecraftServer s, String u, JsonElement o) {
        JsonObject m = d(s).getAsJsonObject("msgs");
        if (!m.has(u)) m.add(u, new JsonArray());
        JsonArray l = m.getAsJsonArray(u);
        l.add(o);
        while (l.size() > 20) l.remove(0);
    }

    // ------------------------------------------------------------ SG Economy (StoneBlock) par réflexion : pas de dépendance au mod
    private static Class<?> sgClasse;
    private static Object sg(String methode, Object... args) {
        try {
            if (sgClasse == null) sgClasse = Class.forName("net.sirgrantd.sg_economy.api.SGEconomyApi");
            Class<?>[] types = new Class<?>[args.length];
            for (int k = 0; k < args.length; k++) types[k] = args[k] instanceof Entity ? Entity.class : double.class;
            Method m = sgClasse.getMethod(methode, types);
            return m.invoke(null, args);
        } catch (Exception e) {
            Jeu.LOG.warn("[Economie] SG Economy ({}) : {}", methode, e.toString());
            return null;
        }
    }

    // ------------------------------------------------------------ argent
    static long solde(ServerPlayer p) {
        if (sg()) { Object v = sg("getBalance", p); return v instanceof Double x ? (long) Math.floor(x) : 0; }
        JsonObject D = d(p.server), S = D.getAsJsonObject("soldes");
        String u = uid(p);
        if (!S.has(u)) { S.addProperty(u, ci("depart", 0)); D.getAsJsonObject("noms").addProperty(u, Menus.nomJ(p)); sauver(); }
        return S.get(u).getAsLong();
    }
    /** Retire n au joueur (connecté) : false s'il n'a pas assez. */
    static boolean debiter(ServerPlayer p, long n) {
        if (n <= 0) return true;
        if (sg()) return Boolean.TRUE.equals(sg("hasBalance", p, (double) n)) && Boolean.TRUE.equals(sg("withdrawBalance", p, (double) n));
        long s = solde(p);
        if (s < n) return false;
        d(p.server).getAsJsonObject("soldes").addProperty(uid(p), s - n);
        sauver();
        return true;
    }
    /** Donne n à un joueur, connecté ou non. */
    static void crediter(MinecraftServer s, String u, String nom, long n) {
        if (n <= 0) return;
        JsonObject D = d(s);
        ServerPlayer p = joueurUid(s, u);
        D.getAsJsonObject("noms").addProperty(u, nom);
        if (sg()) {
            if (p != null) sg("depositBalance", p, (double) n);
            else { JsonObject a = D.getAsJsonObject("attente"); a.addProperty(u, (a.has(u) ? a.get(u).getAsLong() : 0) + n); }
        } else {
            JsonObject S = D.getAsJsonObject("soldes");
            S.addProperty(u, (S.has(u) ? S.get(u).getAsLong() : ci("depart", 0)) + n);
        }
        sauver();
    }

    // ------------------------------------------------------------ objets (sauvegarde / affichage)
    static String versTexte(MinecraftServer s, ItemStack st) { return Gui.M().versTexte(s, st); }
    static ItemStack deTexte(MinecraftServer s, String t) { return Gui.M().deTexte(s, t); }
    /** Copie de l'objet avec des lignes ajoutées sous sa description. */
    static ItemStack avecLignes(MinecraftServer s, ItemStack st, List<?> lignes) {
        ItemStack c = st.copy();
        Gui.M().lore(c, Txt.lignes(s, lignes), true);
        return c;
    }
    static ItemStack affiche(MinecraftServer s, String texte, List<?> lignes, String nom) {
        try { return avecLignes(s, deTexte(s, texte), lignes); }
        catch (Exception e) { return Gui.objet(s, "minecraft:barrier", 1, Txt.t(nom, "red"), List.of("Objet illisible sur ce serveur"), false); }
    }
    static boolean place(ServerPlayer p) { return p.getInventory().getFreeSlot() >= 0; }
    static void donner(ServerPlayer p, ItemStack st) { if (!p.getInventory().add(st)) p.drop(st, false); }

    // ------------------------------------------------------------ hôtel des ventes : règles
    static long taxe(long prix) { return (long) Math.floor(prix * Jeu.nb(C(), "taxe", 0) / 100); }
    static long miseMin(JsonObject v) {
        JsonObject m = mise(v);
        return m != null ? m.get("m").getAsLong() + Math.max(1, (long) Math.ceil(m.get("m").getAsLong() * 0.05)) : v.get("prix").getAsLong();
    }
    static JsonObject mise(JsonObject v) { return v.has("mise") && v.get("mise").isJsonObject() ? v.getAsJsonObject("mise") : null; }
    static List<JsonObject> ventes(MinecraftServer s) { List<JsonObject> l = new ArrayList<>(); for (JsonElement e : d(s).getAsJsonArray("ventes")) l.add(e.getAsJsonObject()); return l; }
    static List<JsonObject> mesVentes(MinecraftServer s, String u) { List<JsonObject> l = new ArrayList<>(); for (JsonObject v : ventes(s)) if (Jeu.txt(v, "v").equals(u)) l.add(v); return l; }
    static JsonObject vente(MinecraftServer s, long id) { for (JsonObject v : ventes(s)) if (v.get("id").getAsLong() == id) return v; return null; }
    static void retirerVente(MinecraftServer s, long id) {
        JsonArray a = d(s).getAsJsonArray("ventes");
        for (int k = a.size() - 1; k >= 0; k--) if (a.get(k).getAsJsonObject().get("id").getAsLong() == id) a.remove(k);
    }
    static void colis(MinecraftServer s, String u, String texte, String raison) {
        JsonObject C = d(s).getAsJsonObject("colis");
        if (!C.has(u)) C.add(u, new JsonArray());
        JsonObject c = new JsonObject();
        c.addProperty("it", texte); c.addProperty("r", raison); c.addProperty("t", System.currentTimeMillis());
        C.getAsJsonArray(u).add(c);
    }
    /** Remet un objet à un joueur : dans son inventaire s'il est là et a de la place, sinon dans ses colis. */
    static void remettre(MinecraftServer s, String u, String texte, String raison) {
        ServerPlayer p = joueurUid(s, u);
        if (p != null && place(p)) { try { donner(p, deTexte(s, texte)); return; } catch (Exception ignored) { } }
        colis(s, u, texte, raison);
        sauver();
        if (p != null) Txt.dit(p, Txt.l(Txt.t("📦 ", "gold"), Txt.t(raison + " : objet mis dans tes colis (inventaire plein). ", "yellow"), Txt.clic("[Ouvrir]", "aqua", "/hdv colis")));
    }
    static void son(ServerPlayer p, String son, double pitch) { Menus.son(p, son, pitch); }
    static void avertirVendeur(MinecraftServer s, JsonObject v, JsonArray txt) {
        ServerPlayer x = joueurUid(s, Jeu.txt(v, "v"));
        if (x != null) { Txt.dit(x, txt); son(x, "minecraft:entity.experience_orb.pickup", 1.4); } else msg(s, Jeu.txt(v, "v"), txt);
    }

    /** Mettre en vente l'objet tenu en main. */
    static void mettreEnVente(ServerPlayer p, long prix, boolean enchere, int heures) {
        MinecraftServer s = p.server;
        String u = uid(p);
        ItemStack main = p.getMainHandItem();
        if (main.isEmpty()) { Txt.dit(p, Txt.t("Prends en main l'objet à vendre.", "red")); return; }
        if (prix < 1 || prix > 1_000_000_000L) { Txt.dit(p, Txt.t("Prix invalide.", "red")); return; }
        int maxV = ci("maxVentes", 10);
        if (mesVentes(s, u).size() >= maxV) { Txt.dit(p, Txt.t("Tu as déjà " + maxV + " ventes en cours : attends qu'elles se terminent ou retire-en une (/hdv → Mes ventes).", "red")); return; }
        ItemStack copie = main.copy();
        String texte;
        try { texte = versTexte(s, copie); deTexte(s, texte); } catch (Exception e) { Txt.dit(p, Txt.t("Cet objet ne peut pas être vendu.", "red")); return; }
        main.setCount(0);
        JsonObject D = d(s);
        int h = enchere ? Math.max(1, Math.min(ci("enchereMax", 48), heures)) : ci("dureeVente", 72);
        long id = D.get("seq").getAsLong() + 1;
        D.addProperty("seq", id);
        JsonObject v = new JsonObject();
        v.addProperty("id", id); v.addProperty("v", u); v.addProperty("vn", Menus.nomJ(p)); v.addProperty("it", texte);
        v.addProperty("nom", copie.getHoverName().getString()); v.addProperty("n", copie.getCount()); v.addProperty("prix", prix);
        v.addProperty("type", enchere ? "enchere" : "achat"); v.addProperty("fin", System.currentTimeMillis() + h * 3600000L);
        v.add("mise", com.google.gson.JsonNull.INSTANCE); v.addProperty("cree", System.currentTimeMillis());
        D.getAsJsonArray("ventes").add(v);
        sauver();
        String quoi = v.get("n").getAsInt() + " × " + Jeu.txt(v, "nom");
        journal(Menus.nomJ(p) + " met en " + (enchere ? "enchère" : "vente") + " " + quoi + " à " + prix);
        Txt.dit(p, Txt.l(Txt.t("🏷 ", "gold"), Txt.g(quoi, "white"),
            Txt.t(enchere ? " mis aux enchères (départ " + fmt(prix) + ", " + h + " h)." : " mis en vente pour " + fmt(prix) + " (" + h + " h).", "yellow")));
        son(p, "minecraft:entity.villager.yes", 1.2);
        if (enchere) Txt.tous(s, Txt.l(Txt.g("🔨 Enchère : ", "gold"), Txt.t(quoi, "white"), Txt.t(" par " + Menus.nomJ(p) + ", départ " + fmt(prix) + " ", "gray"), Txt.clic("[Voir]", "aqua", "/hdv")));
    }

    static void acheter(ServerPlayer p, long id) {
        MinecraftServer s = p.server;
        JsonObject v = vente(s, id);
        String u = uid(p);
        if (v == null || !Jeu.txt(v, "type").equals("achat") || v.get("fin").getAsLong() <= System.currentTimeMillis()) { Txt.dit(p, Txt.t("Cette vente n'est plus disponible.", "red")); hdv(p); return; }
        if (Jeu.txt(v, "v").equals(u)) { Txt.dit(p, Txt.t("C'est ta propre vente.", "red")); return; }
        long prix = v.get("prix").getAsLong();
        if (!debiter(p, prix)) { Txt.dit(p, Txt.t("Pas assez d'argent : il te faut " + fmt(prix) + " (tu as " + fmt(solde(p)) + ").", "red")); son(p, "minecraft:entity.villager.no", 1); return; }
        retirerVente(s, id);
        long gain = prix - taxe(prix);
        crediter(s, Jeu.txt(v, "v"), Jeu.txt(v, "vn"), gain);
        String quoi = v.get("n").getAsInt() + " × " + Jeu.txt(v, "nom");
        remettre(s, u, Jeu.txt(v, "it"), "Achat de " + Jeu.txt(v, "nom"));
        avertirVendeur(s, v, Txt.l(Txt.g("💰 Vendu : ", "green"), Txt.t(quoi, "white"),
            Txt.t(" à " + Menus.nomJ(p) + " — tu reçois " + fmt(gain) + (taxe(prix) > 0 ? " (taxe " + ci("taxe", 0) + " %)" : "") + ".", "green")));
        sauver();
        journal(Menus.nomJ(p) + " achète " + quoi + " à " + Jeu.txt(v, "vn") + " pour " + prix);
        Txt.dit(p, Txt.l(Txt.g("✔ Achat réussi : ", "green"), Txt.t(quoi + " pour " + fmt(prix) + ".", "green")));
        son(p, "minecraft:entity.experience_orb.pickup", 1);
        hdv(p);
    }

    static void encherir(ServerPlayer p, long id, long montant) {
        MinecraftServer s = p.server;
        JsonObject v = vente(s, id);
        String u = uid(p);
        if (v == null || !Jeu.txt(v, "type").equals("enchere") || v.get("fin").getAsLong() <= System.currentTimeMillis()) { Txt.dit(p, Txt.t("Cette enchère est terminée.", "red")); hdv(p); return; }
        if (Jeu.txt(v, "v").equals(u)) { Txt.dit(p, Txt.t("Tu ne peux pas enchérir sur ta propre vente.", "red")); return; }
        if (montant < miseMin(v)) { Txt.dit(p, Txt.t("La mise minimum est maintenant de " + fmt(miseMin(v)) + ".", "red")); offre(p, id); return; }
        JsonObject m = mise(v);
        boolean dejaMoi = m != null && Jeu.txt(m, "u").equals(u);
        long aPayer = dejaMoi ? montant - m.get("m").getAsLong() : montant;
        if (!debiter(p, aPayer)) { Txt.dit(p, Txt.t("Pas assez d'argent : il te faut " + fmt(aPayer) + " (tu as " + fmt(solde(p)) + ").", "red")); son(p, "minecraft:entity.villager.no", 1); return; }
        // l'ancien meilleur enchérisseur est remboursé
        if (m != null && !dejaMoi) {
            crediter(s, Jeu.txt(m, "u"), Jeu.txt(m, "n"), m.get("m").getAsLong());
            ServerPlayer a = joueurUid(s, Jeu.txt(m, "u"));
            JsonArray txt = Txt.l(Txt.g("🔨 Surenchère : ", "gold"),
                Txt.t(Menus.nomJ(p) + " a misé " + fmt(montant) + " sur " + Jeu.txt(v, "nom") + ". Ta mise de " + fmt(m.get("m").getAsLong()) + " t'est rendue. ", "yellow"), Txt.clic("[Voir]", "aqua", "/hdv"));
            if (a != null) { Txt.dit(a, txt); son(a, "minecraft:block.note_block.bass", 0.8); } else msg(s, Jeu.txt(m, "u"), txt);
        }
        JsonObject nm = new JsonObject();
        nm.addProperty("u", u); nm.addProperty("n", Menus.nomJ(p)); nm.addProperty("m", montant);
        v.add("mise", nm);
        if (v.get("fin").getAsLong() - System.currentTimeMillis() < 60000) v.addProperty("fin", System.currentTimeMillis() + 60000);   // anti « dernière seconde »
        sauver();
        journal(Menus.nomJ(p) + " mise " + montant + " sur la vente " + id + " (" + Jeu.txt(v, "nom") + ")");
        Txt.dit(p, Txt.l(Txt.g("🔨 Mise enregistrée : ", "green"),
            Txt.t(fmt(montant) + " sur " + v.get("n").getAsInt() + " × " + Jeu.txt(v, "nom") + ". L'argent est bloqué jusqu'à la fin (rendu si quelqu'un mise plus).", "green")));
        son(p, "minecraft:block.note_block.pling", 1.5);
        hdv(p);
    }

    /** Fin des ventes et des enchères (toutes les secondes). */
    static void boucle(MinecraftServer s) {
        long t = System.currentTimeMillis();
        List<JsonObject> fini = new ArrayList<>();
        for (JsonObject v : ventes(s)) if (v.get("fin").getAsLong() <= t) fini.add(v);
        if (fini.isEmpty()) return;
        for (JsonObject v : fini) {
            retirerVente(s, v.get("id").getAsLong());
            JsonObject m = mise(v);
            String nom = Jeu.txt(v, "nom");
            if (Jeu.txt(v, "type").equals("enchere") && m != null) {
                long mm = m.get("m").getAsLong(), gain = mm - taxe(mm);
                crediter(s, Jeu.txt(v, "v"), Jeu.txt(v, "vn"), gain);
                remettre(s, Jeu.txt(m, "u"), Jeu.txt(v, "it"), "Enchère gagnée : " + nom);
                ServerPlayer g = joueurUid(s, Jeu.txt(m, "u"));
                JsonArray tg = Txt.l(Txt.g("🏆 Enchère gagnée : ", "gold"), Txt.t(v.get("n").getAsInt() + " × " + nom + " pour " + fmt(mm) + " !", "yellow"));
                if (g != null) { Txt.dit(g, tg); son(g, "minecraft:ui.toast.challenge_complete", 1); } else msg(s, Jeu.txt(m, "u"), tg);
                avertirVendeur(s, v, Txt.l(Txt.g("🔨 Enchère terminée : ", "green"), Txt.t(nom + " vendu à " + Jeu.txt(m, "n") + " pour " + fmt(mm) + " — tu reçois " + fmt(gain) + ".", "green")));
                journal("enchère " + v.get("id").getAsLong() + " (" + nom + ") gagnée par " + Jeu.txt(m, "n") + " pour " + mm);
            } else {
                boolean ench = Jeu.txt(v, "type").equals("enchere");
                remettre(s, Jeu.txt(v, "v"), Jeu.txt(v, "it"), (ench ? "Enchère sans offre" : "Vente expirée") + " : " + nom);
                avertirVendeur(s, v, Txt.l(Txt.t("⌛ ", "gray"), Txt.t((ench ? "Personne n'a enchéri sur " : "Ta vente a expiré : ") + nom + ". L'objet t'est rendu.", "gray")));
            }
        }
        sauver();
    }

    // ------------------------------------------------------------ menus de l'hôtel des ventes
    static JsonObject etat(ServerPlayer p) {
        return HDV.computeIfAbsent(p.getUUID(), k -> { JsonObject o = new JsonObject(); o.addProperty("page", 0); o.addProperty("filtre", "tout"); o.addProperty("mode", "achat"); return o; });
    }
    static String reste(long ms) { return ms < 60000 ? Math.max(1, Math.round(ms / 1000.0)) + " s" : Menus.duree(ms); }
    static List<Object> lignesVente(JsonObject v, String u) {
        List<Object> L = new ArrayList<>();
        L.add(Txt.t(" ", "gray"));
        JsonObject m = mise(v);
        if (Jeu.txt(v, "type").equals("achat")) L.add(Txt.g("💰 Prix : " + fmt(v.get("prix").getAsLong()), "gold"));
        else if (m != null) { L.add(Txt.g("🔨 Meilleure offre : " + fmt(m.get("m").getAsLong()), "gold")); boolean moi = Jeu.txt(m, "u").equals(u); L.add(Txt.t("   par " + Jeu.txt(m, "n") + (moi ? " (toi)" : ""), moi ? "green" : "gray")); }
        else L.add(Txt.g("🔨 Mise de départ : " + fmt(v.get("prix").getAsLong()), "gold"));
        L.add(Txt.t("Vendeur : " + Jeu.txt(v, "vn"), "gray"));
        L.add(Txt.t("⌛ Fin dans " + reste(v.get("fin").getAsLong() - System.currentTimeMillis()), "gray"));
        L.add(Txt.t(" ", "gray"));
        if (Jeu.txt(v, "v").equals(u)) L.add(Txt.t("C'est ta vente", "aqua"));
        else L.add(Txt.t(Jeu.txt(v, "type").equals("achat") ? "▶ Clic : acheter" : "▶ Clic : enchérir", "yellow"));
        return L;
    }

    static void hdv(ServerPlayer p) {
        MinecraftServer s = p.server;
        JsonObject E = etat(p);
        String u = uid(p), filtre = Jeu.txt(E, "filtre");
        long t = System.currentTimeMillis();
        List<JsonObject> liste = new ArrayList<>();
        for (JsonObject v : ventes(s)) if (v.get("fin").getAsLong() > t && (filtre.equals("tout") || Jeu.txt(v, "type").equals(filtre))) liste.add(v);
        liste.sort((a, b) -> Long.compare(b.get("cree").getAsLong(), a.get("cree").getAsLong()));
        int pages = Math.max(1, (liste.size() + 44) / 45);
        int page = Math.min(E.get("page").getAsInt(), pages - 1);
        E.addProperty("page", page);
        JsonArray mesColis = Jeu.arr(d(s).getAsJsonObject("colis"), u);
        int nbColis = mesColis.size();
        Gui.ouvrir(p, Txt.c(s, Txt.t("🏛 Hôtel des ventes — " + liste.size() + " objet" + (liste.size() > 1 ? "s" : ""), "dark_blue")), 6, gui -> {
            for (int k = 0; k < 45 && page * 45 + k < liste.size(); k++) {
                JsonObject v = liste.get(page * 45 + k);
                long id = v.get("id").getAsLong();
                gui.slot(k % 9, k / 9, affiche(s, Jeu.txt(v, "it"), lignesVente(v, u), Jeu.txt(v, "nom")), () -> {
                    if (Jeu.txt(v, "v").equals(u)) mesVentesMenu(p);
                    else if (Jeu.txt(v, "type").equals("achat")) confirmerAchat(p, id);
                    else offre(p, id);
                });
            }
            for (int x = 0; x < 9; x++) gui.slot(x, 5, Gui.vitre(s, "blue"));
            if (page > 0) Gui.bouton2(s, gui, 0, 5, "minecraft:arrow", Txt.t("◀ Page " + page, "yellow"), null, () -> { E.addProperty("page", page - 1); hdv(p); });
            String[] F = switch (filtre) { case "achat" -> new String[] { "Achat immédiat", "minecraft:emerald" }; case "enchere" -> new String[] { "Enchères", "minecraft:golden_axe" }; default -> new String[] { "Tout", "minecraft:hopper" }; };
            Gui.bouton2(s, gui, 1, 5, F[1], Txt.g("🔎 Afficher : " + F[0], "aqua"), List.of("Clic : changer de filtre"), () -> {
                E.addProperty("filtre", filtre.equals("tout") ? "achat" : filtre.equals("achat") ? "enchere" : "tout"); E.addProperty("page", 0); hdv(p); });
            Gui.bouton2(s, gui, 2, 5, "minecraft:chest", Txt.g("🏷 Mes ventes (" + mesVentes(s, u).size() + "/" + ci("maxVentes", 10) + ")", "gold"), List.of("Voir ou retirer tes ventes"), () -> mesVentesMenu(p));
            Gui.bouton2(s, gui, 3, 5, nbColis > 0 ? "minecraft:barrel" : (Menus.ancien() ? "minecraft:chest" : "minecraft:bundle"), Txt.g("📦 Mes colis (" + nbColis + ")", nbColis > 0 ? "green" : "gray"),
                List.of("Objets gagnés ou rendus à récupérer"), () -> colisMenu(p), null, nbColis > 0);
            Gui.bouton2(s, gui, 4, 5, "minecraft:sunflower", Txt.g("💰 " + fmt(solde(p)), "gold"), List.of("Ton argent sur ce serveur" + (sg() ? " (coins StoneBlock)" : "")), null);
            Gui.bouton2(s, gui, 5, 5, "minecraft:writable_book", Txt.g("❓ Comment vendre ?", "white"), List.of(
                Txt.t("Prends l'objet en main, puis :", "gray"),
                Txt.t("/hdv vendre <prix>", "yellow"), Txt.t("  vente à prix fixe (" + ci("dureeVente", 72) + " h)", "gray"),
                Txt.t("/hdv enchere <départ> [heures]", "yellow"), Txt.t("  enchère (1 à " + ci("enchereMax", 48) + " h)", "gray"),
                Txt.t("Taxe sur les ventes : " + ci("taxe", 0) + " %", "gray")), null);
            if (Jeu.oui(C(), "shop")) Gui.bouton2(s, gui, 6, 5, "minecraft:emerald", Txt.g("🛒 Shop du serveur", "green"), List.of("Acheter et vendre des ressources"), () -> shop(p));
            Gui.bouton2(s, gui, 7, 5, "minecraft:barrier", Txt.t("Fermer", "red"), null, () -> Gui.fermer(p));
            if (page < pages - 1) Gui.bouton2(s, gui, 8, 5, "minecraft:arrow", Txt.t("Page " + (page + 2) + " ▶", "yellow"), null, () -> { E.addProperty("page", page + 1); hdv(p); });
        });
    }

    static void confirmerAchat(ServerPlayer p, long id) {
        MinecraftServer s = p.server;
        JsonObject v = vente(s, id);
        if (v == null) { hdv(p); return; }
        long prix = v.get("prix").getAsLong();
        Gui.ouvrir(p, Txt.c(s, Txt.t("Acheter pour " + fmt(prix) + " ?", "dark_green")), 3, gui -> {
            gui.slot(4, 1, affiche(s, Jeu.txt(v, "it"), List.of(Txt.t(" ", null), Txt.g("Prix : " + fmt(prix), "gold"), Txt.t("Vendeur : " + Jeu.txt(v, "vn"), "gray")), Jeu.txt(v, "nom")));
            Gui.bouton2(s, gui, 2, 1, "minecraft:lime_concrete", Txt.g("✔ Acheter pour " + fmt(prix), "green"), List.of("Ton argent : " + fmt(solde(p))), () -> acheter(p, id));
            Gui.bouton2(s, gui, 6, 1, "minecraft:red_concrete", Txt.g("✖ Annuler", "red"), null, () -> hdv(p));
        });
    }

    static void offre(ServerPlayer p, long id) {
        MinecraftServer s = p.server;
        JsonObject v = vente(s, id);
        if (v == null || v.get("fin").getAsLong() <= System.currentTimeMillis()) { hdv(p); return; }
        String u = uid(p);
        JsonObject m = mise(v);
        long min = miseMin(v), base = m != null ? m.get("m").getAsLong() : v.get("prix").getAsLong();
        Object[][] choix = { { min, "minecraft:gold_nugget", "Mise minimum" }, { Math.max(min, (long) Math.ceil(base * 1.25)), "minecraft:gold_ingot", "+25 %" }, { Math.max(min, base * 2), "minecraft:gold_block", "×2" } };
        boolean enTete = m != null && Jeu.txt(m, "u").equals(u);
        Gui.ouvrir(p, Txt.c(s, Txt.t("🔨 Enchérir sur " + Jeu.txt(v, "nom"), "dark_purple")), 3, gui -> {
            List<Object> l = lignesVente(v, u);
            gui.slot(4, 0, affiche(s, Jeu.txt(v, "it"), l.subList(0, Math.max(0, l.size() - 2)), Jeu.txt(v, "nom")));
            for (int k = 0; k < choix.length; k++) {
                long montant = (long) choix[k][0];
                Gui.bouton2(s, gui, 2 + k * 2, 1, (String) choix[k][1], Txt.g("🔨 Miser " + fmt(montant), "gold"),
                    List.of((String) choix[k][2], "Ton argent : " + fmt(solde(p)), enTete ? "Tu es déjà en tête : seule la différence est prélevée" : "L'argent est bloqué, et rendu si quelqu'un mise plus"),
                    () -> encherir(p, id, montant));
            }
            Gui.bouton2(s, gui, 0, 2, "minecraft:arrow", Txt.t("◀ Retour", "yellow"), null, () -> hdv(p));
        });
    }

    static void mesVentesMenu(ServerPlayer p) {
        MinecraftServer s = p.server;
        String u = uid(p);
        List<JsonObject> L = mesVentes(s, u);
        Gui.ouvrir(p, Txt.c(s, Txt.t("🏷 Mes ventes (" + L.size() + "/" + ci("maxVentes", 10) + ")", "dark_blue")), 4, gui -> {
            for (int k = 0; k < Math.min(27, L.size()); k++) {
                JsonObject v = L.get(k);
                long id = v.get("id").getAsLong();
                List<Object> lignes = new ArrayList<>(lignesVente(v, u));
                lignes.remove(lignes.size() - 1);
                boolean bloque = Jeu.txt(v, "type").equals("enchere") && mise(v) != null;
                lignes.add(bloque ? Txt.t("Une offre existe : impossible de retirer", "red") : Txt.t("▶ Clic : retirer la vente", "yellow"));
                gui.slot(k % 9, k / 9, affiche(s, Jeu.txt(v, "it"), lignes, Jeu.txt(v, "nom")), () -> {
                    JsonObject w = vente(s, id);
                    if (w == null) { mesVentesMenu(p); return; }
                    if (Jeu.txt(w, "type").equals("enchere") && mise(w) != null) { Txt.dit(p, Txt.t("Quelqu'un a déjà enchéri : la vente ira jusqu'au bout.", "red")); return; }
                    retirerVente(s, id); sauver();
                    remettre(s, u, Jeu.txt(w, "it"), "Vente retirée : " + Jeu.txt(w, "nom"));
                    Txt.dit(p, Txt.t("Vente retirée : " + Jeu.txt(w, "nom") + ".", "yellow"));
                    mesVentesMenu(p);
                });
            }
            if (L.isEmpty()) gui.slot(4, 1, Gui.objet(s, "minecraft:paper", 1, Txt.t("Aucune vente en cours", "gray"), List.of("Prends un objet en main et tape", Txt.t("/hdv vendre <prix>", "yellow")), false));
            Gui.bouton2(s, gui, 0, 3, "minecraft:arrow", Txt.t("◀ Hôtel des ventes", "yellow"), null, () -> hdv(p));
            Gui.bouton2(s, gui, 4, 3, "minecraft:barrel", Txt.t("📦 Mes colis", "green"), null, () -> colisMenu(p));
        });
    }

    static void colisMenu(ServerPlayer p) {
        MinecraftServer s = p.server;
        String u = uid(p);
        JsonObject C = d(s).getAsJsonObject("colis");
        JsonArray L = Jeu.arr(C, u);
        Gui.ouvrir(p, Txt.c(s, Txt.t("📦 Mes colis (" + L.size() + ")", "dark_green")), 6, gui -> {
            for (int k = 0; k < Math.min(45, L.size()); k++) {
                JsonObject c = L.get(k).getAsJsonObject();
                gui.slot(k % 9, k / 9, affiche(s, Jeu.txt(c, "it"), List.of(Txt.t(" ", null), Txt.t(Jeu.txt(c, "r"), "gray"), Txt.t("▶ Clic : récupérer", "yellow")), "Objet"), () -> {
                    if (!place(p)) { Txt.dit(p, Txt.t("Ton inventaire est plein.", "red")); return; }
                    JsonArray liste = Jeu.arr(d(s).getAsJsonObject("colis"), u);
                    int idx = -1;
                    for (int x = 0; x < liste.size(); x++) if (liste.get(x) == c) idx = x;
                    if (idx < 0) { colisMenu(p); return; }
                    liste.remove(idx);
                    if (liste.size() == 0) d(s).getAsJsonObject("colis").remove(u);
                    sauver();
                    try { donner(p, deTexte(s, Jeu.txt(c, "it"))); } catch (Exception e) { Txt.dit(p, Txt.t("Objet illisible sur ce serveur.", "red")); }
                    son(p, "minecraft:entity.item.pickup", 1);
                    colisMenu(p);
                });
            }
            if (L.size() == 0) gui.slot(4, 2, Gui.objet(s, Menus.ancien() ? "minecraft:chest" : "minecraft:bundle", 1, Txt.t("Aucun colis", "gray")));
            for (int x = 0; x < 9; x++) gui.slot(x, 5, Gui.vitre(s, "green"));
            Gui.bouton2(s, gui, 0, 5, "minecraft:arrow", Txt.t("◀ Hôtel des ventes", "yellow"), null, () -> hdv(p));
        });
    }

    // ------------------------------------------------------------ shop du serveur
    static String id(ItemStack st) { return BuiltInRegistries.ITEM.getKey(st.getItem()).toString(); }
    static int nombre(ServerPlayer p, String id) {
        int n = 0;
        for (int k = 0; k < 36; k++) { ItemStack st = p.getInventory().getItem(k); if (!st.isEmpty() && id(st).equals(id) && !st.isDamaged()) n += st.getCount(); }
        return n;
    }
    static int retirer(ServerPlayer p, String id, int n) {
        int reste = n;
        for (int k = 0; k < 36 && reste > 0; k++) {
            ItemStack st = p.getInventory().getItem(k);
            if (!st.isEmpty() && id(st).equals(id) && !st.isDamaged()) { int q = Math.min(reste, st.getCount()); st.shrink(q); reste -= q; }
        }
        return n - reste;
    }
    static JsonArray catalogue() { return Jeu.arr(C(), "catalogue"); }

    static void shop(ServerPlayer p) {
        MinecraftServer s = p.server;
        if (!Jeu.oui(C(), "shop")) { Txt.dit(p, Txt.t("Il n'y a pas de shop sur ce serveur : utilise l'hôtel des ventes (/hdv).", "yellow")); return; }
        List<Integer> cats = new ArrayList<>();
        for (int k = 0; k < catalogue().size(); k++) {
            for (JsonElement x : Jeu.arr(catalogue().get(k).getAsJsonObject(), "items")) if (Gui.existe(Jeu.txt(x.getAsJsonObject(), "id"))) { cats.add(k); break; }
        }
        int rangs = Math.min(6, Math.max(3, (cats.size() + 6) / 7 + 2));
        Gui.ouvrir(p, Txt.c(s, Txt.t("🛒 Shop du serveur", "dark_green")), rangs, gui -> {
            for (int k = 0; k < Math.min(cats.size(), (rangs - 2) * 7); k++) {
                int ci = cats.get(k);
                JsonObject c = catalogue().get(ci).getAsJsonObject();
                Gui.bouton2(s, gui, 1 + k % 7, 1 + k / 7, Jeu.txt(c, "icone"), Txt.g(Jeu.txt(c, "nom"), "green"), List.of(Jeu.arr(c, "items").size() + " objets", "▶ Clic : ouvrir"),
                    () -> { etat(p).addProperty("page", 0); shopCat(p, ci); });
            }
            Gui.bouton2(s, gui, 0, rangs - 1, "minecraft:sunflower", Txt.g("💰 " + fmt(solde(p)), "gold"), null, null);
            Gui.bouton2(s, gui, 4, rangs - 1, "minecraft:gold_block", Txt.g("🏛 Hôtel des ventes", "gold"), List.of("Acheter et vendre entre joueurs"), () -> hdv(p));
            Gui.bouton2(s, gui, 8, rangs - 1, "minecraft:barrier", Txt.t("Fermer", "red"), null, () -> Gui.fermer(p));
        });
    }

    static void shopCat(ServerPlayer p, int ci) {
        MinecraftServer s = p.server;
        if (ci < 0 || ci >= catalogue().size()) { shop(p); return; }
        JsonObject c = catalogue().get(ci).getAsJsonObject(), E = etat(p);
        boolean vente = Jeu.txt(E, "mode").equals("vente");
        List<JsonObject> items = new ArrayList<>();
        for (JsonElement e : Jeu.arr(c, "items")) {
            JsonObject x = e.getAsJsonObject();
            if (Gui.existe(Jeu.txt(x, "id")) && (vente ? Jeu.nb(x, "vente", 0) > 0 : Jeu.nb(x, "achat", 0) > 0)) items.add(x);
        }
        Gui.ouvrir(p, Txt.c(s, Txt.t((vente ? "💵 Vendre — " : "🛒 Acheter — ") + Jeu.txt(c, "nom"), vente ? "dark_red" : "dark_green")), 6, gui -> {
            for (int k = 0; k < Math.min(45, items.size()); k++) {
                JsonObject x = items.get(k);
                String id = Jeu.txt(x, "id");
                long pa = (long) Jeu.nb(x, "achat", 0), pv = (long) Jeu.nb(x, "vente", 0);
                int possede = vente ? nombre(p, id) : 0;
                List<Object> lore = vente
                    ? List.of(Txt.g("Prix de vente : " + fmt(pv) + " / unité", "gold"), Txt.t("Tu en as : " + possede, possede > 0 ? "green" : "gray"), Txt.t(" ", null),
                        Txt.t("▶ Clic gauche : vendre 1", "yellow"), Txt.t("▶ Clic droit : tout vendre (" + fmt(possede * pv) + ")", "yellow"))
                    : List.of(Txt.g("Prix : " + fmt(pa) + " / unité", "gold"), pv > 0 ? Txt.t("Revente au shop : " + fmt(pv), "gray") : Txt.t("Ne se revend pas au shop", "dark_gray"), Txt.t(" ", null),
                        Txt.t("▶ Clic gauche : acheter 1", "yellow"), Txt.t("▶ Clic droit : acheter 16 (" + fmt(16 * pa) + ")", "yellow"));
                JsonObject l = new JsonObject();
                l.addProperty("item", id); l.addProperty("min", 1);
                gui.slot(k % 9, k / 9, Menus.icone(s, l, 1, lore, false),
                    () -> { if (vente) vendre(p, ci, x, 1); else acheterShop(p, ci, x, 1); },
                    () -> { if (vente) vendre(p, ci, x, nombre(p, id)); else acheterShop(p, ci, x, 16); });
            }
            if (items.isEmpty()) gui.slot(4, 2, Gui.objet(s, "minecraft:paper", 1, Txt.t(vente ? "Rien à vendre dans cette catégorie" : "Rien à acheter dans cette catégorie", "gray")));
            for (int xx = 0; xx < 9; xx++) gui.slot(xx, 5, Gui.vitre(s, vente ? "red" : "lime"));
            Gui.bouton2(s, gui, 0, 5, "minecraft:arrow", Txt.t("◀ Catégories", "yellow"), null, () -> shop(p));
            Gui.bouton2(s, gui, 3, 5, vente ? "minecraft:emerald" : "minecraft:gold_ingot", Txt.g(vente ? "🛒 Passer en mode ACHAT" : "💵 Passer en mode VENTE", vente ? "green" : "red"),
                List.of(vente ? "Acheter des objets au shop" : "Vendre tes objets au shop"), () -> { E.addProperty("mode", vente ? "achat" : "vente"); shopCat(p, ci); });
            Gui.bouton2(s, gui, 5, 5, "minecraft:sunflower", Txt.g("💰 " + fmt(solde(p)), "gold"), null, null);
            Gui.bouton2(s, gui, 8, 5, "minecraft:barrier", Txt.t("Fermer", "red"), null, () -> Gui.fermer(p));
        });
    }

    static void acheterShop(ServerPlayer p, int ci, JsonObject x, int n) {
        long total = (long) Jeu.nb(x, "achat", 0) * n;
        if (!debiter(p, total)) { Txt.dit(p, Txt.t("Pas assez d'argent : " + fmt(total) + " nécessaires (tu as " + fmt(solde(p)) + ").", "red")); son(p, "minecraft:entity.villager.no", 1); return; }
        Jeu.serveur(p.server, "give " + Menus.nomJ(p) + " " + Jeu.txt(x, "id") + " " + n);
        journal(Menus.nomJ(p) + " achète au shop " + n + " × " + Jeu.txt(x, "id") + " pour " + total);
        son(p, "minecraft:entity.experience_orb.pickup", 1.2);
        shopCat(p, ci);
    }

    static void vendre(ServerPlayer p, int ci, JsonObject x, int n) {
        if (n <= 0) { Txt.dit(p, Txt.t("Tu n'as pas cet objet (ou il est abîmé).", "red")); return; }
        int fait = retirer(p, Jeu.txt(x, "id"), n);
        if (fait == 0) return;
        long gain = fait * (long) Jeu.nb(x, "vente", 0);
        crediter(p.server, uid(p), Menus.nomJ(p), gain);
        journal(Menus.nomJ(p) + " vend au shop " + fait + " × " + Jeu.txt(x, "id") + " pour " + gain);
        Txt.dit(p, Txt.l(Txt.t("💵 Vendu : ", "green"), Txt.t(fait + " × " + Menus.nomFr(Jeu.txt(x, "id")) + " → +" + fmt(gain), "gold")));
        son(p, "minecraft:entity.experience_orb.pickup", 1.6);
        shopCat(p, ci);
    }

    // ------------------------------------------------------------ connexion : crédits en attente, messages, colis
    static void connexion(ServerPlayer p) {
        MinecraftServer s = p.server;
        JsonObject D = d(s);
        String u = uid(p);
        JsonObject A = D.getAsJsonObject("attente");
        if (A.has(u) && sg()) {
            long n = A.get(u).getAsLong();
            sg("depositBalance", p, (double) n);
            Txt.dit(p, Txt.t("💰 Tu as reçu " + fmt(n) + " pendant ton absence.", "gold"));
            A.remove(u);
            sauver();
        }
        JsonObject M = D.getAsJsonObject("msgs");
        if (M.has(u)) { for (JsonElement m : M.getAsJsonArray(u)) Txt.dit(p, m); M.remove(u); sauver(); }
        int n = Jeu.arr(D.getAsJsonObject("colis"), u).size();
        if (n > 0) Txt.dit(p, Txt.l(Txt.t("📦 Tu as " + n + " colis à récupérer. ", "gold"), Txt.clic("[Ouvrir]", "aqua", "/hdv colis")));
    }

    /** Solde de chaque joueur dans le score pmc_argent (affiché par la barre d'infos du mod PlanetMC). */
    static void scores(MinecraftServer s) {
        Gui.M().objectif(s, "pmc_argent", "dummy");
        for (ServerPlayer p : s.getPlayerList().getPlayers()) Gui.M().score(p, "pmc_argent", (int) Math.max(-2_000_000_000L, Math.min(2_000_000_000L, solde(p))));
    }

    // ------------------------------------------------------------ commandes
    private static int cmd(CommandContext<CommandSourceStack> ctx, BiConsumer<ServerPlayer, CommandContext<CommandSourceStack>> f) {
        ServerPlayer p = ctx.getSource().getPlayer();
        if (p == null || !Jeu.menusJava()) return 0;
        if (!actif()) { Txt.dit(p, Txt.t("Il n'y a pas d'économie sur ce serveur.", "gray")); return 0; }
        try { f.accept(p, ctx); } catch (Exception e) { Jeu.LOG.error("[Economie] {}", e.toString()); Txt.dit(p, Txt.t("Erreur : " + e, "red")); }
        return 1;
    }

    static void commandes(CommandDispatcher<CommandSourceStack> d) {
        for (String n : List.of("argent", "money", "bal"))
            d.register(Commands.literal(n).executes(ctx -> cmd(ctx, (p, c) -> Txt.dit(p, Txt.l(Txt.t("💰 Ton argent : ", "gold"), Txt.g(fmt(solde(p)), "yellow"))))));
        for (String n : List.of("payer", "pay"))
            d.register(Commands.literal(n).then(Commands.argument("joueur", StringArgumentType.word()).then(Commands.argument("montant", IntegerArgumentType.integer(1)).executes(ctx -> cmd(ctx, (p, c) -> {
                String nom = StringArgumentType.getString(c, "joueur");
                int m = IntegerArgumentType.getInteger(c, "montant");
                ServerPlayer x = p.server.getPlayerList().getPlayerByName(nom);
                if (x == null) { Txt.dit(p, Txt.t(nom + " n'est pas connecté.", "red")); return; }
                if (x == p) { Txt.dit(p, Txt.t("Tu ne peux pas te payer toi-même.", "red")); return; }
                if (!debiter(p, m)) { Txt.dit(p, Txt.t("Pas assez d'argent (tu as " + fmt(solde(p)) + ").", "red")); return; }
                crediter(p.server, uid(x), Menus.nomJ(x), m);
                journal(Menus.nomJ(p) + " paie " + m + " à " + Menus.nomJ(x));
                Txt.dit(p, Txt.t("💸 Tu as envoyé " + fmt(m) + " à " + Menus.nomJ(x) + ".", "green"));
                Txt.dit(x, Txt.t("💰 " + Menus.nomJ(p) + " t'a envoyé " + fmt(m) + ".", "gold"));
                son(x, "minecraft:entity.experience_orb.pickup", 1);
            })))));
        for (String n : List.of("hdv", "ah"))
            d.register(Commands.literal(n).executes(ctx -> cmd(ctx, (p, c) -> { etat(p).addProperty("page", 0); hdv(p); }))
                .then(Commands.literal("vendre").then(Commands.argument("prix", IntegerArgumentType.integer(1)).executes(ctx -> cmd(ctx, (p, c) -> mettreEnVente(p, IntegerArgumentType.getInteger(c, "prix"), false, 0)))))
                .then(Commands.literal("enchere").then(Commands.argument("prix", IntegerArgumentType.integer(1)).executes(ctx -> cmd(ctx, (p, c) -> mettreEnVente(p, IntegerArgumentType.getInteger(c, "prix"), true, 24)))
                    .then(Commands.argument("heures", IntegerArgumentType.integer(1, 168)).executes(ctx -> cmd(ctx, (p, c) -> mettreEnVente(p, IntegerArgumentType.getInteger(c, "prix"), true, IntegerArgumentType.getInteger(c, "heures")))))))
                .then(Commands.literal("ventes").executes(ctx -> cmd(ctx, (p, c) -> mesVentesMenu(p))))
                .then(Commands.literal("colis").executes(ctx -> cmd(ctx, (p, c) -> colisMenu(p)))));
        for (String n : List.of("shop", "magasin")) d.register(Commands.literal(n).executes(ctx -> cmd(ctx, (p, c) -> shop(p))));
        d.register(Commands.literal("baltop").executes(ctx -> cmd(ctx, (p, c) -> {
            if (sg()) { Txt.dit(p, Txt.t("Classement des coins : utilise celui du modpack.", "gray")); return; }
            JsonObject D = d(p.server), S = D.getAsJsonObject("soldes"), N = D.getAsJsonObject("noms");
            List<String> u = new ArrayList<>(S.keySet());
            u.sort((a, b) -> Long.compare(S.get(b).getAsLong(), S.get(a).getAsLong()));
            Txt.dit(p, Txt.g("🏆 Les plus riches du serveur", "gold"));
            for (int k = 0; k < Math.min(10, u.size()); k++)
                Txt.dit(p, Txt.l(Txt.t(" " + (k + 1) + ". ", "yellow"), Txt.t((N.has(u.get(k)) ? N.get(u.get(k)).getAsString() : "?") + " ", "white"), Txt.t(fmt(S.get(u.get(k)).getAsLong()), "gold")));
        })));
        // administration (opérateurs, console comprise)
        LiteralArgumentBuilder<CommandSourceStack> eco = Commands.literal("eco").requires(src -> src.hasPermission(2));
        for (String a : List.of("donner", "retirer", "definir"))
            eco = eco.then(Commands.literal(a).then(Commands.argument("joueur", StringArgumentType.word()).then(Commands.argument("montant", IntegerArgumentType.integer(0)).executes(ctx -> admin(ctx, a)))));
        d.register(eco);
    }

    private static int admin(CommandContext<CommandSourceStack> ctx, String action) {
        MinecraftServer s = ctx.getSource().getServer();
        String nom = StringArgumentType.getString(ctx, "joueur");
        long n = IntegerArgumentType.getInteger(ctx, "montant");
        ServerPlayer src = ctx.getSource().getPlayer(), c = s.getPlayerList().getPlayerByName(nom);
        BiConsumer<String, String> rep = (t, col) -> { if (src != null) Txt.dit(src, Txt.t(t, col)); else Jeu.LOG.info("[Economie] {}", t); };
        if (!Jeu.menusJava() || !actif()) { rep.accept("Pas d'économie sur ce serveur.", "red"); return 0; }
        if (sg() && c == null) { rep.accept(nom + " doit être connecté (coins StoneBlock).", "red"); return 0; }
        JsonObject D = d(s);
        String u = c != null ? uid(c) : null;
        if (u == null) for (String k : D.getAsJsonObject("noms").keySet()) if (D.getAsJsonObject("noms").get(k).getAsString().equalsIgnoreCase(nom)) u = k;
        if (u == null) { rep.accept("Joueur inconnu : " + nom, "red"); return 0; }
        JsonObject S = D.getAsJsonObject("soldes");
        switch (action) {
            case "donner" -> crediter(s, u, c != null ? Menus.nomJ(c) : D.getAsJsonObject("noms").get(u).getAsString(), n);
            case "retirer" -> {
                if (c != null) { if (!debiter(c, Math.min(n, solde(c)))) return 0; }
                else { S.addProperty(u, Math.max(0, (S.has(u) ? S.get(u).getAsLong() : 0) - n)); sauver(); }
            }
            default -> { if (sg()) sg("setBalance", c, (double) n); else { S.addProperty(u, n); sauver(); } }
        }
        journal((src != null ? Menus.nomJ(src) : "console") + " : eco " + action + " " + nom + " " + n);
        rep.accept("OK : " + nom + " a maintenant " + fmt(c != null ? solde(c) : S.get(u).getAsLong()) + ".", "green");
        return 1;
    }

    private Economie() {}
}
