package fr.planetmc.mod.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Écran des box : la liste à gauche (avec tes clés), les chances de chaque lot à droite, bouton « Ouvrir ». */
public class BoxesScreen extends Screen {
    private final List<JsonObject> boxes = new ArrayList<>();
    private static String choisie = null;
    private int page = 0;

    public BoxesScreen(JsonObject d) {
        super(Component.literal("📦 Les box"));
        for (JsonElement e : Outils.a(d, "boxes")) boxes.add(e.getAsJsonObject());
        if (choisie == null || boxes.stream().noneMatch(b -> Outils.s(b, "type").equals(choisie)))
            choisie = boxes.isEmpty() ? null : Outils.s(boxes.get(0), "type");
    }

    private static final int LG = 130, LD = 230, LIGNE = 18, Y0 = 36;

    private int xg() { return width / 2 - (LG + 10 + LD) / 2; }
    private int xd() { return xg() + LG + 10; }
    private int parPage() { return Math.max(3, (height - Y0 - 70) / LIGNE); }

    private JsonObject box() {
        for (JsonObject b : boxes) if (Outils.s(b, "type").equals(choisie)) return b;
        return null;
    }

    @Override
    protected void init() {
        int y = Y0;
        for (JsonObject b : boxes) {
            String t = Outils.s(b, "type");
            int n = Outils.i(b, "n");
            Button bt = Button.builder(Component.literal((t.equals(choisie) ? "▶ " : "") + Outils.s(b, "nom"))
                    .withStyle(s -> s.withColor(Outils.couleur(Outils.s(b, "couleur"), 0xFFFFFF)))
                    .append(Component.literal(n > 0 ? "  🔑" + n : "").withStyle(ChatFormatting.YELLOW)),
                    btn -> { choisie = t; page = 0; rebuildWidgets(); })
                .bounds(xg(), y, LG, 20).build();
            bt.setTooltip(Tooltip.create(Component.literal(Outils.s(b, "cle") + " : " + n)));
            addRenderableWidget(bt);
            y += 24;
        }
        JsonObject b = box();
        int yBas = height - 30;
        if (b != null) {
            int n = Outils.i(b, "n"), pages = Math.max(1, (Outils.a(b, "lots").size() + parPage() - 1) / parPage());
            page = Math.min(page, pages - 1);
            Button ouvrir = Button.builder(Component.literal(n > 0 ? "Ouvrir (" + n + " clé" + (n > 1 ? "s" : "") + ")" : "Pas de clé").withStyle(n > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY),
                btn -> { onClose(); Outils.demander("ouvrir_box:" + choisie, null); }).bounds(xd(), yBas, 110, 20).build();
            ouvrir.active = n > 0;
            ouvrir.setTooltip(Tooltip.create(Component.literal(n > 0 ? "Utilise 1 " + Outils.s(b, "cle").toLowerCase() + " et lance la roulette" : "Gagne des clés en votant, avec les quêtes du jour ou dans la boutique")));
            addRenderableWidget(ouvrir);
            if (pages > 1) {
                Button p = Button.builder(Component.literal("◀"), x -> { page--; rebuildWidgets(); }).bounds(xd() + 116, yBas, 24, 20).build();
                p.active = page > 0; addRenderableWidget(p);
                Button s = Button.builder(Component.literal("▶"), x -> { page++; rebuildWidgets(); }).bounds(xd() + 144, yBas, 24, 20).build();
                s.active = page < pages - 1; addRenderableWidget(s);
            }
        }
        addRenderableWidget(Button.builder(Component.literal("◀ Menu"), x -> Outils.demander("menu", "menu")).bounds(xg(), yBas, LG / 2 - 2, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Fermer"), x -> onClose()).bounds(xg() + LG / 2 + 2, yBas, LG / 2 - 2, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title.copy().withStyle(ChatFormatting.BOLD), width / 2, 12, 0xFFFFFF);
        JsonObject b = box();
        if (b == null) { g.drawCenteredString(font, "Aucune box sur ce serveur.", width / 2, 60, 0xAAAAAA); return; }
        int x = xd(), y = Y0;
        g.drawString(font, Component.literal("Chances — " + Outils.s(b, "nom")).withStyle(ChatFormatting.GRAY), x, y - 12, 0xFFFFFF);
        var lots = Outils.a(b, "lots");
        int debut = page * parPage();
        for (int k = debut; k < Math.min(lots.size(), debut + parPage()); k++) {
            JsonObject l = lots.get(k).getAsJsonObject();
            g.fill(x, y, x + LD, y + LIGNE - 2, k % 2 == 0 ? 0x44000000 : 0x22000000);
            g.renderItem(Outils.objet(Outils.s(l, "icone")), x + 1, y);
            String nom = l.has("objet") ? Outils.objet(Outils.s(l, "objet")).getHoverName().getString() + " " + Outils.s(l, "quantite") : Outils.s(l, "nom");
            g.drawString(font, font.plainSubstrByWidth(nom, LD - 70), x + 20, y + 4, l.has("objet") ? 0xFFFFFF : 0x55FFFF);
            String pct = Outils.s(l, "pct");
            g.drawString(font, pct, x + LD - 4 - font.width(pct), y + 4, Outils.couleur(Outils.s(b, "couleur"), 0xFFFF55));
            y += LIGNE;
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
