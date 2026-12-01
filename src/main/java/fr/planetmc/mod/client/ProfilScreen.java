package fr.planetmc.mod.client;

import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;

/** Profil du joueur : grade, temps de jeu, votes et série, cosmétiques ; bouton pour voter. */
public class ProfilScreen extends Screen {
    private final JsonObject d;

    public ProfilScreen(JsonObject d) {
        super(Component.literal("📊 Mon profil"));
        this.d = d;
    }

    private int x0() { return Math.max(130, width / 2 - 60); }

    private static String temps(int minutes) { return minutes < 60 ? minutes + " min" : (minutes / 60) + " h " + String.format("%02d", minutes % 60); }
    private static String rang(int r) { return r <= 0 ? "" : r == 1 ? "  (1er !)" : "  (" + r + "e)"; }

    @Override
    protected void init() {
        int x = x0(), y = height - 54;
        String lien = Outils.s(d, "lienVote");
        Button voter = Button.builder(Component.literal(Outils.b(d, "voteAujourdhui") ? "✔ Déjà voté aujourd'hui" : "🗳 Voter maintenant").withStyle(ChatFormatting.GOLD),
            b -> { if (!lien.isEmpty()) minecraft.setScreen(new ConfirmLinkScreen(ok -> { if (ok) Util.getPlatform().openUri(lien); minecraft.setScreen(this); }, lien, true)); })
            .bounds(x, y, 200, 20).build();
        voter.active = !lien.isEmpty();
        addRenderableWidget(voter);
        addRenderableWidget(Button.builder(Component.literal("◀ Menu"), b -> Outils.demander("menu", "menu")).bounds(x, y + 24, 98, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Fermer"), b -> onClose()).bounds(x + 102, y + 24, 98, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int x = x0(), y = 36;
        g.drawString(font, Component.literal(Outils.s(d, "pseudo")).withStyle(ChatFormatting.BOLD), x, 14, 0xFFFFFF);
        g.drawString(font, Component.literal(Outils.s(d, "grade")).withStyle(s -> s.withColor(Outils.couleur(Outils.s(d, "couleurGrade"), 0xAAAAAA))), x, 24, 0xFFFFFF);
        boolean stats = d.has("votesTotal");
        String[][] lignes = stats ? new String[][] {
            { "⏱ Temps de jeu ce mois", temps(Outils.i(d, "tempsMois")) + rang(Outils.i(d, "rangTemps")) },
            { "⏱ Temps de jeu total", temps(Outils.i(d, "tempsTotal")) },
            { "🗳 Votes ce mois", Outils.i(d, "votesMois") + rang(Outils.i(d, "rangVotes")) },
            { "🗳 Votes au total", String.valueOf(Outils.i(d, "votesTotal")) },
            { "🔥 Série de votes", Outils.i(d, "serie") + " jour(s) — clé légendaire à " + Outils.i(d, "serieBut") },
            { "✨ Cosmétiques", Outils.i(d, "cosmetiques") + " / " + Outils.i(d, "cosmetiquesTotal") },
        } : new String[][] { { "Statistiques", "pas encore reçues (réessaie dans une minute)" } };
        for (String[] l : lignes) {
            g.drawString(font, Component.literal(l[0]).withStyle(ChatFormatting.GRAY), x, y, 0xFFFFFF);
            g.drawString(font, l[1], x + 130, y, 0xFFFFFF);
            y += 13;
        }
        if (stats) {
            int serie = Outils.i(d, "serie"), but = Math.max(1, Outils.i(d, "serieBut"));
            int lg = 200, rempli = Math.min(lg, lg * (serie % but == 0 && serie > 0 ? but : serie % but) / but);
            g.fill(x, y + 4, x + lg, y + 10, 0xFF333333);
            g.fill(x, y + 4, x + rempli, y + 10, 0xFFFFAA00);
            g.drawString(font, Component.literal("Vote chaque jour pour garder ta série !").withStyle(ChatFormatting.DARK_GRAY), x, y + 14, 0xFFFFFF);
        }
        if (minecraft != null && minecraft.player != null && x > 90)
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, 10, 30, x - 10, height - 20, 55, 0.0625f, mouseX, mouseY, minecraft.player);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
