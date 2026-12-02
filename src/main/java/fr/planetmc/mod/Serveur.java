package fr.planetmc.mod;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** Côté serveur : synchronise les cosmétiques, la barre d'infos, les notifications, et traite les actions des écrans. */
public final class Serveur {
    private static int compteur = 0;

    // commandes PlanetMC (KubeJS / datapack) qu'un écran peut lancer au nom du joueur
    private static final Set<String> COMMANDES = Set.of("boxes", "box", "cles", "vote", "discord", "boutique", "site", "regles", "staff", "classement", "aide", "lobby");
    private static final Set<String> ACTIONS_MOD = Set.of("avertir", "muet", "parole", "prison", "liberer", "kick", "ban", "tpvers", "tpici", "inv", "ender");
    public static final List<String> RAISONS = List.of("Triche / client modifié", "Insultes / irrespect", "Grief / vol", "Spam / publicité", "Comportement", "Autre");
    private static final Pattern PSEUDO = Pattern.compile("[A-Za-z0-9_]{1,16}"), ID_KIT = Pattern.compile("[a-z0-9_]{1,20}");

    // dernier état connu par joueur, pour les notifications : [clés, kits disponibles]
    private static final Map<UUID, int[]> DERNIER = new HashMap<>();
    private static final Map<UUID, Long> DERNIERE_EMOTE = new HashMap<>();

    static boolean aLeMod(ServerPlayer p) { return p.connection.hasChannel(Reseau.Portes.TYPE); }

    static Objective objectif(Scoreboard sb, String emplacement, boolean creer) {
        String nom = Cosmetiques.objectif(emplacement);
        Objective o = sb.getObjective(nom);
        if (o == null && creer) o = sb.addObjective(nom, ObjectiveCriteria.DUMMY, Component.literal(nom), ObjectiveCriteria.RenderType.INTEGER, false, null);
        return o;
    }

    private static int score(Scoreboard sb, Objective o, ServerPlayer p) {
        if (o == null) return 0;
        ReadOnlyScoreInfo i = sb.getPlayerScoreInfo(p, o);
        return i == null ? 0 : i.value();
    }

    /** Cosmétiques portés par un joueur : { emplacement: id }. */
    static JsonObject portes(ServerPlayer p) {
        Scoreboard sb = p.server.getScoreboard();
        JsonObject o = new JsonObject();
        for (String e : Cosmetiques.EMPLACEMENTS) {
            Cosmetiques.Cosmetique c = Cosmetiques.parScore(score(sb, objectif(sb, e, false), p));
            if (c != null && c.emplacement().equals(e)) o.addProperty(e, c.id());
        }
        return o;
    }

    static void tick(ServerTickEvent.Post event) {
        if (++compteur % 20 != 0) return;   // une fois par seconde
        MinecraftServer serveur = event.getServer();
        JsonObject tous = new JsonObject();
        for (ServerPlayer p : serveur.getPlayerList().getPlayers()) {
            JsonObject o = portes(p);
            if (o.size() > 0) tous.add(p.getUUID().toString(), o);
        }
        Reseau.Portes paquet = new Reseau.Portes(tous.toString());
        boolean cinq = compteur % 100 == 0;
        for (ServerPlayer p : serveur.getPlayerList().getPlayers()) {
            // tag lu par le datapack du panneau : ce joueur a le mod (ses ailes sont dessinées en 3D, pas en particules)
            if (!aLeMod(p)) { p.removeTag("pmc_mod"); continue; }
            p.addTag("pmc_mod");
            PacketDistributor.sendToPlayer(p, paquet);
            if (cinq) infosEtNotifs(p);
        }
        // quêtes du jour (tous les joueurs, avec ou sans le mod)
        for (ServerPlayer p : serveur.getPlayerList().getPlayers())
            Quetes.seconde(p, compteur, compteur % 400 == 0 ? Donnees.profil(serveur, p.getGameProfile().getName()) : null);
        if (cinq) for (ServerPlayer p : serveur.getPlayerList().getPlayers()) boxesOuvertes(p);
        if (compteur % 1200 == 0) Progression.minute(serveur);
        Evenements.seconde(serveur);
        Amis.seconde(serveur);
        if (cinq) {
            DERNIER.keySet().removeIf(u -> serveur.getPlayerList().getPlayer(u) == null);
            for (UUID u : new ArrayList<>(DERNIERE_EMOTE.keySet())) if (serveur.getPlayerList().getPlayer(u) == null) { DERNIERE_EMOTE.remove(u); Quetes.oublier(u); }
        }
    }

