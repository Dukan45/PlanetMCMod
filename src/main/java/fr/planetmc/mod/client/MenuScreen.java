package fr.planetmc.mod.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;

/** Menu principal PlanetMC (touche K ou /menu). */
public class MenuScreen extends Screen {
    private final JsonObject d;

    public MenuScreen(JsonObject donnees) {
        super(Component.literal("🌍 PlanetMC"));
        this.d = donnees;
    }

    private static final int L = 150, H = 20, E = 3;

    private int x0() { return width / 2 - L - E / 2 + 50; }

    private void bouton(int col, int ligne, String texte, ChatFormatting couleur, String aide, Button.OnPress action) {
        Button b = Button.builder(Component.literal(texte).withStyle(couleur), action)
            .bounds(x0() + col * (L + E), 46 + ligne * (H + E), L, H).build();
        if (aide != null) b.setTooltip(Tooltip.create(Component.literal(aide)));
        addRenderableWidget(b);
    }

    private void cmd(String c) { onClose(); Outils.demander("cmd:" + c, c); }

    @Override
    protected void init() {
        int kits = Outils.i(d, "kitsDispo"), cles = Outils.i(d, "totalCles");
        bouton(0, 0, "✨ Cosmétiques", ChatFormatting.AQUA, "Tes auras et tes ailes", b -> Outils.demander("ouvrir", "cosmetiques"));
        bouton(1, 0, "🎒 Kits" + (kits > 0 ? " (" + kits + " dispo)" : ""), ChatFormatting.GOLD, "Tes kits gratuits et ceux de ton grade", b -> Outils.demander("kits", "kits"));
        bouton(0, 1, "📦 Les box", ChatFormatting.YELLOW, "Voir les lots et lancer un tirage", b -> cmd("boxes"));
        StringBuilder detail = new StringBuilder();
        for (JsonElement e : Outils.a(d, "cles")) {
            JsonObject c = e.getAsJsonObject();
            if (detail.length() > 0) detail.append("\n");
            detail.append(Outils.s(c, "nom")).append(" : ").append(Outils.i(c, "n"));
        }
        bouton(1, 1, "🔑 Mes clés : " + cles, ChatFormatting.YELLOW, detail.length() > 0 ? detail.toString() : null, b -> cmd("cles"));
        bouton(0, 2, "🗳 Voter", ChatFormatting.GOLD, "Chaque vote = une clé de vote !", b -> cmd("vote"));
        bouton(1, 2, "🏆 Classement", ChatFormatting.GOLD, "Les meilleurs joueurs du mois", b -> cmd("classement"));
        bouton(0, 3, "🛒 Boutique", ChatFormatting.GREEN, "Grades et cosmétiques", b -> cmd("boutique"));
        bouton(1, 3, "📜 Règlement", ChatFormatting.WHITE, "Le résumé des règles", b -> cmd("regles"));
        bouton(0, 4, "💬 Discord", ChatFormatting.LIGHT_PURPLE, "Rejoindre la communauté", b -> cmd("discord"));
        bouton(1, 4, "🌐 Le site", ChatFormatting.AQUA, "planetmc.fr", b -> cmd("site"));
        bouton(0, 5, "🌐 Serveurs", ChatFormatting.AQUA, "Changer de serveur PlanetMC", b -> Outils.demander("serveurs", null));
        bouton(1, 5, "😀 Émotes", ChatFormatting.LIGHT_PURPLE, "Saluer, dire GG… (touche Y)", b -> minecraft.setScreen(new EmotesScreen()));
        bouton(0, 6, "👥 Staff en ligne", ChatFormatting.YELLOW, "Qui peut t'aider maintenant", b -> cmd("staff"));
        bouton(1, 6, "🏠 Lobby", ChatFormatting.WHITE, "Retour au lobby", b -> cmd("lobby"));
        bouton(0, 7, "Barre d'infos : " + (ClientEtat.barre() ? "oui" : "non"), ChatFormatting.GRAY, "Grade, argent, clés et kits en haut à gauche",
            b -> { ClientEtat.barre(!ClientEtat.barre()); rebuildWidgets(); });
        if (Outils.b(d, "staff")) bouton(1, 7, "🛡 Modération", ChatFormatting.RED, "Joueurs en ligne et sanctions", b -> Outils.demander("moderation", "moderation"));
        bouton(Outils.b(d, "staff") ? 0 : 1, Outils.b(d, "staff") ? 8 : 7, "Fermer", ChatFormatting.GRAY, null, b -> onClose());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int cx = x0() + L + E / 2;
        g.drawCenteredString(font, title.copy().withStyle(ChatFormatting.BOLD), cx, 14, 0xFFFFFF);
        Component grade = Component.literal("Grade : ").withStyle(ChatFormatting.GRAY)
            .append(Component.literal(Outils.s(d, "grade")).withStyle(s -> s.withColor(Outils.couleur(Outils.s(d, "couleurGrade"), 0xAAAAAA))));
        g.drawCenteredString(font, grade, cx, 28, 0xFFFFFF);
        if (minecraft != null && minecraft.player != null && x0() > 90)
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, 10, 40, x0() - 10, height - 20, 55, 0.0625f, mouseX, mouseY, minecraft.player);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
