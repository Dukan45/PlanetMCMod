package fr.planetmc.mod;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.Scoreboard;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** Côté serveur : synchronise les cosmétiques portés et traite les actions demandées depuis les écrans du mod. */
public final class Serveur {
    private static final String OBJECTIF = "pmc_aura";
    private static int compteur = 0;

    // commandes PlanetMC (KubeJS / datapack) qu'un écran peut lancer au nom du joueur
    private static final Set<String> COMMANDES = Set.of("boxes", "box", "cles", "vote", "discord", "boutique", "site", "regles", "staff", "classement", "aide", "lobby");
    private static final Set<String> ACTIONS_MOD = Set.of("avertir", "muet", "parole", "prison", "liberer", "kick", "ban", "tpvers", "tpici", "inv", "ender");
    public static final List<String> RAISONS = List.of("Triche / client modifié", "Insultes / irrespect", "Grief / vol", "Spam / publicité", "Comportement", "Autre");
    private static final Pattern PSEUDO = Pattern.compile("[A-Za-z0-9_]{1,16}"), ID_KIT = Pattern.compile("[a-z0-9_]{1,20}");

    static void tick(ServerTickEvent.Post event) {
        if (++compteur % 20 != 0) return;   // une fois par seconde
        MinecraftServer serveur = event.getServer();
        Scoreboard sb = serveur.getScoreboard();
        Objective o = sb.getObjective(OBJECTIF);
        Map<UUID, Integer> scores = new HashMap<>();
        for (ServerPlayer p : serveur.getPlayerList().getPlayers()) {
            int v = 0;
            if (o != null) {
                ReadOnlyScoreInfo info = sb.getPlayerScoreInfo(p, o);
                if (info != null) v = info.value();
            }
            if (v != 0) scores.put(p.getUUID(), v);
        }
        Reseau.Portes paquet = new Reseau.Portes(scores);
        for (ServerPlayer p : serveur.getPlayerList().getPlayers()) {
            // tag lu par le datapack du panneau : ce joueur a le mod (ses ailes sont dessinées en 3D, pas en particules)
            if (!p.connection.hasChannel(Reseau.Portes.TYPE)) { p.removeTag("pmc_mod"); continue; }
            p.addTag("pmc_mod");
            PacketDistributor.sendToPlayer(p, paquet);
        }
    }

    static boolean estStaff(ServerPlayer p) { return p.hasPermissions(2) || p.getTags().contains("pmc_staff"); }

    /** Lance une commande comme si le joueur l'avait tapée (les permissions du joueur s'appliquent). */
    private static void commande(ServerPlayer p, String cmd) {
        p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack(), cmd);
    }

    private static void ecran(ServerPlayer p, String nom, String json) { PacketDistributor.sendToPlayer(p, new Reseau.Ecran(nom, json)); }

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
        if (action.equals("moderation") || action.equals("prisonici") || action.startsWith("mod:")) { moderation(p, action); return; }
        cosmetiques(p, action);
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
        JsonArray raisons = new JsonArray();
        RAISONS.forEach(raisons::add);
        out.add("raisons", raisons);
        return out.toString();
    }

    // ---- cosmétiques
    private static void cosmetiques(ServerPlayer p, String action) {
        Scoreboard sb = p.server.getScoreboard();
        Objective o = sb.getObjective(OBJECTIF);
        if (o == null) {
            p.sendSystemMessage(Component.literal("Les cosmétiques ne sont pas encore installés sur ce serveur.").withStyle(ChatFormatting.RED));
            return;
        }
        if (action.equals("retirer")) {
            sb.getOrCreatePlayerScore(p, o).set(0);
            p.sendSystemMessage(Component.literal("Aura retirée.").withStyle(ChatFormatting.GRAY));
        } else if (action.startsWith("equiper:")) {
            Cosmetiques.Cosmetique c = Cosmetiques.parId(action.substring(8));
            if (c == null) return;
            if (!p.getTags().contains("pmc_a_" + c.id())) {
                p.sendSystemMessage(Component.literal("Tu n'as pas encore cette aura : gagne-la dans une box cosmétique !").withStyle(ChatFormatting.RED));
                return;
            }
            sb.getOrCreatePlayerScore(p, o).set(c.score());
            p.sendSystemMessage(Component.literal("✨ " + c.nom() + " équipée !").withStyle(ChatFormatting.AQUA));
        } else if (!action.equals("ouvrir")) {
            return;
        }
        // (ré)ouvre le menu avec l'état à jour
        ReadOnlyScoreInfo info = sb.getPlayerScoreInfo(p, o);
        List<String> debloques = new ArrayList<>();
        for (Cosmetiques.Cosmetique c : Cosmetiques.LISTE) if (p.getTags().contains("pmc_a_" + c.id())) debloques.add(c.id());
        PacketDistributor.sendToPlayer(p, new Reseau.Menu(info == null ? 0 : info.value(), debloques));
    }

    private Serveur() {}
}