    /** Barre d'infos + notifications (nouvelle clé, kit disponible). */
    private static void infosEtNotifs(ServerPlayer p) {
        JsonObject d = Donnees.pmc(p.server), g = Donnees.grade(p, d), infos = new JsonObject();
        int cles = 0;
        JsonObject boxes = d.has("boxes") ? d.getAsJsonObject("boxes") : new JsonObject();
        for (String t : boxes.keySet()) cles += Donnees.cles(p, t);
        int kits = 0;
        if (d.has("kits")) for (JsonElement e : d.getAsJsonArray("kits")) {
            JsonObject k = e.getAsJsonObject();
            if (Donnees.acces(p, k, d) && Donnees.reste(p, k) == 0) kits++;
        }
        infos.addProperty("grade", g.has("nom") ? g.get("nom").getAsString() : "Joueur");
        infos.addProperty("couleurGrade", g.has("couleur") ? g.get("couleur").getAsString() : "gray");
        infos.addProperty("cles", cles);
        infos.addProperty("kits", kits);
        String nomServeur = "PlanetMC";
        JsonObject r = reseau(p.server);
        if (r.has("serveurs")) for (JsonElement e : r.getAsJsonArray("serveurs"))
            if (e.getAsJsonObject().get("port").getAsInt() == p.server.getPort()) nomServeur = e.getAsJsonObject().get("nom").getAsString();
        infos.addProperty("serveur", nomServeur);
        Scoreboard sb = p.server.getScoreboard();
        Objective argent = sb.getObjective("pmc_argent");
        if (argent != null && sb.getPlayerScoreInfo(p, argent) != null) {
            infos.addProperty("argent", score(sb, argent, p));
            JsonObject eco = d.has("eco") && d.get("eco").isJsonObject() ? d.getAsJsonObject("eco") : new JsonObject();
            infos.addProperty("symbole", eco.has("symbole") ? eco.get("symbole").getAsString() : "$");
        }
        PacketDistributor.sendToPlayer(p, new Reseau.Infos(infos.toString()));

        int[] avant = DERNIER.put(p.getUUID(), new int[] { cles, kits });
        if (avant == null) return;   // première fois : pas de notification
        if (cles > avant[0]) notif(p, "🔑 +" + (cles - avant[0]) + " clé" + (cles - avant[0] > 1 ? "s" : ""), "Ouvre-la avec le menu (touche K)", "minecraft:tripwire_hook");
        if (kits > avant[1]) notif(p, "🎒 Kit disponible !", "Prends-le dans /kits", "minecraft:chest");
    }

    private static final Map<UUID, Integer> CLES_VUES = new HashMap<>();

    /** Nom de ce serveur dans la liste du réseau (écrite par le panneau). */
    static String nomServeur(MinecraftServer s) {
        JsonObject r = reseau(s);
        if (r.has("serveurs")) for (JsonElement e : r.getAsJsonArray("serveurs"))
            if (e.getAsJsonObject().get("port").getAsInt() == s.getPort()) return e.getAsJsonObject().get("nom").getAsString();
        return "PlanetMC";
    }

    /** Box ouvertes : des clés ont disparu de l'inventaire pendant qu'une roulette tourne près du joueur. */
    private static void boxesOuvertes(ServerPlayer p) {
        JsonObject boxes = Donnees.pmc(p.server).has("boxes") ? Donnees.pmc(p.server).getAsJsonObject("boxes") : new JsonObject();
        int n = 0;
        for (String t : boxes.keySet()) n += Donnees.cles(p, t);
        Integer avant = CLES_VUES.put(p.getUUID(), n);
        if (avant == null || n >= avant) return;
        boolean roulette = !p.serverLevel().getEntities((net.minecraft.world.entity.Entity) null, p.getBoundingBox().inflate(16),
            e -> e.getTags().contains("pmc_roll")).isEmpty();
        if (roulette) Joueurs.stat(p, "boxes", avant - n);
    }

