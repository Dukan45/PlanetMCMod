package fr.planetmc.mod.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Panneau de modération (staff) : joueurs en ligne à gauche, actions sur le joueur choisi à droite. */
public class ModerationScreen extends Screen {
    private final JsonObject d;
    private final List<JsonObject> joueurs = new ArrayList<>();
    private final List<String> raisons = new ArrayList<>();
    // gardés d'une ouverture à l'autre (le serveur renvoie l'écran après chaque action)
    private static String choisi = null, raison = null;
    private static int dureeBan = 1, page = 0;

    private static final String[] BAN_NOMS = { "1 heure", "1 jour", "7 jours", "30 jours", "Définitif" };
    private static final long[] BAN_MS = { 3600000L, 86400000L, 604800000L, 2592000000L, 0L };

    public ModerationScreen(JsonObject donnees) {
        super(Component.literal("🛡 Modération"));
        this.d = donnees;
        for (JsonElement e : Outils.a(d, "joueurs")) joueurs.add(e.getAsJsonObject());
        for (JsonElement e : Outils.a(d, "raisons")) raisons.add(e.getAsString());
        if (raisons.isEmpty()) raisons.add("Autre");
        if (raison == null || !raisons.contains(raison)) raison = raisons.get(0);
    }

    private static final int LISTE_L = 120, H = 20, Y0 = 36;

    private int xListe() { return Math.max(8, width / 2 - 200); }
    private int xActions() { return xListe() + LISTE_L + 12; }
    private int parPage() { return Math.max(1, (height - Y0 - 40) / (H + 2)); }

    private JsonObject cible() {
        for (JsonObject j : joueurs) if (Outils.s(j, "nom").equals(choisi)) return j;
        return null;
    }

    private void agir(String action, long duree) {
        Outils.demander("mod:" + choisi + ":" + action + ":" + duree + ":" + raison, null);
    }

    private Button bouton(int col, int ligne, String texte, ChatFormatting c, String aide, Button.OnPress action) {
        Button b = Button.builder(Component.literal(texte).withStyle(c), action)
            .bounds(xActions() + col * 134, Y0 + 52 + ligne * (H + 4), 130, H).build();
        if (aide != null) b.setTooltip(Tooltip.create(Component.literal(aide)));
        return addRenderableWidget(b);
    }

