package fr.planetmc.mod;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Progression commune au réseau : cadeau du jour (série de 7 jours), succès + titres, pass de saison (mensuel).
 * Fonctionne pour tous les joueurs (commandes /cadeau, /succes, /pass, /titre) ; le mod côté client ajoute les écrans.
 */
public final class Progression {
    // ------------------------------------------------------------------ titres
    public record Titre(String nom, ChatFormatting couleur) {}
    static final Map<String, Titre> TITRES = new LinkedHashMap<>();
    static {
        TITRES.put("voyageur", new Titre("Voyageur", ChatFormatting.GRAY));
        TITRES.put("fidele", new Titre("Fidèle", ChatFormatting.GREEN));
        TITRES.put("inebranlable", new Titre("Inébranlable", ChatFormatting.GOLD));
        TITRES.put("citoyen", new Titre("Citoyen", ChatFormatting.AQUA));
        TITRES.put("ambassadeur", new Titre("Ambassadeur", ChatFormatting.GOLD));
        TITRES.put("habitue", new Titre("Habitué", ChatFormatting.BLUE));
        TITRES.put("veteran", new Titre("Vétéran", ChatFormatting.DARK_PURPLE));
        TITRES.put("chanceux", new Titre("Chanceux", ChatFormatting.YELLOW));
        TITRES.put("collectionneur", new Titre("Collectionneur", ChatFormatting.LIGHT_PURPLE));
        TITRES.put("aventurier", new Titre("Aventurier", ChatFormatting.GREEN));
        TITRES.put("chasseur", new Titre("Chasseur", ChatFormatting.RED));
        TITRES.put("mineur", new Titre("Mineur", ChatFormatting.DARK_GRAY));
        TITRES.put("tueur_etoiles", new Titre("Tueur d'étoiles", ChatFormatting.DARK_RED));
        TITRES.put("legende", new Titre("Légende", ChatFormatting.GOLD));
        TITRES.put("populaire", new Titre("Populaire", ChatFormatting.LIGHT_PURPLE));
        TITRES.put("explorateur", new Titre("Explorateur", ChatFormatting.DARK_AQUA));
        TITRES.put("astronaute", new Titre("Astronaute", ChatFormatting.AQUA));
        TITRES.put("etoile", new Titre("Étoile VIP", ChatFormatting.YELLOW));
    }

    // ------------------------------------------------------------------ succès
    public record Succes(String id, String nom, String desc, String source, long but, String titre, String icone) {}
    static final List<Succes> SUCCES = List.of(
        new Succes("bienvenue", "Bienvenue !", "Se connecter sur PlanetMC", "jours", 1, "voyageur", "minecraft:oak_sapling"),
        new Succes("serie7", "Une semaine pile", "Série de 7 cadeaux du jour d'affilée", "serie", 7, "fidele", "minecraft:clock"),
        new Succes("serie30", "Inarrêtable", "Série de 30 cadeaux du jour d'affilée", "serie", 30, "inebranlable", "minecraft:recovery_compass"),
        new Succes("votes10", "Bon citoyen", "Voter 10 fois", "votes", 10, "citoyen", "minecraft:paper"),
        new Succes("votes100", "Ambassadeur", "Voter 100 fois", "votes", 100, "ambassadeur", "minecraft:writable_book"),
        new Succes("temps10", "Habitué", "Jouer 10 heures", "temps", 600, "habitue", "minecraft:clock"),
        new Succes("temps100", "Vétéran", "Jouer 100 heures", "temps", 6000, "veteran", "minecraft:netherite_helmet"),
        new Succes("box10", "Chanceux", "Ouvrir 10 box", "boxes", 10, "chanceux", "minecraft:chest"),
        new Succes("box100", "Collectionneur", "Ouvrir 100 box", "boxes", 100, "collectionneur", "minecraft:ender_chest"),
        new Succes("quetes30", "Aventurier", "Réussir 30 quêtes du jour", "quetes", 30, "aventurier", "minecraft:map"),
        new Succes("monstres1000", "Chasseur", "Vaincre 1 000 monstres", "monstres", 1000, "chasseur", "minecraft:iron_sword"),
        new Succes("blocs20000", "Mineur de fond", "Casser 20 000 blocs", "blocs", 20000, "mineur", "minecraft:diamond_pickaxe"),
        new Succes("boss1", "Tueur d'étoiles", "Vaincre le boss d'un événement", "boss", 1, "tueur_etoiles", "minecraft:wither_skeleton_skull"),
        new Succes("boss10", "Légende", "Vaincre 10 boss d'événement", "boss", 10, "legende", "minecraft:nether_star"),
        new Succes("amis5", "Populaire", "Avoir 5 amis", "amis", 5, "populaire", "minecraft:cake"),
        new Succes("pass30", "Astronaute", "Atteindre le palier 30 du pass", "palier", 30, "astronaute", "minecraft:elytra"));

