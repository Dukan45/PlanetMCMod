package fr.planetmc.passerelle;

import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Adaptateur : sur les serveurs de la passerelle, pas d'écrans du mod côté joueur, tout passe par le chat. */
final class Serveur {
    static boolean aLeMod(ServerPlayer p) { return false; }

    static void ecran(ServerPlayer p, String nom, String json) { }

    static void notif(ServerPlayer p, String titre, String texte, String icone) {
        p.displayClientMessage(Component.literal(titre + " — " + texte).withStyle(ChatFormatting.GOLD), true);
    }

    static String nomServeur(MinecraftServer s) { return Donnees.nomServeur(s); }

    static void aller(ServerPlayer p, String portTexte) {
        if (!portTexte.matches("[0-9]{2,5}")) return;
        int port = Integer.parseInt(portTexte);
        JsonObject sv = Donnees.serveur(p.server, port);
        String hote = Joueurs.txt(Donnees.panneau(p.server), "hote");
        if (sv == null || hote.isEmpty()) return;
        String nom = Joueurs.txt(sv, "nom");
        if (sv.has("enLigne") && !sv.get("enLigne").getAsBoolean()) { p.sendSystemMessage(Component.literal(nom + " est hors ligne.").withStyle(ChatFormatting.GRAY)); return; }
        boolean ok = sv.has("transfert") && sv.get("transfert").getAsBoolean() && Plateforme.Ici.P.transferer(p, hote, port);
        if (ok) { p.sendSystemMessage(Component.literal("➜ Direction " + nom + "…").withStyle(ChatFormatting.AQUA)); return; }
        String adr = hote + (port == 25565 ? "" : ":" + port);
        p.sendSystemMessage(Component.literal("➜ " + nom + " : connecte-toi à ").withStyle(ChatFormatting.AQUA)
            .append(Component.literal(adr).withStyle(st -> st.withColor(ChatFormatting.GOLD).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, adr))))
            .append(Component.literal(" (clique pour copier)").withStyle(ChatFormatting.GRAY)));
    }

    private Serveur() {}
}
