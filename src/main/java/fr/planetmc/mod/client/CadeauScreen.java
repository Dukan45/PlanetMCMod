package fr.planetmc.mod.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Cadeau du jour : 7 cases (une par jour de la série), la case du jour brille. */
public class CadeauScreen extends Screen {
    private final JsonObject d;
    private int x0, cl, y0;

    public CadeauScreen(JsonObject d) {
        super(Component.literal("🎁 Cadeau du jour"));
        this.d = d;
    }

    @Override
    protected void init() {
        cl = Math.min(58, (width - 40) / 7 - 4);
        x0 = width / 2 - (7 * (cl + 4) - 4) / 2;
        y0 = 52;
        boolean dispo = Outils.b(d, "dispo");
        int bas = y0 + 84;
        Button prendre = Button.builder(Component.literal(dispo ? "🎁 Prendre mon cadeau" : "✔ Déjà pris — reviens dans " + Outils.s(d, "reste"))
            .withStyle(dispo ? ChatFormatting.GOLD : ChatFormatting.GRAY), b -> Outils.demander("cadeau_prendre", "cadeau"))
            .bounds(width / 2 - 100, bas, 200, 20).build();
        prendre.active = dispo;
        addRenderableWidget(prendre);
        addRenderableWidget(Button.builder(Component.literal("◀ Menu"), b -> Outils.demander("menu", "menu")).bounds(width / 2 - 100, bas + 26, 98, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Fermer"), b -> onClose()).bounds(width / 2 + 2, bas + 26, 98, 20).build());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        g.fillGradient(0, 0, width, height, 0xF2050A1C, 0xF2160B33);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        g.drawCenteredString(font, title.copy().withStyle(ChatFormatting.BOLD, ChatFormatting.GOLD), width / 2, 14, 0xFFFFFF);
        int serie = Outils.i(d, "serie");
        g.drawCenteredString(font, "§7Série : §e" + serie + " jour" + (serie > 1 ? "s" : "") + " §8•  §7record : §6" + Outils.i(d, "meilleure"), width / 2, 28, 0xFFFFFF);
        g.drawCenteredString(font, "§8Un jour raté = la série repart du jour 1", width / 2, 38, 0xFFFFFF);
        int jour = Outils.i(d, "jour");
        boolean dispo = Outils.b(d, "dispo");
        JsonArray cases = Outils.a(d, "cadeaux");
        List<Component> bulle = null;
        for (int k = 0; k < cases.size(); k++) {
            int x = x0 + k * (cl + 4), y = y0, h = 76;
            boolean fait = k < jour || (k == jour && !dispo), aujourdhui = k == jour && dispo;
            int bord = aujourdhui ? (Util.getMillis() / 300 % 2 == 0 ? 0xFFFFD54F : 0xFFFFAA00) : fait ? 0xFF55FF55 : 0xFF3A4A8A;
            g.fill(x, y, x + cl, y + h, aujourdhui ? 0xE0332A10 : fait ? 0xC0102A18 : 0xC0121735);
            g.renderOutline(x, y, cl, h, bord);
            if (k == 6) g.fill(x + 1, y + 1, x + cl - 1, y + 3, 0xFFB57BFF);
            g.drawCenteredString(font, (k == 6 ? "§d" : aujourdhui ? "§e" : "§f") + "Jour " + (k + 1), x + cl / 2, y + 5, 0xFFFFFF);
            JsonArray r = cases.get(k).getAsJsonArray();
            int n = r.size(), ix = x + cl / 2 - (n * 18 - 2) / 2;
            List<Component> lignes = new ArrayList<>();
            lignes.add(Component.literal("Jour " + (k + 1)).withStyle(ChatFormatting.GOLD));
            for (int i = 0; i < n; i++) {
                JsonObject o = r.get(i).getAsJsonObject();
                g.renderItem(Outils.objet(Outils.s(o, "icone")), ix + i * 18, y + 22);
                lignes.add(Component.literal("• " + Outils.s(o, "texte")).withStyle(ChatFormatting.YELLOW));
            }
            String court = court(r);
            float sc = Math.min(1f, (cl - 4) / (float) Math.max(1, font.width(court)));
            g.pose().pushPose();
            g.pose().translate(x + cl / 2f, y + 46, 0);
            g.pose().scale(sc, sc, 1);
            g.drawCenteredString(font, court, 0, 0, 0xDDDDDD);
            g.pose().popPose();
            if (fait) g.drawCenteredString(font, "§a✔", x + cl / 2, y + 60, 0xFFFFFF);
            else if (aujourdhui) g.drawCenteredString(font, "§6Aujourd'hui", x + cl / 2, y + 60, 0xFFFFFF);
            if (mx >= x && mx < x + cl && my >= y && my < y + h) bulle = lignes;
        }
        if (bulle != null) g.renderComponentTooltip(font, bulle, mx, my);
    }

    private static String court(JsonArray r) {
        StringBuilder s = new StringBuilder();
        for (JsonElement e : r) {
            if (s.length() > 0) s.append(" + ");
            String t = Outils.s(e.getAsJsonObject(), "texte");
            String[] m = t.split(" ");
            if (t.endsWith(" pièces")) s.append(m[0]).append("$");
            else if (t.contains(" clé")) s.append(m[0]).append(" ").append(m[m.length - 1]);
            else s.append(t);
        }
        return s.toString();
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
