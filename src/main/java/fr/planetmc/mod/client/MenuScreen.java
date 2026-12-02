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
    private int n;

    public MenuScreen(JsonObject donnees) {
        super(Component.literal("🌍 PlanetMC"));
        this.d = donnees;
    }

    private static final int COL = 3, L = 118, H = 20, E = 3;

    private int x0() { return Math.max(110, width / 2 - (COL * (L + E)) / 2 + 45); }

    private void bouton(String texte, ChatFormatting couleur, String aide, Button.OnPress action) {
        Button b = Button.builder(Component.literal(texte).withStyle(couleur), action)
            .bounds(x0() + (n % COL) * (L + E), 46 + (n / COL) * (H + E), L, H).build();
        if (aide != null) b.setTooltip(Tooltip.create(Component.literal(aide)));
        addRenderableWidget(b);
        n++;
    }

    private void cmd(String c) { onClose(); Outils.demander("cmd:" + c, c); }

    @Override
    protected void init() {
        n = 0;
        int kits = Outils.i(d, "kitsDispo"), cles = Outils.i(d, "totalCles");
        bouton("✨ Cosmétiques", ChatFormatting.AQUA, "Auras, ailes, capes, chapeaux, familiers, traînées", b -> Outils.demander("ouvrir", "cosmetiques"));
        bouton("🎒 Kits" + (kits > 0 ? " (" + kits + ")" : ""), ChatFormatting.GOLD, kits > 0 ? kits + " kit(s) à prendre !" : "Tes kits gratuits et ceux de ton grade", b -> Outils.demander("kits", "kits"));
        bouton("📜 Quêtes du jour", ChatFormatting.GREEN, "3 objectifs par jour = des clés gratuites", b -> Outils.demander("quetes", null));
        bouton("📦 Les box", ChatFormatting.YELLOW, "Voir les chances et ouvrir une box", b -> Outils.demander("boxes", "boxes"));
        StringBuilder detail = new StringBuilder();
        for (JsonElement e : Outils.a(d, "cles")) {
            JsonObject c = e.getAsJsonObject();
            if (detail.length() > 0) detail.append("\n");
            detail.append(Outils.s(c, "nom")).append(" : ").append(Outils.i(c, "n"));
        }
        bouton("🔑 Mes clés : " + cles, ChatFormatting.YELLOW, detail.length() > 0 ? detail.toString() : null, b -> cmd("cles"));
        bouton("📊 Profil et votes", ChatFormatting.GOLD, "Tes stats, ta série de votes, voter", b -> Outils.demander("profil", null));
        bouton("🏆 Classement", ChatFormatting.GOLD, "Les meilleurs joueurs du mois", b -> cmd("classement"));
        bouton("🌐 Serveurs", ChatFormatting.AQUA, "Changer de serveur PlanetMC", b -> Outils.demander("serveurs", null));
        bouton("😀 Émotes", ChatFormatting.LIGHT_PURPLE, "Saluer, dire GG… (touche Y)", b -> minecraft.setScreen(new EmotesScreen()));
        bouton("🛒 Boutique", ChatFormatting.GREEN, "Grades et cosmétiques", b -> cmd("boutique"));
        bouton("💬 Discord", ChatFormatting.LIGHT_PURPLE, "Rejoindre la communauté", b -> cmd("discord"));
        bouton("🌐 Le site", ChatFormatting.AQUA, "planetmc.fr", b -> cmd("site"));
        bouton("📖 Règlement", ChatFormatting.WHITE, "Le résumé des règles", b -> cmd("regles"));
        bouton("👥 Staff en ligne", ChatFormatting.YELLOW, "Qui peut t'aider maintenant", b -> cmd("staff"));
        bouton("📣 Signaler", ChatFormatting.RED, "Signaler un joueur à l'équipe", b -> Outils.demander("signaler", null));
        bouton("🏠 Lobby", ChatFormatting.WHITE, "Retour au lobby", b -> cmd("lobby"));
        bouton("Barre d'infos : " + (ClientEtat.barre() ? "oui" : "non"), ChatFormatting.GRAY, "Grade, argent, clés et kits en haut à gauche",
            b -> { ClientEtat.barre(!ClientEtat.barre()); rebuildWidgets(); });
        if (Outils.b(d, "staff")) bouton("🛡 Modération", ChatFormatting.RED, "Joueurs en ligne, sanctions, signalements", b -> Outils.demander("moderation", "moderation"));
        bouton("Fermer", ChatFormatting.GRAY, null, b -> onClose());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int cx = x0() + (COL * (L + E)) / 2;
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