    public static void notif(ServerPlayer p, String titre, String texte, String icone) {
        if (aLeMod(p)) PacketDistributor.sendToPlayer(p, new Reseau.Notif(titre, texte, icone));
    }

    static boolean estStaff(ServerPlayer p) { return p.hasPermissions(2) || p.getTags().contains("pmc_staff"); }

    /** Outils du fondateur : grade Fondateur (tag pmc_g_fondateur posé par le panneau) ET opérateur. */
    static boolean estFondateur(ServerPlayer p) { return p.hasPermissions(2) && p.getTags().contains("pmc_g_fondateur"); }

    private static final Pattern NOM_WARP = Pattern.compile("[A-Za-z0-9_-]{1,32}");
    private static final Map<String, String> ADMIN = Map.ofEntries(
        Map.entry("spawn_monde", "setworldspawn ~ ~ ~"), Map.entry("spawn_perso", "spawnpoint @s ~ ~ ~"),
        Map.entry("jour", "time set day"), Map.entry("nuit", "time set night"),
        Map.entry("soleil", "weather clear"), Map.entry("pluie", "weather rain"),
        Map.entry("creatif", "gamemode creative"), Map.entry("survie", "gamemode survival"), Map.entry("spectateur", "gamemode spectator"),
        Map.entry("vol", "fly"), Map.entry("dieu", "god"), Map.entry("soigner", "heal"), Map.entry("nourrir", "feed"),
        Map.entry("warps", "listwarps"), Map.entry("retirer_box", "pmcjeu retirer_box"), Map.entry("tp_box", "pmcjeu definir_box"), Map.entry("spawn_construire", "pmcjeu construire_spawn"), Map.entry("evt_boss", "evenement lancer boss 1"), Map.entry("evt_drop", "evenement lancer drop 1"), Map.entry("evt_stop", "evenement arreter"), Map.entry("sauver", "save-all"), Map.entry("recharger", "pmcjeu recharger"));

    /** admin:<outil> ou admin:setwarp|delwarp|warp:<nom> — revérifié ici, quel que soit le client. */
    private static void admin(ServerPlayer p, String a) {
        if (!estFondateur(p)) return;
        String[] x = a.split(":", 2);
        if (x.length == 2 && Set.of("setwarp", "delwarp", "warp").contains(x[0])) {
            if (NOM_WARP.matcher(x[1]).matches()) commande(p, x[0] + " " + x[1]);
            return;
        }
        // événement : evt:<type> (dans 1 minute) ou evt:<type>:<minutes>
        if (x.length == 2 && x[0].equals("evt")) {
            String[] e = x[1].split(":");
            int min = 1;
            if (e.length == 2) try { min = Math.max(0, Math.min(120, Integer.parseInt(e[1]))); } catch (NumberFormatException ignored) { }
            if (Evenements.TYPES.containsKey(e[0])) commande(p, "evenement lancer " + e[0] + " " + min);
            return;
        }
        if (x.length == 2 && x[0].equals("placer")) {
            if (x[1].matches("[a-z0-9_]{1,24}") && Donnees.boxExiste(p.server, x[1])) commande(p, "pmcjeu placer_" + x[1]);
            return;
        }
        String c = ADMIN.get(a);
        if (c != null) commande(p, c);
    }

