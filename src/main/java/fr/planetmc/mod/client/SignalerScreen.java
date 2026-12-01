package fr.planetmc.mod.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Signaler un joueur : choisir le joueur et le motif, envoyé à l'équipe (menu de modération). */
public class SignalerScreen extends Screen {
    private final List<String> joueurs = new ArrayList<>(), raisons = new ArrayList<>();
    private String choisi = null, raison;

    public SignalerScreen(JsonObject d) {
        super(Component.literal("📣 Signaler un joueur"));
        for (JsonElement e : Outils.a(d, "joueurs")) joueurs.add(e.getAsString());
        for (JsonElement e : Outils.a(d, "raisons")) raisons.add(e.getAsString());
        if (raisons.isEmpty()) raisons.add("Autre");
        raison = raisons.get(0);
    }

    @Override
    protected void init() {
        int L = 260, x = width / 2 - L / 2, y = 40;
        for (int k = 0; k < Math.min(joueurs.size(), 24); k++) {
            String n = joueurs.get(k);
            addRenderableWidget(Button.builder(Component.literal((n.equals(choisi) ? "▶ " : "") + n).withStyle(n.equals(choisi) ? ChatFormatting.YELLOW : ChatFormatting.WHITE),
                b -> { choisi = n; rebuildWidgets(); }).bounds(x + (k % 3) * 88, y + (k / 3) * 22, 84, 20).build());
        }
        int yb = y + ((Math.min(joueurs.size(), 24) + 2) / 3) * 22 + 10;
        addRenderableWidget(CycleButton.<String>builder(Component::literal).withValues(raisons).withInitialValue(raison)
            .create(x, yb, L, 20, Component.literal("Motif"), (b, v) -> raison = v));
        Button envoyer = Button.builder(Component.literal("Envoyer le signalement").withStyle(ChatFormatting.RED),
            b -> { onClose(); Outils.demander("signaler:" + choisi + ":" + raison, null); }).bounds(x, yb + 26, L / 2 - 2, 20).build();
        envoyer.active = choisi != null;
        addRenderableWidget(envoyer);
        addRenderableWidget(Button.builder(Component.literal("Annuler"), b -> onClose()).bounds(x + L / 2 + 2, yb + 26, L / 2 - 2, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title.copy().withStyle(ChatFormatting.BOLD), width / 2, 14, 0xFFFFFF);
        g.drawCenteredString(font, Component.literal(joueurs.isEmpty() ? "Personne d'autre n'est connecté." : "Choisis le joueur, puis le motif. Les abus de signalement sont sanctionnés.")
            .withStyle(ChatFormatting.GRAY), width / 2, 26, 0xFFFFFF);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