    static long valeur(ServerPlayer p, String source, JsonObject profil) {
        JsonObject d = Joueurs.de(p), st = Joueurs.sous(d, "stats");
        return switch (source) {
            case "serie" -> Joueurs.nb(Joueurs.sous(d, "quotidien"), "meilleure");
            case "votes" -> profil != null ? Joueurs.nb(profil, "votesTotal") : 0;
            case "temps" -> profil != null ? Joueurs.nb(profil, "tempsTotal") : 0;
            case "amis" -> Joueurs.liste(d, "amis").size();
            case "palier" -> palier(p);
            default -> Joueurs.nb(st, source);
        };
    }

    static void verifierSucces(ServerPlayer p) {
        JsonObject d = Joueurs.de(p), profil = Donnees.profil(p.server, p.getGameProfile().getName());
        JsonArray ok = Joueurs.liste(d, "succes");
        for (Succes s : SUCCES) {
            if (Joueurs.contient(ok, s.id()) || valeur(p, s.source(), profil) < s.but()) continue;
            ok.add(s.id());
            Titre t = TITRES.get(s.titre());
            Serveur.notif(p, "🏆 Succès : " + s.nom(), "Titre débloqué : " + t.nom() + " (/titre)", s.icone());
            p.server.getPlayerList().broadcastSystemMessage(Component.literal("🏆 ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal(p.getGameProfile().getName()).withStyle(ChatFormatting.YELLOW))
                .append(Component.literal(" a obtenu le succès ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(s.nom()).withStyle(s2 -> s2.withColor(ChatFormatting.GOLD)
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(s.desc() + "\nTitre : " + t.nom()))))), false);
            ajouterXp(p, 100, null);
        }
    }

    // ------------------------------------------------------------------ récompenses
    /** « argent:500 », « cle:vote:2 », « titre:astronaute ». */
    static void donner(ServerPlayer p, String r) {
        String[] x = r.split(":");
        MinecraftServer s = p.server;
        String nom = p.getGameProfile().getName();
        switch (x[0]) {
            case "argent" -> {
                if (s.getCommands().getDispatcher().getRoot().getChild("eco") != null) cmdServeur(s, "eco donner " + nom + " " + x[1]);
                else donner(p, "cle:vote:1");   // pas d'économie sur ce serveur : une clé à la place
            }
            case "cle" -> {
                JsonObject cles = Donnees.clesGive(s);
                String type = cles.has(x[1]) ? x[1] : "vote";
                if (cles.has(type)) cmdServeur(s, "give " + nom + " " + cles.get(type).getAsString() + " " + x[2]);
                else p.sendSystemMessage(Component.literal("Récompense « " + texte(r) + " » indisponible sur ce serveur.").withStyle(ChatFormatting.RED));
            }
            case "titre" -> {
                JsonArray t = Joueurs.liste(Joueurs.de(p), "titres");
                if (!Joueurs.contient(t, x[1])) t.add(x[1]);
            }
            default -> { }
        }
    }

    static String texte(String r) {
        String[] x = r.split(":");
        return switch (x[0]) {
            case "argent" -> x[1] + " pièces";
            case "cle" -> x[2] + " clé" + (x[2].equals("1") ? "" : "s") + " " + switch (x[1]) {
                case "rare" -> "rare"; case "cosmetique" -> "cosmétique"; case "planete" -> "planète"; default -> "de vote"; };
            case "titre" -> "Titre « " + (TITRES.containsKey(x[1]) ? TITRES.get(x[1]).nom() : x[1]) + " »";
            default -> r;
        };
    }

    static String icone(String r) {
        return r.startsWith("argent") ? "minecraft:gold_nugget" : r.startsWith("titre") ? "minecraft:name_tag"
            : r.contains(":rare:") ? "minecraft:amethyst_shard" : r.contains(":cosmetique:") ? "minecraft:elytra"
            : r.contains(":planete:") ? "minecraft:ender_eye" : "minecraft:tripwire_hook";
    }

    private static void cmdServeur(MinecraftServer s, String c) {
        s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(), c);
    }

    private static JsonArray versJson(List<String> l) {
        JsonArray a = new JsonArray();
        for (String r : l) {
            JsonObject o = new JsonObject();
            o.addProperty("texte", texte(r));
            o.addProperty("icone", icone(r));
            a.add(o);
        }
        return a;
    }

    // ------------------------------------------------------------------ cadeau du jour
    static final List<List<String>> CADEAUX = List.of(
        List.of("argent:500"), List.of("cle:vote:1"), List.of("argent:1000"), List.of("cle:vote:2"),
        List.of("cle:rare:1"), List.of("argent:2000", "cle:vote:1"), List.of("cle:cosmetique:1", "cle:planete:1"));

    static long aujourdhui() { return LocalDate.now().toEpochDay(); }

    static boolean cadeauDispo(ServerPlayer p) { return Joueurs.nb(Joueurs.sous(Joueurs.de(p), "quotidien"), "dernier") != aujourdhui(); }

    /** Série si le joueur prend son cadeau aujourd'hui. */
    private static long serieSiPris(JsonObject q) {
        long dernier = Joueurs.nb(q, "dernier"), serie = Joueurs.nb(q, "serie");
        if (dernier == aujourdhui()) return serie;
        return dernier == aujourdhui() - 1 ? serie + 1 : 1;
    }

    static void prendreCadeau(ServerPlayer p) {
        JsonObject q = Joueurs.sous(Joueurs.de(p), "quotidien");
        if (!cadeauDispo(p)) { p.sendSystemMessage(Component.literal("Tu as déjà pris ton cadeau aujourd'hui. Reviens demain !").withStyle(ChatFormatting.GRAY)); return; }
        long serie = serieSiPris(q);
        q.addProperty("serie", serie);
        q.addProperty("dernier", aujourdhui());
        q.addProperty("meilleure", Math.max(serie, Joueurs.nb(q, "meilleure")));
        List<String> c = CADEAUX.get((int) ((serie - 1) % 7));
        for (String r : c) donner(p, r);
        p.sendSystemMessage(Component.literal("🎁 Cadeau du jour " + ((serie - 1) % 7 + 1) + "/7 : ").withStyle(ChatFormatting.GOLD)
            .append(Component.literal(String.join(" + ", c.stream().map(Progression::texte).toList())).withStyle(ChatFormatting.YELLOW))
            .append(Component.literal("  (série : " + serie + " jour" + (serie > 1 ? "s" : "") + ")").withStyle(ChatFormatting.GRAY)));
        ajouterXp(p, 50, null);
        verifierSucces(p);
        Joueurs.sauver(p);
    }

    static String cadeauJson(ServerPlayer p) {
        JsonObject q = Joueurs.sous(Joueurs.de(p), "quotidien"), o = new JsonObject();
        boolean dispo = cadeauDispo(p);
        long serie = dispo ? serieSiPris(q) : Joueurs.nb(q, "serie");
        int prochain = (int) ((Math.max(1, serie) - 1) % 7);   // case du jour (à prendre, ou déjà prise)
        o.addProperty("dispo", dispo);
        o.addProperty("jour", prochain);
        o.addProperty("serie", dispo ? Math.max(0, serie - 1) : serie);
        o.addProperty("meilleure", Joueurs.nb(q, "meilleure"));
        JsonArray cases = new JsonArray();
        for (List<String> c : CADEAUX) cases.add(versJson(c));
        o.add("cadeaux", cases);
        long fin = LocalDate.now().plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() - System.currentTimeMillis();
        o.addProperty("reste", Donnees.duree(Math.max(60000, fin)));
        return o.toString();
    }

    // ------------------------------------------------------------------ pass de saison
    static final int PALIERS = 30, XP_PALIER = 250;

    static String saison() { return YearMonth.now().toString(); }

    static JsonObject pass(ServerPlayer p) {
        JsonObject d = Joueurs.de(p), ps = Joueurs.sous(d, "pass");
        if (!saison().equals(Joueurs.txt(ps, "saison"))) {
            if (!Joueurs.txt(ps, "saison").isEmpty()) d.addProperty("passPrecedent", Joueurs.txt(ps, "saison") + ":" + palierDe(ps));
            ps = new JsonObject();
            ps.addProperty("saison", saison());
            ps.addProperty("xp", 0);
            ps.add("libre", new JsonArray());
            ps.add("vip", new JsonArray());
            d.add("pass", ps);
        }
        return ps;
    }

    private static int palierDe(JsonObject ps) { return (int) Math.min(PALIERS, Joueurs.nb(ps, "xp") / XP_PALIER); }
    static int palier(ServerPlayer p) { return palierDe(pass(p)); }

    static List<String> recompenseLibre(int n) {
        List<String> l = new ArrayList<>();
        if (n % 10 == 0) l.add("cle:cosmetique:1");
        else if (n % 5 == 0) l.add("cle:rare:1");
        else if (n % 2 == 0) l.add("cle:vote:1");
        else l.add("argent:" + (200 + 20 * n));
        if (n == 15) l.add("titre:explorateur");
        if (n == 30) l.add("titre:astronaute");
        return l;
    }

    static List<String> recompenseVip(int n) {
        List<String> l = new ArrayList<>();
        if (n % 10 == 0) { l.add("cle:planete:1"); l.add("cle:cosmetique:1"); }
        else if (n % 5 == 0) l.add("cle:rare:2");
        else if (n % 3 == 0) l.add("cle:vote:2");
        else l.add("argent:" + (400 + 40 * n));
        if (n == 30) l.add("titre:etoile");
        return l;
    }

    /** VIP = un grade acheté (pas le grade donné à tout le monde). */
    static boolean vip(ServerPlayer p) {
        JsonObject g = Donnees.grade(p, Donnees.pmc(p.server));
        return g.size() > 0 && !(g.has("tous") && g.get("tous").getAsBoolean());
    }

    /** Ajoute de l'XP de pass ; annonce les paliers atteints. */
    static void ajouterXp(ServerPlayer p, int n, String raison) {
        JsonObject ps = pass(p);
        int avant = palierDe(ps);
        ps.addProperty("xp", Joueurs.nb(ps, "xp") + n);
        int apres = palierDe(ps);
        if (raison != null) p.displayClientMessage(Component.literal("+" + n + " XP de pass (" + raison + ")").withStyle(ChatFormatting.AQUA), true);
        if (apres > avant) {
            Serveur.notif(p, "⭐ Palier " + apres + " du pass !", "Récupère tes récompenses : K → Pass de saison", "minecraft:nether_star");
            p.sendSystemMessage(Component.literal("⭐ Palier " + apres + " du pass de saison atteint ! ").withStyle(ChatFormatting.AQUA)
                .append(Component.literal("[Récupérer]").withStyle(s -> s.withColor(ChatFormatting.GOLD).withUnderlined(true)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/pass prendre")))));
        }
    }

    /** Récupère une récompense (n, piste « l » libre ou « v » VIP). Renvoie true si donnée. */
    static boolean prendrePalier(ServerPlayer p, int n, boolean pisteVip) {
        JsonObject ps = pass(p);
        if (n < 1 || n > palierDe(ps)) return false;
        if (pisteVip && !vip(p)) return false;
        JsonArray pris = Joueurs.liste(ps, pisteVip ? "vip" : "libre");
        if (Joueurs.contient(pris, String.valueOf(n))) return false;
        pris.add(String.valueOf(n));
        for (String r : pisteVip ? recompenseVip(n) : recompenseLibre(n)) donner(p, r);
        return true;
    }

    static int prendreTout(ServerPlayer p) {
        int k = 0;
        for (int n = 1; n <= PALIERS; n++) {
            if (prendrePalier(p, n, false)) k++;
            if (prendrePalier(p, n, true)) k++;
        }
        Joueurs.sauver(p);
        return k;
    }

    static int aPrendre(ServerPlayer p) {
        JsonObject ps = pass(p);
        int pal = palierDe(ps), k = 0;
        boolean v = vip(p);
        for (int n = 1; n <= pal; n++) {
            if (!Joueurs.contient(Joueurs.liste(ps, "libre"), String.valueOf(n))) k++;
            if (v && !Joueurs.contient(Joueurs.liste(ps, "vip"), String.valueOf(n))) k++;
        }
        return k;
    }

    static String passJson(ServerPlayer p) {
        JsonObject ps = pass(p), o = new JsonObject();
        YearMonth ym = YearMonth.now();
        String mois = ym.getMonth().getDisplayName(TextStyle.FULL, Locale.FRENCH);
        o.addProperty("saison", "Saison de " + mois + " " + ym.getYear());
        long xp = Joueurs.nb(ps, "xp");
        o.addProperty("xp", xp);
        o.addProperty("palier", palierDe(ps));
        o.addProperty("xpPalier", XP_PALIER);
        o.addProperty("vip", vip(p));
        long fin = ym.plusMonths(1).atDay(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() - System.currentTimeMillis();
        o.addProperty("fin", Donnees.duree(Math.max(60000, fin)));
        JsonArray l = new JsonArray();
        for (int n = 1; n <= PALIERS; n++) {
            JsonObject x = new JsonObject();
            x.addProperty("n", n);
            x.add("libre", versJson(recompenseLibre(n)));
            x.add("vipR", versJson(recompenseVip(n)));
            x.addProperty("libreRecu", Joueurs.contient(Joueurs.liste(ps, "libre"), String.valueOf(n)));
            x.addProperty("vipRecu", Joueurs.contient(Joueurs.liste(ps, "vip"), String.valueOf(n)));
            l.add(x);
        }
        o.add("paliers", l);
        o.addProperty("gagner", "Cadeau du jour +50 • Quête +40 (les 3 : +60) • Vote +40 • 30 min de jeu +10 • Succès +100 • Boss +150");
        return o.toString();
    }

    // ------------------------------------------------------------------ succès et titres (écran)
    static String succesJson(ServerPlayer p) {
        JsonObject d = Joueurs.de(p), o = new JsonObject(), profil = Donnees.profil(p.server, p.getGameProfile().getName());
        JsonArray ok = Joueurs.liste(d, "succes"), l = new JsonArray();
        for (Succes s : SUCCES) {
            JsonObject x = new JsonObject();
            x.addProperty("id", s.id());
            x.addProperty("nom", s.nom());
            x.addProperty("desc", s.desc());
            x.addProperty("but", s.but());
            x.addProperty("val", Math.min(s.but(), valeur(p, s.source(), profil)));
            x.addProperty("ok", Joueurs.contient(ok, s.id()));
            x.addProperty("titre", s.titre());
            x.addProperty("titreNom", TITRES.get(s.titre()).nom());
            x.addProperty("icone", s.icone());
            l.add(x);
        }
        o.add("succes", l);
        JsonArray t = new JsonArray();
        for (String id : titresDe(p)) {
            JsonObject x = new JsonObject();
            x.addProperty("id", id);
            x.addProperty("nom", TITRES.get(id).nom());
            x.addProperty("couleur", TITRES.get(id).couleur().getName());
            t.add(x);
        }
        o.add("titres", t);
        o.addProperty("titre", Joueurs.txt(d, "titre"));
        return o.toString();
    }

    /** Titres débloqués (succès + pass). */
    static List<String> titresDe(ServerPlayer p) {
        JsonObject d = Joueurs.de(p);
        List<String> l = new ArrayList<>();
        JsonArray ok = Joueurs.liste(d, "succes"), t = Joueurs.liste(d, "titres");
        for (Succes s : SUCCES) if (Joueurs.contient(ok, s.id()) && !l.contains(s.titre())) l.add(s.titre());
        for (JsonElement e : t) if (TITRES.containsKey(e.getAsString()) && !l.contains(e.getAsString())) l.add(e.getAsString());
        return l;
    }

    static void choisirTitre(ServerPlayer p, String id) {
        JsonObject d = Joueurs.de(p);
        if (id.equals("aucun")) d.addProperty("titre", "");
        else if (titresDe(p).contains(id)) d.addProperty("titre", id);
        else { p.sendSystemMessage(Component.literal("Tu n'as pas encore ce titre.").withStyle(ChatFormatting.RED)); return; }
        Joueurs.sauver(p);
        p.refreshDisplayName();
        p.refreshTabListName();
        p.sendSystemMessage(Component.literal(id.equals("aucun") ? "Titre retiré." : "Titre « " + TITRES.get(id).nom() + " » affiché.").withStyle(ChatFormatting.GREEN));
    }

    static MutableComponent titreAffiche(ServerPlayer p) {
        String id = Joueurs.txt(Joueurs.de(p), "titre");
        Titre t = TITRES.get(id);
        if (t == null) return null;
        return Component.literal(" [" + t.nom() + "]").withStyle(t.couleur());
    }

    // ------------------------------------------------------------------ événements
    static void nom(PlayerEvent.NameFormat e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            MutableComponent t = titreAffiche(p);
            if (t != null) e.setDisplayname(e.getDisplayname().copy().append(t));
        }
    }

    static void nomTab(PlayerEvent.TabListNameFormat e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            MutableComponent t = titreAffiche(p);
            if (t == null) return;
            Component base = e.getDisplayName() != null ? e.getDisplayName()
                : PlayerTeam.formatNameForTeam(p.getTeam(), Component.literal(p.getGameProfile().getName()));
            e.setDisplayName(base.copy().append(t));
        }
    }

    private static final Map<UUID, Integer> MINUTES = new HashMap<>();

    static void connexion(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        Joueurs.charger(p);
        Amis.connexion(p);
        JsonObject st = Joueurs.sous(Joueurs.de(p), "stats");
        if (Joueurs.nb(st, "dernierJour") != aujourdhui()) {
            st.addProperty("dernierJour", aujourdhui());
            Joueurs.stat(p, "jours", 1);
        }
        pass(p);
        p.refreshDisplayName();
        p.refreshTabListName();
        if (cadeauDispo(p))
            p.sendSystemMessage(Component.literal("🎁 Ton cadeau du jour t'attend ! ").withStyle(ChatFormatting.GOLD)
                .append(Component.literal("[Le prendre]").withStyle(s -> s.withColor(ChatFormatting.YELLOW).withUnderlined(true)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/cadeau")))));
        int k = aPrendre(p);
        if (k > 0) p.sendSystemMessage(Component.literal("⭐ " + k + " récompense(s) du pass à récupérer : ").withStyle(ChatFormatting.AQUA)
            .append(Component.literal("[Récupérer]").withStyle(s -> s.withColor(ChatFormatting.GOLD).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/pass prendre")))));
        verifierSucces(p);
        Joueurs.sauver(p);
    }

    static void deconnexion(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) { MINUTES.remove(p.getUUID()); Joueurs.oublier(p); }
    }

    /** Chaque minute (depuis Serveur.tick) : temps de jeu, votes, succès, sauvegarde. */
    static void minute(MinecraftServer s) {
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            int m = MINUTES.merge(p.getUUID(), 1, Integer::sum);
            if (m % 30 == 0) ajouterXp(p, 10, "30 min de jeu");
            JsonObject profil = Donnees.profil(s, p.getGameProfile().getName()), d = Joueurs.de(p);
            if (profil != null) {
                long votes = Joueurs.nb(profil, "votesTotal"), vus = Joueurs.nb(d, "votesVus");
                if (!d.has("votesVus")) d.addProperty("votesVus", votes);
                else if (votes > vus) { d.addProperty("votesVus", votes); ajouterXp(p, (int) (40 * Math.min(5, votes - vus)), "vote"); }
            }
            verifierSucces(p);
            Joueurs.sauver(p);
        }
    }

    // ------------------------------------------------------------------ commandes (tous les joueurs)
    static void commandes(CommandDispatcher<CommandSourceStack> d) {
        for (String n : new String[] { "cadeau", "quotidien" })
            d.register(Commands.literal(n).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                if (Serveur.aLeMod(p)) Serveur.ecran(p, "cadeau", cadeauJson(p));
                else prendreCadeau(p);
                return 1;
            }));
        d.register(Commands.literal("pass")
            .executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                if (Serveur.aLeMod(p)) { Serveur.ecran(p, "pass", passJson(p)); return 1; }
                JsonObject ps = pass(p);
                p.sendSystemMessage(Component.literal("⭐ Pass de saison : palier " + palierDe(ps) + "/" + PALIERS + " (" + Joueurs.nb(ps, "xp") % XP_PALIER + "/" + XP_PALIER + " XP)").withStyle(ChatFormatting.AQUA));
                int k = aPrendre(p);
                p.sendSystemMessage(k > 0 ? Component.literal(k + " récompense(s) à récupérer : ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal("[Récupérer]").withStyle(s -> s.withColor(ChatFormatting.GOLD).withUnderlined(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/pass prendre"))))
                    : Component.literal("Gagne de l'XP avec le cadeau du jour, les quêtes, les votes et les événements.").withStyle(ChatFormatting.GRAY));
                return 1;
            })
            .then(Commands.literal("prendre").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                int k = prendreTout(p);
                p.sendSystemMessage(Component.literal(k > 0 ? "⭐ " + k + " récompense(s) du pass récupérée(s) !" : "Rien à récupérer pour l'instant.").withStyle(k > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY));
                return 1;
            })));
        d.register(Commands.literal("succes").executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            if (Serveur.aLeMod(p)) { Serveur.ecran(p, "succes", succesJson(p)); return 1; }
            JsonArray ok = Joueurs.liste(Joueurs.de(p), "succes");
            JsonObject profil = Donnees.profil(p.server, p.getGameProfile().getName());
            p.sendSystemMessage(Component.literal("🏆 Succès : " + ok.size() + "/" + SUCCES.size()).withStyle(ChatFormatting.GOLD));
            for (Succes s : SUCCES) {
                boolean fait = Joueurs.contient(ok, s.id());
                p.sendSystemMessage(Component.literal((fait ? " ✔ " : " ✘ ") + s.nom()).withStyle(fait ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY)
                    .append(Component.literal(" — " + s.desc() + (fait ? "" : " (" + Math.min(s.but(), valeur(p, s.source(), profil)) + "/" + s.but() + ")")).withStyle(ChatFormatting.GRAY)));
            }
            return 1;
        }));
        d.register(Commands.literal("titre")
            .executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                List<String> t = titresDe(p);
                if (t.isEmpty()) { p.sendSystemMessage(Component.literal("Aucun titre pour l'instant : débloque des succès (/succes).").withStyle(ChatFormatting.GRAY)); return 1; }
                MutableComponent m = Component.literal("Tes titres (clique pour l'afficher) : ").withStyle(ChatFormatting.GOLD);
                for (String id : t) m.append(Component.literal("[" + TITRES.get(id).nom() + "] ").withStyle(s -> s.withColor(TITRES.get(id).couleur())
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/titre " + id))));
                m.append(Component.literal("[aucun]").withStyle(s -> s.withColor(ChatFormatting.GRAY).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/titre aucun"))));
                p.sendSystemMessage(m);
                return 1;
            })
            .then(Commands.argument("id", StringArgumentType.word()).executes(c -> {
                choisirTitre(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "id"));
                return 1;
            })));
    }

    private Progression() {}
}
