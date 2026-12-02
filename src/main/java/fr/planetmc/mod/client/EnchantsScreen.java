package fr.planetmc.mod.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Outils du fondateur : enchanter l'objet en main avec n'importe quel enchantement, à n'importe quel niveau (1 à 255),
 * même incompatible — comme le menu d'enchantement de NEI. Clic gauche : appliquer ; clic droit : retirer.
 */
public class EnchantsScreen extends Screen {
    private final JsonObject d;
    private final List<JsonObject> tous = new ArrayList<>(), vus = new ArrayList<>();
    // gardés d'une ouverture à l'autre (l'écran est rouvert après chaque enchantement)
    private static String recherche = "";
    private static String niveauTexte = "5";
    private static int defile = 0;
    private EditBox chercher, niveau;
    private int x0, y0, colW, cols, lignes;
    private static final int H = 13;

    public EnchantsScreen(JsonObject d) {
        super(Component.literal("✨ Enchantements (fondateur)"));
        this.d = d;
        for (JsonElement e : Outils.a(d, "liste")) tous.add(e.getAsJsonObject());
    }

    private static String nom(JsonObject e) {
        String k = Outils.s(e, "cle");
        return k.isEmpty() ? Outils.s(e, "id") : Component.translatable(k).getString();
    }

    private int niveau() {
        try { return Math.max(1, Math.min(255, Integer.parseInt(niveauTexte))); } catch (NumberFormatException ex) { return 1; }
    }

    private void filtrer() {
        vus.clear();
        String q = recherche.toLowerCase(Locale.ROOT);
        for (JsonObject e : tous) if (q.isEmpty() || nom(e).toLowerCase(Locale.ROOT).contains(q) || Outils.s(e, "id").contains(q)) vus.add(e);
        int max = Math.max(0, (vus.size() + cols - 1) / cols - lignes);
        defile = Math.max(0, Math.min(defile, max));
    }

    @Override
    protected void init() {
        cols = width > 420 ? 2 : 1;
        colW = Math.min(200, (width - 30) / cols);
        x0 = width / 2 - (cols * colW + (cols - 1) * 6) / 2;
        y0 = 62;
        lignes = Math.max(3, (height - y0 - 26) / H);
        chercher = new EditBox(font, x0, 40, Math.min(150, colW), 16, Component.literal("Rechercher"));
        chercher.setHint(Component.literal("rechercher…").withStyle(ChatFormatting.DARK_GRAY));
        chercher.setValue(recherche);
        chercher.setResponder(s -> { recherche = s; filtrer(); });
        addRenderableWidget(chercher);
        int xn = x0 + Math.min(150, colW) + 8;
        addRenderableWidget(Button.builder(Component.literal("−"), b -> changer(-1)).bounds(xn, 40, 16, 16).build());
        niveau = new EditBox(font, xn + 18, 40, 34, 16, Component.literal("Niveau"));
        niveau.setFilter(s -> s.matches("[0-9]{0,3}"));
        niveau.setValue(niveauTexte);
        niveau.setResponder(s -> niveauTexte = s);
        niveau.setTooltip(Tooltip.create(Component.literal("Niveau appliqué (1 à 255)")));
        addRenderableWidget(niveau);
        addRenderableWidget(Button.builder(Component.literal("+"), b -> changer(1)).bounds(xn + 54, 40, 16, 16).build());
        addRenderableWidget(Button.builder(Component.literal("Max"), b -> { niveauTexte = "255"; niveau.setValue("255"); }).bounds(xn + 72, 40, 30, 16)
            .tooltip(Tooltip.create(Component.literal("Niveau 255"))).build());
        addRenderableWidget(Button.builder(Component.literal("← Retour"), b -> onClose()).bounds(width - 64, 4, 60, 16).build());
        filtrer();
    }

    private void changer(int s) {
        niveauTexte = String.valueOf(Math.max(1, Math.min(255, niveau() + s)));
        niveau.setValue(niveauTexte);
    }

    private JsonObject sous(double mx, double my) {
        if (my < y0 || mx < x0) return null;
        int r = (int) ((my - y0) / H), c = (int) ((mx - x0) / (colW + 6));
        if (r >= lignes || c >= cols || mx > x0 + c * (colW + 6) + colW) return null;
        int k = (defile + r) * cols + c;
        return k < vus.size() ? vus.get(k) : null;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int bouton) {
        JsonObject e = sous(mx, my);
        if (e != null && (bouton == 0 || bouton == 1)) {
            if (Outils.s(d, "objet").isEmpty()) return true;
            Outils.demander("enchanter:" + Outils.s(e, "id") + ":" + (bouton == 1 ? 0 : niveau()), null);
            return true;
        }
        return super.mouseClicked(mx, my, bouton);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        int max = Math.max(0, (vus.size() + cols - 1) / cols - lignes);
        defile = Math.max(0, Math.min(max, defile - (int) Math.signum(sy) * 3));
        return true;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        g.fillGradient(0, 0, width, height, 0xF2050A1C, 0xF2160B33);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        g.drawCenteredString(font, title.copy().withStyle(ChatFormatting.BOLD, ChatFormatting.GOLD), width / 2, 10, 0xFFFFFF);
        String obj = Outils.s(d, "nomObjet");
        g.drawCenteredString(font, obj.isEmpty() ? Component.literal("Prends en main l'objet à enchanter, puis rouvre cet écran.").withStyle(ChatFormatting.RED)
            : Component.literal("Objet en main : ").withStyle(ChatFormatting.GRAY).append(Component.literal(obj).withStyle(ChatFormatting.AQUA)), width / 2, 24, 0xFFFFFF);
        JsonObject survol = sous(mx, my);
        for (int r = 0; r < lignes; r++) for (int c = 0; c < cols; c++) {
            int k = (defile + r) * cols + c;
            if (k >= vus.size()) continue;
            JsonObject e = vus.get(k);
            int x = x0 + c * (colW + 6), y = y0 + r * H;
            int actuel = Outils.i(e, "niveau");
            if (e == survol) g.fill(x - 2, y - 1, x + colW, y + H - 2, 0x40FFFFFF);
            int coul = actuel > 0 ? 0x7CFF7C : Outils.b(e, "ok") ? 0xFFFFFF : 0x8A8A9A;
            String t = nom(e);
            String droite = (actuel > 0 ? "niv. " + actuel + " · " : "") + "max " + Outils.i(e, "max");
            int place = colW - font.width(droite) - 8;
            if (font.width(t) > place) t = font.plainSubstrByWidth(t, place - 6) + "…";
            g.drawString(font, t, x, y, coul, true);
            g.drawString(font, droite, x + colW - font.width(droite) - 4, y, actuel > 0 ? 0x7CFF7C : 0x9090A8, false);
        }
        g.drawCenteredString(font, Component.literal(vus.size() + " enchantements · clic gauche : appliquer au niveau " + niveau() + " · clic droit : retirer · molette : défiler")
            .withStyle(ChatFormatting.DARK_GRAY), width / 2, height - 14, 0xFFFFFF);
        if (survol != null) g.renderTooltip(font, Component.literal(Outils.s(survol, "id") + (Outils.b(survol, "ok") ? "" : " (incompatible avec cet objet : appliqué quand même)")), mx, my);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