    /** Lance une commande comme si le joueur l'avait tapée (les permissions du joueur s'appliquent). */
    private static void commande(ServerPlayer p, String cmd) {
        p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack(), cmd);
    }

    static void ecran(ServerPlayer p, String nom, String json) { PacketDistributor.sendToPlayer(p, new Reseau.Ecran(nom, json)); }

    static void demande(ServerPlayer p, String action) {
        if (action.equals("menu")) { ecran(p, "menu", Donnees.menuJson(p)); return; }
        if (action.equals("kits")) { ecran(p, "kits", Donnees.kitsJson(p)); return; }
        if (action.startsWith("kit:")) {
            String id = action.substring(4);
            if (!ID_KIT.matcher(id).matches()) return;
            commande(p, "kits prendre " + id);
            ecran(p, "kits", Donnees.kitsJson(p));
            return;
        }
        if (action.startsWith("cmd:")) {
            String c = action.substring(4);
            if (COMMANDES.contains(c)) commande(p, c);
            return;
        }
        if (action.startsWith("emote:")) { emote(p, action.substring(6)); return; }
        if (action.equals("serveurs")) { ecran(p, "serveurs", serveursJson(p.server)); return; }
        if (action.equals("profil")) { ecran(p, "profil", profilJson(p)); return; }
        if (action.equals("boxes")) { ecran(p, "boxes", Donnees.boxesJson(p)); return; }
        if (action.startsWith("ouvrir_box:")) {
            String t = action.substring(11);
            if (!t.matches("[a-z0-9_]{1,24}") || !Donnees.boxExiste(p.server, t)) return;
            // même chemin qu'un clic sur le coffre de la box : retire la clé et lance la roulette
            if (fr.planetmc.jeu.Jeu.actif()) fr.planetmc.jeu.Jeu.ouvrirBox(p, t);
            else p.server.getCommands().performPrefixedCommand(p.server.createCommandSourceStack().withSuppressedOutput(),
                "execute as " + p.getGameProfile().getName() + " at @s run function planetmc:ouvrir_" + t);
            return;
        }
        if (action.equals("quetes")) { ecran(p, "quetes", Quetes.json(p)); return; }
        if (action.startsWith("quete:") && action.substring(6).matches("[0-2]")) { Quetes.recuperer(p, Integer.parseInt(action.substring(6))); ecran(p, "quetes", Quetes.json(p)); return; }
        if (action.equals("signaler")) { ecran(p, "signaler", signalerJson(p)); return; }
        if (action.startsWith("signaler:")) {
            String[] a = action.substring(9).split(":", 2);
            if (a.length == 2 && PSEUDO.matcher(a[0]).matches()) commande(p, "signaler " + a[0] + " " + (RAISONS.contains(a[1]) ? a[1] : "Autre"));
            return;
        }
        if (action.equals("signalements_vider")) { if (estStaff(p)) { commande(p, "moderation signalements vider"); ecran(p, "moderation", moderationJson(p)); } return; }
        if (action.startsWith("aller:")) { aller(p, action.substring(6)); return; }
        if (action.equals("amis")) { ecran(p, "amis", Amis.json(p, null)); return; }
        if (action.equals("discord_lier")) { Amis.codeDiscord(p); return; }
        if (action.matches("amis_(ajouter|accepter|refuser|retirer|rejoindre):[A-Za-z0-9_]{1,16}")) {
            String[] x = action.substring(5).split(":");
            switch (x[0]) {
                case "ajouter" -> Amis.ajouter(p, x[1]);
                case "accepter" -> Amis.accepter(p, x[1]);
                case "refuser" -> Amis.retirer(p, x[1], "refus");
                case "retirer" -> Amis.retirer(p, x[1], "retrait");
                default -> { Amis.rejoindre(p, x[1]); return; }
            }
            ecran(p, "amis", Amis.json(p, null));
            return;
        }
        if (action.equals("evenement")) { Evenements.rejoindre(p); return; }
        if (action.equals("evenement_quitter")) { if (p.level().dimension() == Evenements.ARENE) Evenements.retour(p); return; }
        if (action.equals("cadeau")) { ecran(p, "cadeau", Progression.cadeauJson(p)); return; }
        if (action.equals("cadeau_prendre")) { Progression.prendreCadeau(p); ecran(p, "cadeau", Progression.cadeauJson(p)); return; }
        if (action.equals("succes")) { ecran(p, "succes", Progression.succesJson(p)); return; }
        if (action.startsWith("titre:") && action.substring(6).matches("[a-z_]{1,24}")) { Progression.choisirTitre(p, action.substring(6)); ecran(p, "succes", Progression.succesJson(p)); return; }
        if (action.equals("pass")) { ecran(p, "pass", Progression.passJson(p)); return; }
        if (action.equals("pass_tout")) { Progression.prendreTout(p); ecran(p, "pass", Progression.passJson(p)); return; }
        if (action.matches("pass_prendre:[0-9]{1,2}:[lv]")) {
            String[] x = action.split(":");
            Progression.prendrePalier(p, Integer.parseInt(x[1]), x[2].equals("v"));
            Joueurs.sauver(p);
            ecran(p, "pass", Progression.passJson(p));
            return;
        }
        if (action.equals("enchants")) { if (estFondateur(p)) ecran(p, "enchants", Enchants.json(p)); return; }
        if (action.startsWith("enchanter:")) { if (estFondateur(p)) { Enchants.appliquer(p, action.substring(10)); ecran(p, "enchants", Enchants.json(p)); } return; }
        if (action.startsWith("admin:")) { admin(p, action.substring(6)); return; }
        if (action.equals("moderation") || action.equals("prisonici") || action.startsWith("mod:")) { moderation(p, action); return; }
        cosmetiques(p, action);
    }

    // ---- émotes : texte au-dessus de la tête (joueurs avec le mod) + particules (tout le monde)
    private static void emote(ServerPlayer p, String id) {
        if (Cosmetiques.texteEmote(id) == null) return;
        long now = System.currentTimeMillis();
        Long avant = DERNIERE_EMOTE.get(p.getUUID());
        if (avant != null && now - avant < 3000) return;
        DERNIERE_EMOTE.put(p.getUUID(), now);
        Reseau.Emote paquet = new Reseau.Emote(p.getUUID(), id);
        for (ServerPlayer o : p.serverLevel().players()) if (aLeMod(o) && o.distanceToSqr(p) < 64 * 64) PacketDistributor.sendToPlayer(o, paquet);
        ParticleOptions part = switch (id) {
            case "coeur" -> ParticleTypes.HEART;
            case "gg", "bravo" -> ParticleTypes.TOTEM_OF_UNDYING;
            case "rire" -> ParticleTypes.NOTE;
            case "wow" -> ParticleTypes.CRIT;
            case "dodo" -> ParticleTypes.CLOUD;
            case "triste" -> ParticleTypes.FALLING_WATER;
            case "question" -> ParticleTypes.ENCHANT;
            default -> ParticleTypes.HAPPY_VILLAGER;
        };
        p.serverLevel().sendParticles(part, p.getX(), p.getY() + p.getBbHeight() + 0.4, p.getZ(), 8, 0.35, 0.25, 0.35, 0.02);
    }

    // ---- profil : statistiques écrites par le panneau + infos du serveur
    private static String profilJson(ServerPlayer p) {
        JsonObject o = Donnees.profil(p.server, p.getGameProfile().getName());
        if (o == null) o = new JsonObject();
        JsonObject g = Donnees.grade(p, Donnees.pmc(p.server));
        o.addProperty("pseudo", p.getGameProfile().getName());
        o.addProperty("grade", g.has("nom") ? g.get("nom").getAsString() : "Joueur");
        o.addProperty("couleurGrade", g.has("couleur") ? g.get("couleur").getAsString() : "gray");
        int n = 0;
        for (Cosmetiques.Cosmetique c : Cosmetiques.LISTE) if (p.getTags().contains("pmc_a_" + c.id())) n++;
        o.addProperty("cosmetiques", n);
        o.addProperty("cosmetiquesTotal", Cosmetiques.LISTE.size());
        return o.toString();
    }

    private static String signalerJson(ServerPlayer p) {
        JsonObject o = new JsonObject();
        JsonArray j = new JsonArray(), r = new JsonArray();
        for (ServerPlayer c : p.server.getPlayerList().getPlayers()) if (c != p) j.add(c.getGameProfile().getName());
        RAISONS.forEach(r::add);
        o.add("joueurs", j);
        o.add("raisons", r);
        return o.toString();
    }

    // ---- sélecteur de serveurs : liste écrite par le panneau dans le stockage planetmc:reseau
    private static JsonObject reseau(MinecraftServer s) {
        try {
            CompoundTag t = s.getCommandStorage().get(ResourceLocation.fromNamespaceAndPath("planetmc", "reseau"));
            String json = t.getString("json");
            if (!json.isEmpty()) return JsonParser.parseString(json).getAsJsonObject();
        } catch (Exception e) { PlanetMC.LOGGER.warn("Liste des serveurs illisible : {}", e.toString()); }
        return new JsonObject();
    }

    private static String serveursJson(MinecraftServer s) {
        JsonObject r = reseau(s);
        r.addProperty("actuel", s.getPort());
        return r.toString();
    }

    static void aller(ServerPlayer p, String portTexte) {
        if (!portTexte.matches("\\d{2,5}")) return;
        int port = Integer.parseInt(portTexte);
        JsonObject r = reseau(p.server);
        String hote = r.has("hote") ? r.get("hote").getAsString() : "";
        if (port == p.server.getPort() || hote.isEmpty() || !hote.matches("[A-Za-z0-9.\\-]{1,253}")) return;
        for (JsonElement e : r.has("serveurs") ? r.getAsJsonArray("serveurs") : new JsonArray()) {
            JsonObject sv = e.getAsJsonObject();
            if (sv.get("port").getAsInt() != port) continue;
            if (!sv.get("enLigne").getAsBoolean() || !sv.get("transfert").getAsBoolean()) return;
            p.sendSystemMessage(Component.literal("➜ Direction " + sv.get("nom").getAsString() + "…").withStyle(ChatFormatting.AQUA));
            p.server.getCommands().performPrefixedCommand(p.server.createCommandSourceStack().withSuppressedOutput(),
                "transfer " + hote + " " + port + " " + p.getGameProfile().getName());
            return;
        }
    }

    // ---- modération : les actions passent par /moderation (script KubeJS), qui garde l'état des sanctions
    private static void moderation(ServerPlayer p, String action) {
        if (!estStaff(p)) return;
        boolean rouvrir = true;
        if (action.equals("prisonici")) commande(p, "moderation prisonici");
        else if (action.startsWith("mod:")) {
            String[] a = action.substring(4).split(":", 4);   // joueur:action:durée:motif
            if (a.length != 4 || !PSEUDO.matcher(a[0]).matches() || !ACTIONS_MOD.contains(a[1]) || !a[2].matches("\\d{1,10}")) return;
            String raison = RAISONS.contains(a[3]) ? a[3] : "Autre";
            commande(p, "moderation agir " + a[0] + " " + a[1] + " " + a[2] + " " + raison);
            // l'inventaire s'ouvre en coffre ; une téléportation ferme le menu
            rouvrir = !Set.of("inv", "ender", "tpvers", "tpici", "kick", "ban").contains(a[1]);
        }
        if (rouvrir) ecran(p, "moderation", moderationJson(p));
    }

    private static String moderationJson(ServerPlayer m) {
        JsonObject etat = new JsonObject();
        try {
            CompoundTag t = m.server.getCommandStorage().get(ResourceLocation.fromNamespaceAndPath("planetmc", "moderation"));
            String s = t.getString("json");
            if (!s.isEmpty()) etat = JsonParser.parseString(s).getAsJsonObject();
        } catch (Exception e) { PlanetMC.LOGGER.warn("État de modération illisible : {}", e.toString()); }
        long now = System.currentTimeMillis();
        JsonObject muets = etat.has("muets") ? etat.getAsJsonObject("muets") : new JsonObject();
        JsonObject prisons = etat.has("prisons") ? etat.getAsJsonObject("prisons") : new JsonObject();
        JsonObject bans = etat.has("bans") ? etat.getAsJsonObject("bans") : new JsonObject();
        JsonObject out = new JsonObject();
        JsonArray joueurs = new JsonArray();
        List<ServerPlayer> liste = new ArrayList<>(m.server.getPlayerList().getPlayers());
        liste.sort((x, y) -> x.getGameProfile().getName().compareToIgnoreCase(y.getGameProfile().getName()));
        for (ServerPlayer c : liste) {
            String n = c.getGameProfile().getName(), nl = n.toLowerCase();
            JsonObject j = new JsonObject();
            boolean soi = c == m, staff = estStaff(c);
            j.addProperty("nom", n);
            j.addProperty("monde", c.level().dimension().location().toString().replace("minecraft:", ""));
            j.addProperty("pos", Math.round(c.getX()) + " " + Math.round(c.getY()) + " " + Math.round(c.getZ()));
            j.addProperty("vie", Math.round(c.getHealth()) + " / " + Math.round(c.getMaxHealth()));
            j.addProperty("staff", staff);
            j.addProperty("soi", soi);
            j.addProperty("protege", staff && !m.hasPermissions(3) && !soi);
            long mu = muets.has(nl) ? muets.get(nl).getAsLong() - now : 0, pr = prisons.has(nl) ? prisons.get(nl).getAsLong() - now : 0;
            j.addProperty("muet", mu > 0 ? Donnees.duree(mu) : "");
            j.addProperty("prison", pr > 0 ? Donnees.duree(pr) : "");
            joueurs.add(j);
        }
        out.add("joueurs", joueurs);
        out.addProperty("prisonDefinie", etat.has("prison") && etat.get("prison").isJsonObject());
        JsonArray sanctions = new JsonArray();
        for (String n : bans.keySet()) sanctions.add("⛔ " + n + " : banni encore " + Donnees.duree(Math.max(0, bans.get(n).getAsLong() - now)));
        for (String n : prisons.keySet()) sanctions.add("⛓ " + n + " : prison encore " + Donnees.duree(Math.max(0, prisons.get(n).getAsLong() - now)));
        for (String n : muets.keySet()) sanctions.add("🔇 " + n + " : muet encore " + Donnees.duree(Math.max(0, muets.get(n).getAsLong() - now)));
        out.add("sanctions", sanctions);
        // historique des sanctions (joueurs en ligne) et signalements
        JsonObject hist = etat.has("historique") ? etat.getAsJsonObject("historique") : new JsonObject(), histOut = new JsonObject();
        for (ServerPlayer c : liste) {
            String nl = c.getGameProfile().getName().toLowerCase();
            if (hist.has(nl)) histOut.add(c.getGameProfile().getName(), hist.get(nl));
        }
        out.add("historique", histOut);
        out.add("signalements", etat.has("signalements") ? etat.getAsJsonArray("signalements") : new JsonArray());
        JsonArray raisons = new JsonArray();
        RAISONS.forEach(raisons::add);
        out.add("raisons", raisons);
        return out.toString();
    }

    // ---- cosmétiques : « ouvrir », « equiper:<id> », « retirer:<emplacement> »
    private static void cosmetiques(ServerPlayer p, String action) {
        Scoreboard sb = p.server.getScoreboard();
        if (action.startsWith("retirer:")) {
            String e = action.substring(8);
            if (!Cosmetiques.EMPLACEMENTS.contains(e)) return;
            Objective o = objectif(sb, e, true);
            sb.getOrCreatePlayerScore(p, o).set(0);
            p.sendSystemMessage(Component.literal(Cosmetiques.nomEmplacement(e) + " : retiré.").withStyle(ChatFormatting.GRAY));
        } else if (action.startsWith("equiper:")) {
            Cosmetiques.Cosmetique c = Cosmetiques.parId(action.substring(8));
            if (c == null) return;
            if (!p.getTags().contains("pmc_a_" + c.id())) {
                p.sendSystemMessage(Component.literal("Tu n'as pas encore ce cosmétique : gagne-le dans une box !").withStyle(ChatFormatting.RED));
                return;
            }
            sb.getOrCreatePlayerScore(p, objectif(sb, c.emplacement(), true)).set(c.score());
            p.sendSystemMessage(Component.literal("✨ " + c.nom() + " équipé !").withStyle(ChatFormatting.AQUA));
        } else if (!action.equals("ouvrir")) {
            return;
        }
        // (ré)ouvre le menu avec l'état à jour
        JsonObject o = new JsonObject();
        o.add("portes", portes(p));
        JsonArray debloques = new JsonArray();
        for (Cosmetiques.Cosmetique c : Cosmetiques.LISTE) if (p.getTags().contains("pmc_a_" + c.id())) debloques.add(c.id());
        o.add("debloques", debloques);
        ecran(p, "cosmetiques", o.toString());
    }

    private Serveur() {}
}
