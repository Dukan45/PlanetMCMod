package fr.planetmc.mod.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Quêtes du jour : barre de progression et bouton « Récupérer » (1 clé de vote chacune, bonus si les 3). */
public class QuetesScreen extends Screen {
    private final JsonObject d;
    private final List<JsonObject> quetes = new ArrayList<>();

    public QuetesScreen(JsonObject d) {
        super(Component.literal("📜 Quêtes du jour"));
        this.d = d;
        for (JsonElement e : Outils.a(d, "quetes")) quetes.add(e.getAsJsonObject());
    }

    private static final int L = 300;

    private int x0() { return width / 2 - L / 2; }

    @Override
    protected void init() {
        for (int k = 0; k < quetes.size(); k++) {
            JsonObject q = quetes.get(k);
            boolean fini = Outils.i(q, "fait") >= Outils.i(q, "but"), recu = Outils.b(q, "recu");
            int n = k;
            Button b = Button.builder(Component.literal(recu ? "✔ Reçu" : fini ? "Récupérer" : "En cours").withStyle(fini && !recu ? ChatFormatting.GREEN : ChatFormatting.GRAY),
                btn -> Outils.demander("quete:" + n, null)).bounds(x0() + L - 80, 48 + k * 40, 80, 20).build();
            b.active = fini && !recu;
            addRenderableWidget(b);
        }
        int y = 48 + quetes.size() * 40 + 24;
        addRenderableWidget(Button.builder(Component.literal("◀ Menu"), b -> Outils.demander("menu", "menu")).bounds(x0(), y, L / 2 - 2, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Fermer"), b -> onClose()).bounds(x0() + L / 2 + 2, y, L / 2 - 2, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title.copy().withStyle(ChatFormatting.BOLD), width / 2, 14, 0xFFFFFF);
        g.drawCenteredString(font, Component.literal("1 clé de vote par quête · les 3 = 1 clé cosmétique en bonus · nouvelles quêtes dans " + Outils.s(d, "reste"))
            .withStyle(ChatFormatting.GRAY), width / 2, 28, 0xFFFFFF);
        for (int k = 0; k < quetes.size(); k++) {
            JsonObject q = quetes.get(k);
            int x = x0(), y = 44 + k * 40, fait = Outils.i(q, "fait"), but = Math.max(1, Outils.i(q, "but"));
            g.fill(x - 4, y - 2, x + L + 4, y + 30, 0x55000000);
            g.drawString(font, Outils.s(q, "texte"), x, y + 2, fait >= but ? 0x55FF55 : 0xFFFFFF);
            int lg = L - 92;
            g.fill(x, y + 16, x + lg, y + 22, 0xFF333333);
            g.fill(x, y + 16, x + lg * Math.min(fait, but) / but, y + 22, fait >= but ? 0xFF55FF55 : 0xFF55AAFF);
            g.drawString(font, fait + " / " + but, x + lg + 4, y + 15, 0xAAAAAA);
        }
        if (Outils.b(d, "bonus")) g.drawCenteredString(font, Component.literal("🎉 Bonus du jour reçu !").withStyle(ChatFormatting.GOLD), width / 2, 48 + quetes.size() * 40 + 8, 0xFFFFFF);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
