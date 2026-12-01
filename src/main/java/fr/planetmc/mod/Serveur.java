package fr.planetmc.mod;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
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
import java.util.UUID;

/** Côté serveur : lit le score « pmc_aura » (géré par le datapack du panneau) et le transmet aux clients qui ont le mod. */
public final class Serveur {
    private static final String OBJECTIF = "pmc_aura";
    private static int compteur = 0;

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

    static void demande(ServerPlayer p, String action) {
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
