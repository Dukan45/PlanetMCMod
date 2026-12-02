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

/** Amis sur tout le réseau : qui est en ligne et où, rejoindre, demandes, ajout, lien Discord. */
public class AmisScreen extends Screen {
    private final JsonObject d;
    private final List<JsonObject> amis = new ArrayList<>();
    private final List<String> demandes = new ArrayList<>();
    private static int page = 0;
    private EditBox pseudo;
    private int x0, parPage;
    private static final int L = 300, H = 20, Y0 = 36;

    public AmisScreen(JsonObject d) {
        super(Component.literal("👥 Amis"));
        this.d = d;
        for (JsonElement e : Outils.a(d, "amis")) amis.add(e.getAsJsonObject());
        amis.sort((a, b) -> Boolean.compare(Outils.b(b, "enLigne"), Outils.b(a, "enLigne")));
        for (JsonElement e : Outils.a(d, "demandes")) demandes.add(e.getAsString());
    }

    private List<Object> lignes() {
        List<Object> l = new ArrayList<>(demandes);
        l.addAll(amis);
        return l;
    }

    @Override
    protected void init() {
        x0 = width / 2 - L / 2;
        parPage = Math.max(3, (height - Y0 - 80) / (H + 2));
        List<Object> l = lignes();
        int pages = Math.max(1, (l.size() + parPage - 1) / parPage);
        page = Math.min(page, pages - 1);
        for (int k = 0; k < parPage && page * parPage + k < l.size(); k++) {
            Object o = l.get(page * parPage + k);
            int y = Y0 + k * (H + 2);
            if (o instanceof String dem) {
                addRenderableWidget(Button.builder(Component.literal("✔").withStyle(ChatFormatting.GREEN), b -> Outils.demander("amis_accepter:" + dem, "amis accepter " + dem))
                    .bounds(x0 + L - 44, y + 1, 20, 18).tooltip(Tooltip.create(Component.literal("Accepter"))).build());
                addRenderableWidget(Button.builder(Component.literal("✖").withStyle(ChatFormatting.RED), b -> Outils.demander("amis_refuser:" + dem, "amis refuser " + dem))
                    .bounds(x0 + L - 22, y + 1, 20, 18).tooltip(Tooltip.create(Component.literal("Refuser"))).build());
            } else {
                JsonObject a = (JsonObject) o;
                String n = Outils.s(a, "pseudo");
                if (Outils.b(a, "enLigne") && !Outils.b(a, "ici"))
                    addRenderableWidget(Button.builder(Component.literal("Rejoindre").withStyle(ChatFormatting.AQUA), b -> { onClose(); Outils.demander("amis_rejoindre:" + n, "amis rejoindre " + n); })
                        .bounds(x0 + L - 92, y + 1, 68, 18).tooltip(Tooltip.create(Component.literal("Aller sur " + Outils.s(a, "serveur")))).build());
                addRenderableWidget(Button.builder(Component.literal("✖").withStyle(ChatFormatting.DARK_GRAY), b -> Outils.demander("amis_retirer:" + n, "amis retirer " + n))
                    .bounds(x0 + L - 22, y + 1, 20, 18).tooltip(Tooltip.create(Component.literal("Retirer de mes amis"))).build());
            }
        }
        int yb = Y0 + parPage * (H + 2) + 4;
        if (pages > 1) {
            addRenderableWidget(Button.builder(Component.literal("◀"), b -> { page = Math.max(0, page - 1); rebuildWidgets(); }).bounds(x0, yb, 20, 16).build()).active = page > 0;
            addRenderableWidget(Button.builder(Component.literal("▶"), b -> { page++; rebuildWidgets(); }).bounds(x0 + 24, yb, 20, 16).build()).active = page < pages - 1;
        }
        yb += 20;
        String garde = pseudo == null ? "" : pseudo.getValue();
        pseudo = new EditBox(font, x0 + 1, yb + 1, 150, 18, Component.literal("Pseudo"));
        pseudo.setMaxLength(16);
        pseudo.setFilter(s -> s.matches("[A-Za-z0-9_]*"));
        pseudo.setHint(Component.literal("pseudo d'un joueur…").withStyle(ChatFormatting.DARK_GRAY));
        pseudo.setValue(garde);
        addRenderableWidget(pseudo);
        addRenderableWidget(Button.builder(Component.literal("＋ Ajouter").withStyle(ChatFormatting.GREEN), b -> {
            String v = pseudo.getValue().trim();
            if (!v.isEmpty()) { Outils.demander("amis_ajouter:" + v, "amis ajouter " + v); pseudo.setValue(""); }
        }).bounds(x0 + 156, yb, 70, 20).build());
        String discord = Outils.s(d, "discord");
        Button bd = Button.builder(Component.literal(discord.isEmpty() ? "💬 Lier Discord" : "💬 " + discord).withStyle(discord.isEmpty() ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY),
            b -> Outils.demander("discord_lier", "discord lier")).bounds(x0 + 230, yb, 70, 20).build();
        bd.setTooltip(Tooltip.create(Component.literal(discord.isEmpty()
            ? "Relie ton compte Discord : demandes d'amis et alertes par message privé de PlanetBot, commande /amis sur Discord"
            : "Discord relié : " + discord + "\nClique pour relier un autre compte")));
        addRenderableWidget(bd);
        yb += 24;
        addRenderableWidget(Button.builder(Component.literal("◀ Menu"), b -> Outils.demander("menu", "menu")).bounds(x0, yb, L / 2 - 2, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Fermer"), b -> onClose()).bounds(x0 + L / 2 + 2, yb, L / 2 - 2, 18).build());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) {
        g.fillGradient(0, 0, width, height, 0xF2050A1C, 0xF2160B33);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        long enLigne = amis.stream().filter(a -> Outils.b(a, "enLigne")).count();
        g.drawCenteredString(font, title.copy().withStyle(ChatFormatting.BOLD, ChatFormatting.GREEN)
            .append(Component.literal("  " + enLigne + "/" + amis.size() + " en ligne").withStyle(ChatFormatting.GRAY)), width / 2, 10, 0xFFFFFF);
        String code = Outils.s(d, "code");
        g.drawCenteredString(font, code.isEmpty() ? "§8Tes amis sont visibles sur tous les serveurs PlanetMC" : "§dSur Discord, tape : §6§l/lier code:" + code + " §7(10 min)", width / 2, 22, 0xFFFFFF);
        List<Object> l = lignes();
        if (l.isEmpty()) g.drawCenteredString(font, "§7Pas encore d'amis : ajoute un pseudo ci-dessous !", width / 2, Y0 + 20, 0xFFFFFF);
        for (int k = 0; k < parPage && page * parPage + k < l.size(); k++) {
            Object o = l.get(page * parPage + k);
            int y = Y0 + k * (H + 2);
            g.fill(x0, y, x0 + L, y + H, 0xA0121735);
            if (o instanceof String dem) {
                g.renderOutline(x0, y, L, H, 0xFFFFD54F);
                g.drawString(font, "§e✉ §f" + dem + " §7veut être ton ami", x0 + 6, y + 6, 0xFFFFFF, true);
            } else {
                JsonObject a = (JsonObject) o;
                boolean en = Outils.b(a, "enLigne");
                g.fill(x0 + 6, y + 7, x0 + 12, y + 13, en ? 0xFF55FF55 : 0xFF555555);
                g.drawString(font, (en ? "§f" : "§7") + Outils.s(a, "pseudo"), x0 + 18, y + 6, 0xFFFFFF, true);
                g.drawString(font, en ? (Outils.b(a, "ici") ? "§a• ici" : "§b• " + Outils.s(a, "serveur")) : "§8hors ligne", x0 + 120, y + 6, 0xFFFFFF, false);
            }
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
