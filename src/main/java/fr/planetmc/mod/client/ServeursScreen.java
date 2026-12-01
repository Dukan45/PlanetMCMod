package fr.planetmc.mod.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Sélecteur de serveurs PlanetMC : liste des serveurs, joueurs en ligne, un clic pour y aller. */
public class ServeursScreen extends Screen {
    private final JsonObject d;

    public ServeursScreen(JsonObject d) {
        super(Component.literal("🌐 Serveurs PlanetMC"));
        this.d = d;
    }

    @Override
    protected void init() {
        int L = 260, x = width / 2 - L / 2, y = 40, actuel = Outils.i(d, "actuel"), total = 0;
        for (JsonElement e : Outils.a(d, "serveurs")) {
            JsonObject s = e.getAsJsonObject();
            boolean ici = Outils.i(s, "port") == actuel, enLigne = Outils.b(s, "enLigne"), transfert = Outils.b(s, "transfert");
            int j = Outils.i(s, "joueurs");
            total += j;
            String nom = (Outils.b(s, "lobby") ? "🏠 " : "") + Outils.s(s, "nom");
            String etat = ici ? "  (tu es ici)" : !enLigne ? "  — hors ligne" : "  — " + j + " joueur" + (j > 1 ? "s" : "");
            Button b = Button.builder(Component.literal(nom).withStyle(ici ? ChatFormatting.YELLOW : enLigne ? ChatFormatting.WHITE : ChatFormatting.DARK_GRAY)
                    .append(Component.literal(etat).withStyle(ChatFormatting.GRAY)),
                    btn -> { onClose(); Outils.demander("aller:" + Outils.i(s, "port"), null); })
                .bounds(x, y, L, 20).build();
            b.active = !ici && enLigne && transfert;
            String aide = Outils.s(s, "version").isEmpty() ? "" : "Minecraft " + Outils.s(s, "version");
            if (!transfert && !ici) aide += "\nPas de passage direct : connecte-toi avec son modpack (port " + Outils.i(s, "port") + ")";
            else if (!ici && enLigne) aide += "\nClic : y aller (il faut avoir son modpack)";
            b.setTooltip(Tooltip.create(Component.literal(aide.trim())));
            addRenderableWidget(b);
            y += 24;
        }
        if (Outils.a(d, "serveurs").isEmpty()) y += 20;
        addRenderableWidget(Button.builder(Component.literal("◀ Menu"), b -> Outils.demander("menu", "menu")).bounds(x, y + 6, L / 2 - 2, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Fermer"), b -> onClose()).bounds(x + L / 2 + 2, y + 6, L / 2 - 2, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title.copy().withStyle(ChatFormatting.BOLD), width / 2, 14, 0xFFFFFF);
        if (Outils.a(d, "serveurs").isEmpty())
            g.drawCenteredString(font, Component.literal("Liste pas encore reçue : réessaie dans une minute.").withStyle(ChatFormatting.GRAY), width / 2, 46, 0xFFFFFF);
        else g.drawCenteredString(font, Component.literal("Passe la souris sur un serveur pour plus d'infos").withStyle(ChatFormatting.GRAY), width / 2, 26, 0xFFFFFF);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
