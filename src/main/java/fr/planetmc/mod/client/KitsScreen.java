package fr.planetmc.mod.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Écran des kits (/kits ou bouton du menu) : un kit par ligne, bouton « Prendre ». */
public class KitsScreen extends Screen {
    private final List<JsonObject> kits = new ArrayList<>();
    private int page;

    public KitsScreen(JsonObject donnees, int page) {
        super(Component.literal("🎒 Kits"));
        for (JsonElement e : Outils.a(donnees, "kits")) kits.add(e.getAsJsonObject());
        this.page = page;
    }

    private static final int LARGEUR = 320, HAUT_LIGNE = 30, Y0 = 40;

    private int x0() { return width / 2 - LARGEUR / 2; }
    private int parPage() { return Math.max(1, (height - Y0 - 40) / HAUT_LIGNE); }
    private int pages() { return Math.max(1, (kits.size() + parPage() - 1) / parPage()); }

    private static String nomObjet(JsonObject it) {
        String give = Outils.s(it, "give"), nom = Outils.s(it, "nom");
        if (!nom.isEmpty() && (give.contains("[") || give.contains("{"))) return nom;
        return Outils.objet(give).getHoverName().getString();
    }

    @Override
    protected void init() {
        page = Math.min(page, pages() - 1);
        int debut = page * parPage();
        for (int k = debut; k < Math.min(kits.size(), debut + parPage()); k++) {
            JsonObject kit = kits.get(k);
            int y = Y0 + (k - debut) * HAUT_LIGNE;
            boolean acces = Outils.b(kit, "acces");
            long reste = kit.get("reste").getAsLong();
            String etiquette = !acces ? "🔒" : reste < 0 ? "✔ Pris" : reste > 0 ? "⏳ " + Outils.s(kit, "resteTexte") : "Prendre";
            StringBuilder contenu = new StringBuilder("Contenu :");
            for (JsonElement e : Outils.a(kit, "items")) {
                JsonObject it = e.getAsJsonObject();
                contenu.append("\n • ").append(Outils.i(it, "n")).append(" × ").append(nomObjet(it));
            }
            contenu.append("\n\n").append(Outils.s(kit, "frequence")).append("\nAccès : ").append(Outils.s(kit, "grades"));
            if (!acces) contenu.append("\n\n🔒 Réservé à : ").append(Outils.s(kit, "grades"));
            String id = Outils.s(kit, "id");
            Button b = Button.builder(Component.literal(etiquette).withStyle(acces && reste == 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY),
                    btn -> Outils.demander("kit:" + id, "kits prendre " + id))
                .bounds(x0() + LARGEUR - 84, y + 4, 84, 20).build();
            b.active = acces && reste == 0;
            b.setTooltip(Tooltip.create(Component.literal(contenu.toString())));
            addRenderableWidget(b);
        }
        int yBas = height - 30;
        if (pages() > 1) {
            Button prec = Button.builder(Component.literal("◀"), b -> { page--; rebuildWidgets(); }).bounds(x0(), yBas, 30, 20).build();
            prec.active = page > 0;
            addRenderableWidget(prec);
            Button suiv = Button.builder(Component.literal("▶"), b -> { page++; rebuildWidgets(); }).bounds(x0() + 34, yBas, 30, 20).build();
            suiv.active = page < pages() - 1;
            addRenderableWidget(suiv);
        }
        addRenderableWidget(Button.builder(Component.literal("◀ Menu"), b -> Outils.demander("menu", "menu"))
            .bounds(x0() + LARGEUR - 168, yBas, 80, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Fermer"), b -> onClose())
            .bounds(x0() + LARGEUR - 84, yBas, 84, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title.copy().withStyle(ChatFormatting.BOLD), width / 2, 14, 0xFFFFFF);
        g.drawCenteredString(font, Component.literal("Passe la souris sur un kit pour voir son contenu").withStyle(ChatFormatting.GRAY), width / 2, 26, 0xFFFFFF);
        if (pages() > 1) g.drawString(font, (page + 1) + " / " + pages(), x0() + 70, height - 24, 0xAAAAAA);
    }

    /** Les lignes des kits sont dessinées sous les boutons. */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        if (kits.isEmpty()) { g.drawCenteredString(font, Component.literal("Aucun kit pour le moment."), width / 2, Y0 + 10, 0xAAAAAA); return; }
        int debut = page * parPage();
        for (int k = debut; k < Math.min(kits.size(), debut + parPage()); k++) {
            JsonObject kit = kits.get(k);
            int y = Y0 + (k - debut) * HAUT_LIGNE, x = x0();
            boolean acces = Outils.b(kit, "acces");
            long reste = kit.get("reste").getAsLong();
            g.fill(x, y, x + LARGEUR, y + HAUT_LIGNE - 2, acces && reste == 0 ? 0x5530A040 : 0x55000000);
            JsonElement premier = Outils.a(kit, "items").isEmpty() ? null : Outils.a(kit, "items").get(0);
            ItemStack icone = premier == null ? ItemStack.EMPTY : Outils.objet(Outils.s(premier.getAsJsonObject(), "give"));
            g.renderItem(icone, x + 6, y + 6);
            int couleur = !acces ? 0x777777 : reste == 0 ? 0x55FF55 : 0xCCCCCC;
            g.drawString(font, Outils.s(kit, "nom"), x + 28, y + 5, couleur);
            String sous = !acces ? "🔒 " + Outils.s(kit, "grades") : Outils.s(kit, "frequence");
            g.drawString(font, Component.literal(sous).withStyle(ChatFormatting.GRAY), x + 28, y + 16, 0xFFFFFF);
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