    @Override
    protected void init() {
        // liste des joueurs
        int pages = Math.max(1, (joueurs.size() + parPage() - 1) / parPage());
        page = Math.min(page, pages - 1);
        int debut = page * parPage();
        for (int k = debut; k < Math.min(joueurs.size(), debut + parPage()); k++) {
            JsonObject j = joueurs.get(k);
            String nom = Outils.s(j, "nom");
            ChatFormatting c = nom.equals(choisi) ? ChatFormatting.YELLOW : Outils.b(j, "staff") ? ChatFormatting.GOLD
                : !Outils.s(j, "prison").isEmpty() ? ChatFormatting.RED : !Outils.s(j, "muet").isEmpty() ? ChatFormatting.GRAY : ChatFormatting.WHITE;
            Button b = Button.builder(Component.literal((nom.equals(choisi) ? "▶ " : "") + nom).withStyle(c), btn -> { choisi = nom; rebuildWidgets(); })
                .bounds(xListe(), Y0 + (k - debut) * (H + 2), LISTE_L, H).build();
            addRenderableWidget(b);
        }
        if (pages > 1) {
            int y = height - 30;
            Button p = Button.builder(Component.literal("◀"), b -> { page--; rebuildWidgets(); }).bounds(xListe(), y, 28, 20).build();
            p.active = page > 0; addRenderableWidget(p);
            Button s = Button.builder(Component.literal("▶"), b -> { page++; rebuildWidgets(); }).bounds(xListe() + 32, y, 28, 20).build();
            s.active = page < pages - 1; addRenderableWidget(s);
        }

        // actions sur le joueur choisi
        JsonObject j = cible();
        if (j != null) {
            boolean soi = Outils.b(j, "soi"), protege = Outils.b(j, "protege"), sanctionnable = !soi && !protege;
            String muet = Outils.s(j, "muet"), prison = Outils.s(j, "prison");
            bouton(0, 0, "🎒 Inventaire", ChatFormatting.GOLD, "Clic droit sur un objet : le confisquer", b -> agir("inv", 0));
            bouton(1, 0, "🟣 Ender chest", ChatFormatting.LIGHT_PURPLE, null, b -> agir("ender", 0));
            bouton(0, 1, "➜ Aller à lui", ChatFormatting.AQUA, null, b -> { agir("tpvers", 0); onClose(); });
            bouton(1, 1, "⬅ L'amener à moi", ChatFormatting.AQUA, null, b -> { agir("tpici", 0); onClose(); });
            addRenderableWidget(CycleButton.<String>builder(Component::literal).withValues(raisons).withInitialValue(raison)
                .create(xActions(), Y0 + 52 + 2 * (H + 4), 264, H, Component.literal("Motif"), (b, v) -> raison = v));
            List<Button> sanctions = new ArrayList<>();
            sanctions.add(bouton(0, 3, "⚠ Avertir", ChatFormatting.YELLOW, "Message à l'écran avec le motif", b -> agir("avertir", 0)));
            sanctions.add(bouton(1, 3, "👢 Expulser", ChatFormatting.RED, null, b -> { agir("kick", 0); onClose(); }));
            if (!muet.isEmpty()) sanctions.add(bouton(0, 4, "🔊 Rendre la parole", ChatFormatting.GREEN, "Muet encore " + muet, b -> agir("parole", 0)));
            else {
                sanctions.add(bouton(0, 4, "🔇 Muet 10 min", ChatFormatting.YELLOW, null, b -> agir("muet", 600000)));
                sanctions.add(bouton(1, 4, "🔇 Muet 1 h", ChatFormatting.YELLOW, null, b -> agir("muet", 3600000)));
            }
            boolean prisonOk = Outils.b(d, "prisonDefinie");
            if (!prison.isEmpty()) sanctions.add(bouton(0, 5, "🔓 Libérer de prison", ChatFormatting.GREEN, "Encore " + prison, b -> agir("liberer", 0)));
            else {
                String aide = prisonOk ? null : "Définis d'abord la prison (bouton en bas)";
                Button p1 = bouton(0, 5, "⛓ Prison 15 min", ChatFormatting.GOLD, aide, b -> agir("prison", 900000));
                Button p2 = bouton(1, 5, "⛓ Prison 1 h", ChatFormatting.GOLD, aide, b -> agir("prison", 3600000));
                p1.active = p2.active = prisonOk;
                sanctions.add(p1); sanctions.add(p2);
            }
            addRenderableWidget(CycleButton.<Integer>builder(i -> Component.literal(BAN_NOMS[i])).withValues(0, 1, 2, 3, 4).withInitialValue(dureeBan)
                .create(xActions(), Y0 + 52 + 6 * (H + 4), 130, H, Component.literal("Durée"), (b, v) -> dureeBan = v));
            sanctions.add(bouton(1, 6, "⛔ Bannir", ChatFormatting.DARK_RED, "Bannir avec la durée et le motif choisis", b -> { agir("ban", BAN_MS[dureeBan]); onClose(); }));
            if (!sanctionnable) for (Button b : sanctions) {
                b.active = false;
                b.setTooltip(Tooltip.create(Component.literal(soi ? "C'est toi : pas de sanction possible" : "Membre du staff : seul un administrateur peut le sanctionner")));
            }
        }

        // bas de l'écran
        int y = height - 30;
        StringBuilder liste = new StringBuilder();
        for (JsonElement e : Outils.a(d, "sanctions")) liste.append(liste.length() > 0 ? "\n" : "").append(e.getAsString());
        StringBuilder sig = new StringBuilder();
        for (JsonElement e : Outils.a(d, "signalements")) {
            JsonObject x = e.getAsJsonObject();
            sig.append(sig.length() > 0 ? "\n" : "").append(Outils.s(x, "de")).append(" → ").append(Outils.s(x, "contre")).append(" : ").append(Outils.s(x, "motif"));
        }
        int nbSig = Outils.a(d, "signalements").size();
        Button sg = Button.builder(Component.literal("📣 Signalements : " + nbSig).withStyle(nbSig > 0 ? ChatFormatting.GOLD : ChatFormatting.GRAY), b -> Outils.demander("signalements_vider", null))
            .bounds(xActions(), y - 24, 194, 20).build();
        sg.setTooltip(Tooltip.create(Component.literal(nbSig > 0 ? sig + "\n\nClic : marquer comme traités" : "Aucun signalement")));
        sg.active = nbSig > 0;
        addRenderableWidget(sg);
        Button s = Button.builder(Component.literal("📋 Sanctions : " + Outils.a(d, "sanctions").size()), b -> { }).bounds(xActions(), y, 110, 20).build();
        s.setTooltip(Tooltip.create(Component.literal(liste.length() > 0 ? liste.toString() : "Aucune sanction temporaire en cours")));
        addRenderableWidget(s);
        Button prison = Button.builder(Component.literal("⛓ Prison ici"), b -> Outils.demander("prisonici", null)).bounds(xActions() + 114, y, 80, 20).build();
        prison.setTooltip(Tooltip.create(Component.literal("Définit la prison à l'endroit où tu te trouves")));
        addRenderableWidget(prison);
        addRenderableWidget(Button.builder(Component.literal("Fermer"), b -> onClose()).bounds(xActions() + 198, y, 66, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title.copy().withStyle(ChatFormatting.BOLD, ChatFormatting.RED), width / 2, 10, 0xFFFFFF);
        g.drawString(font, Component.literal(joueurs.size() + " joueur" + (joueurs.size() > 1 ? "s" : "") + " en ligne").withStyle(ChatFormatting.GRAY), xListe(), Y0 - 12, 0xFFFFFF);
        JsonObject j = cible();
        int x = xActions();
        if (j == null) {
            g.drawString(font, Component.literal("← Choisis un joueur").withStyle(ChatFormatting.GRAY), x, Y0 + 4, 0xFFFFFF);
            return;
        }
        g.drawString(font, Component.literal(Outils.s(j, "nom")).withStyle(ChatFormatting.BOLD, ChatFormatting.WHITE), x, Y0, 0xFFFFFF);
        String etat = (Outils.b(j, "staff") ? "🛡 Staff  " : "") + (Outils.s(j, "muet").isEmpty() ? "" : "🔇 " + Outils.s(j, "muet") + "  ")
            + (Outils.s(j, "prison").isEmpty() ? "" : "⛓ " + Outils.s(j, "prison"));
        g.drawString(font, Component.literal("Monde : " + Outils.s(j, "monde") + "   Position : " + Outils.s(j, "pos")).withStyle(ChatFormatting.GRAY), x, Y0 + 12, 0xFFFFFF);
        g.drawString(font, Component.literal("Vie : " + Outils.s(j, "vie") + "   " + etat).withStyle(ChatFormatting.GRAY), x, Y0 + 24, 0xFFFFFF);
        // dernières sanctions de ce joueur
        JsonObject hist = d.has("historique") ? d.getAsJsonObject("historique") : new JsonObject();
        if (hist.has(choisi)) {
            var h = hist.getAsJsonArray(choisi);
            int yh = Y0 + 52 + 7 * (H + 4) + 2;
            g.drawString(font, Component.literal("Historique (" + h.size() + ") :").withStyle(ChatFormatting.DARK_GRAY), x, yh, 0xFFFFFF);
            for (int k = Math.max(0, h.size() - 3); k < h.size(); k++) {
                JsonObject e = h.get(k).getAsJsonObject();
                java.time.LocalDate date = java.time.Instant.ofEpochMilli(e.get("t").getAsLong()).atZone(java.time.ZoneId.systemDefault()).toLocalDate();
                yh += 10;
                g.drawString(font, Component.literal(date.getDayOfMonth() + "/" + date.getMonthValue() + " " + Outils.s(e, "action") + " — " + Outils.s(e, "raison") + " (" + Outils.s(e, "par") + ")").withStyle(ChatFormatting.DARK_GRAY), x, yh, 0xFFFFFF);
            }
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
