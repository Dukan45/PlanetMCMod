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

/** Pass de saison : 30 paliers, piste gratuite (haut) et piste VIP (bas), à faire défiler. */
public class PassScreen extends Screen {
    private final JsonObject d;
    private final List<JsonObject> paliers = new ArrayList<>();
    private static int debut = -1;   // premier palier affiché (gardé quand l'écran est rouvert)
    private int vis, cl, x0;
    private static final int Y0 = 56, CH = 50, E = 4;

    public PassScreen(JsonObject d) {
        super(Component.literal("⭐ Pass de saison"));
        this.d = d;
        for (JsonElement e : Outils.a(d, "paliers")) paliers.add(e.getAsJsonObject());
    }

    @Override
    protected void init() {
        cl = 50;
        vis = Math.max(3, Math.min(10, (width - 60) / (cl + E)));
        x0 = width / 2 - (vis * (cl + E) - E) / 2;
        if (debut < 0) debut = Math.max(0, Math.min(paliers.size() - vis, Outils.i(d, "palier") - 1));
        debut = Math.max(0, Math.min(debut, paliers.size() - vis));
        int yf = Y0 + 2 * CH + 8;
        addRenderableWidget(Button.builder(Component.literal("◀"), b -> { debut = Math.max(0, debut - vis); rebuildWidgets(); })
            .bounds(x0 - 24, Y0 + CH - 10, 20, 20).build()).active = debut > 0;
        addRenderableWidget(Button.builder(Component.literal("▶"), b -> { debut = Math.min(paliers.size() - vis, debut + vis); rebuildWidgets(); })
            .bounds(x0 + vis * (cl + E), Y0 + CH - 10, 20, 20).build()).active = debut + vis < paliers.size();
        int w = vis * (cl + E) - E;
        addRenderableWidget(Button.builder(Component.literal("⭐ Tout récupérer").withStyle(ChatFormatting.GOLD), b -> Outils.demander("pass_tout", "pass prendre"))
            .bounds(x0, yf, w / 2 - 2, 20).build());
        addRenderableWidget(Button.builder(Component.literal("◀ Menu"), b -> Outils.demander("menu", "menu")).bounds(x0 + w / 2 + 2, yf, w / 4 - 3, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Fermer"), b -> onClose()).bounds(x0 + w - (w / 4 - 3), yf, w / 4 - 3, 20).build());
    }

    @Override
    public boolean mouseClicked(double mx, double my, int bouton) {
        if (bouton == 0) {
            int pal = Outils.i(d, "palier");
            for (int k = 0; k < vis && debut + k < paliers.size(); k++) {
                JsonObject p = paliers.get(debut + k);
                int n = Outils.i(p, "n"), x = x0 + k * (cl + E);
                for (int piste = 0; piste < 2; piste++) {
                    int y = Y0 + piste * CH;
                    if (mx < x || mx >= x + cl || my < y || my >= y + CH - 12) continue;
                    boolean vipP = piste == 1, recu = Outils.b(p, vipP ? "vipRecu" : "libreRecu");
                    if (n <= pal && !recu && (!vipP || Outils.b(d, "vip"))) {
                        Outils.demander("pass_prendre:" + n + ":" + (vipP ? "v" : "l"), "pass prendre");
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(mx, my, bouton);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        g.fillGradient(0, 0, width, height, 0xF2050A1C, 0xF2160B33);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        int pal = Outils.i(d, "palier"), xpP = Math.max(1, Outils.i(d, "xpPalier"));
        long xp = Outils.i(d, "xp");
        boolean vip = Outils.b(d, "vip");
        g.drawCenteredString(font, title.copy().withStyle(ChatFormatting.BOLD, ChatFormatting.AQUA), width / 2, 8, 0xFFFFFF);
        g.drawCenteredString(font, "§b" + Outils.s(d, "saison") + " §8• §7se termine dans §f" + Outils.s(d, "fin"), width / 2, 19, 0xFFFFFF);
        // barre d'XP du palier en cours
        int w = vis * (cl + E) - E, bx = x0, by = 32;
        boolean max = pal >= paliers.size();
        long dans = max ? xpP : xp % xpP;
        g.fill(bx, by, bx + w, by + 8, 0xFF222244);
        g.fill(bx, by, bx + (int) (w * dans / xpP), by + 8, 0xFF55E0FF);
        g.renderOutline(bx - 1, by - 1, w + 2, 10, 0xFF3A4A8A);
        g.drawCenteredString(font, max ? "§6Palier max atteint !" : "§fPalier " + pal + " §7→ " + (pal + 1) + " : §b" + dans + "/" + xpP + " XP", width / 2, by + 11, 0xFFFFFF);
        g.drawString(font, "§aGratuit", x0 - 24 - font.width("Gratuit") - 4 < 0 ? 2 : x0 - 24 - font.width("Gratuit") - 4, Y0 + 16, 0xFFFFFF, true);
        g.drawString(font, "§6VIP", x0 - 24 - font.width("VIP") - 4 < 0 ? 2 : x0 - 24 - font.width("VIP") - 4, Y0 + CH + 16, 0xFFFFFF, true);
        List<Component> bulle = null;
        for (int k = 0; k < vis && debut + k < paliers.size(); k++) {
            JsonObject p = paliers.get(debut + k);
            int n = Outils.i(p, "n"), x = x0 + k * (cl + E);
            boolean atteint = n <= pal;
            for (int piste = 0; piste < 2; piste++) {
                boolean vipP = piste == 1, recu = Outils.b(p, vipP ? "vipRecu" : "libreRecu"), bloque = vipP && !vip;
                int y = Y0 + piste * CH, h = CH - 12;
                boolean pret = atteint && !recu && !bloque;
                int fond = recu ? 0xC0183A20 : pret ? 0xE0332A10 : 0xC0121735;
                int bord = pret ? (Util.getMillis() / 300 % 2 == 0 ? 0xFFFFD54F : 0xFFFFAA00) : recu ? 0xFF55FF55 : vipP ? 0xFF8A6A2A : 0xFF3A4A8A;
                g.fill(x, y, x + cl, y + h, fond);
                g.renderOutline(x, y, cl, h, bord);
                JsonArray r = Outils.a(p, vipP ? "vipR" : "libre");
                int ix = x + cl / 2 - (r.size() * 17 - 1) / 2;
                List<Component> lignes = new ArrayList<>();
                lignes.add(Component.literal("Palier " + n + (vipP ? " — VIP" : " — gratuit")).withStyle(vipP ? ChatFormatting.GOLD : ChatFormatting.GREEN));
                for (int i = 0; i < r.size(); i++) {
                    JsonObject o = r.get(i).getAsJsonObject();
                    g.renderItem(Outils.objet(Outils.s(o, "icone")), ix + i * 17, y + 6);
                    lignes.add(Component.literal("• " + Outils.s(o, "texte")).withStyle(ChatFormatting.YELLOW));
                }
                String etat = recu ? "§a✔" : bloque ? "§8🔒" : pret ? "§eCliquer" : "§8—";
                g.drawCenteredString(font, etat, x + cl / 2, y + 25, 0xFFFFFF);
                if (bloque) lignes.add(Component.literal("Réservé aux grades achetés (boutique)").withStyle(ChatFormatting.GRAY));
                else if (pret) lignes.add(Component.literal("Clique pour récupérer").withStyle(ChatFormatting.GREEN));
                else if (!atteint) lignes.add(Component.literal("Atteins le palier " + n).withStyle(ChatFormatting.GRAY));
                if (mx >= x && mx < x + cl && my >= y && my < y + h) bulle = lignes;
            }
            // numéro du palier entre les deux pistes
            g.drawCenteredString(font, (atteint ? "§b" : "§8") + n, x + cl / 2, Y0 + CH - 10, 0xFFFFFF);
        }
        g.drawCenteredString(font, "§8" + Outils.s(d, "gagner"), width / 2, Y0 + 2 * CH - 4, 0xFFFFFF);
        if (bulle != null) g.renderComponentTooltip(font, bulle, mx, my);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
