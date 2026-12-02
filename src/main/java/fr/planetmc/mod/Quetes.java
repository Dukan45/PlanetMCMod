package fr.planetmc.mod;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Enemy;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Quêtes du jour : 3 objectifs par jour (les mêmes pour tout le monde, dont toujours « voter »).
 * Chaque quête réussie = 1 clé de vote ; les 3 = 1 clé cosmétique en plus.
 * Progression gardée dans les données du joueur (« pmc_quetes »), remise à zéro chaque jour.
 */
public final class Quetes {
    public record Quete(String type, int but, String texte) {}

    private static final List<Quete> POOL = List.of(
        new Quete("casser", 300, "Casser 300 blocs"), new Quete("monstres", 25, "Vaincre 25 monstres"),
        new Quete("jouer", 45, "Jouer 45 minutes"), new Quete("marcher", 2000, "Parcourir 2 000 blocs"),
        new Quete("pecher", 5, "Pêcher 5 fois"), new Quete("fabriquer", 64, "Fabriquer 64 objets"));
    private static final Quete VOTER = new Quete("voter", 1, "Voter pour le serveur (/vote)");

    private static final Map<UUID, double[]> POSITIONS = new HashMap<>();

    static long jour() { return LocalDate.now().toEpochDay(); }

    /** Les 3 quêtes du jour : voter + 2 tirées au sort (même tirage pour tout le monde). */
    static List<Quete> duJour() {
        List<Quete> l = new ArrayList<>(POOL), out = new ArrayList<>();
        Random r = new Random(jour() * 7919L);
        out.add(VOTER);
        for (int k = 0; k < 2; k++) out.add(l.remove(r.nextInt(l.size())));
        return out;
    }

    private static CompoundTag donnees(ServerPlayer p) {
        CompoundTag pd = p.getPersistentData(), q = pd.getCompound("pmc_quetes");
        if (q.getLong("jour") != jour()) {
            q = new CompoundTag();
            q.putLong("jour", jour());
        }
        pd.put("pmc_quetes", q);
        return q;
    }

    /** Ajoute de la progression ; annonce la quête terminée. */
    static void avancer(ServerPlayer p, String type, int n) {
        if (n <= 0) return;
        for (Quete q : duJour()) {
            if (!q.type().equals(type)) continue;
            CompoundTag d = donnees(p);
            int avant = d.getInt(type), apres = Math.min(q.but(), avant + n);
            d.putInt(type, apres);
            if (avant < q.but() && apres >= q.but())
                Serveur.notif(p, "✔ Quête terminée !", q.texte() + " : récupère ta clé (K → Quêtes)", "minecraft:writable_book");
        }
    }

    // ---- événements du jeu
    static void bloc(BlockEvent.BreakEvent e) { if (e.getPlayer() instanceof ServerPlayer p) { avancer(p, "casser", 1); Joueurs.stat(p, "blocs", 1); } }
    static void mort(LivingDeathEvent e) {
        if (e.getEntity() instanceof Enemy && e.getSource().getEntity() instanceof ServerPlayer p) { avancer(p, "monstres", 1); Joueurs.stat(p, "monstres", 1); }
    }
    static void peche(ItemFishedEvent e) { if (e.getEntity() instanceof ServerPlayer p) avancer(p, "pecher", 1); }
    static void fabrication(PlayerEvent.ItemCraftedEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) avancer(p, "fabriquer", Math.max(1, e.getCrafting().getCount()));
    }

    /** Toutes les secondes (depuis Serveur.tick) : distance parcourue, et minutes de jeu toutes les 60 s. */
    static void seconde(ServerPlayer p, int compteur, JsonObject profil) {
        double[] avant = POSITIONS.put(p.getUUID(), new double[] { p.getX(), p.getZ() });
        if (avant != null && !p.isSpectator()) {
            double d = Math.hypot(p.getX() - avant[0], p.getZ() - avant[1]);
            if (d > 0.5 && d < 60) avancer(p, "marcher", (int) Math.round(d));   // pas les téléportations
        }
        if (compteur % 1200 == 0) avancer(p, "jouer", 1);
        if (profil != null && profil.has("voteAujourdhui") && profil.get("voteAujourdhui").getAsBoolean()) avancer(p, "voter", 1);
    }

    static void oublier(UUID u) { POSITIONS.remove(u); }

    /** JSON de l'écran des quêtes. */
    static String json(ServerPlayer p) {
        CompoundTag d = donnees(p);
        JsonObject o = new JsonObject();
        JsonArray l = new JsonArray();
        int k = 0;
        for (Quete q : duJour()) {
            JsonObject x = new JsonObject();
            x.addProperty("texte", q.texte());
            x.addProperty("but", q.but());
            x.addProperty("fait", Math.min(q.but(), d.getInt(q.type())));
            x.addProperty("recu", (d.getInt("recu") & (1 << k)) != 0);
            l.add(x);
            k++;
        }
        o.add("quetes", l);
        o.addProperty("bonus", d.getBoolean("bonus"));
        long fin = (jour() + 1) * 86400000L - System.currentTimeMillis();   // approximatif (minuit UTC)
        o.addProperty("reste", Donnees.duree(Math.max(60000, fin)));
        return o.toString();
    }

    /** Récupère la récompense de la quête n (0, 1, 2). */
    static void recuperer(ServerPlayer p, int n) {
        List<Quete> l = duJour();
        if (n < 0 || n >= l.size()) return;
        CompoundTag d = donnees(p);
        Quete q = l.get(n);
        int recu = d.getInt("recu");
        if ((recu & (1 << n)) != 0 || d.getInt(q.type()) < q.but()) return;
        JsonObject cles = Donnees.clesGive(p.server);
        if (!cles.has("vote")) { p.sendSystemMessage(net.minecraft.network.chat.Component.literal("Récompense indisponible sur ce serveur.")); return; }
        d.putInt("recu", recu | (1 << n));
        donner(p, cles.get("vote").getAsString(), 1);
        Joueurs.stat(p, "quetes", 1);
        Progression.ajouterXp(p, 40, "quête");
        if (d.getInt("recu") == 0b111 && !d.getBoolean("bonus") && cles.has("cosmetique")) {
            d.putBoolean("bonus", true);
            donner(p, cles.get("cosmetique").getAsString(), 1);
            Progression.ajouterXp(p, 60, "les 3 quêtes");
            Serveur.notif(p, "🎉 Toutes les quêtes du jour !", "Bonus : 1 clé cosmétique", "minecraft:nether_star");
        }
    }

    private static void donner(ServerPlayer p, String give, int n) {
        p.server.getCommands().performPrefixedCommand(p.server.createCommandSourceStack().withSuppressedOutput(),
            "give " + p.getGameProfile().getName() + " " + give + " " + n);
    }

    private Quetes() {}
}
