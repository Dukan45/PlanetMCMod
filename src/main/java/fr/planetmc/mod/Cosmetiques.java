package fr.planetmc.mod;

import java.util.List;

/**
 * Liste des cosmétiques PlanetMC, dans le MÊME ORDRE que AURAS dans le panneau (recompenses.js).
 * Score d'un cosmétique = 10 + sa position dans cette liste (0 = rien).
 * Débloqué = le joueur a le tag « pmc_a_<id> » (posé par les box).
 * Chaque emplacement a son score : pmc_aura (auras, ailes, halo), pmc_cape, pmc_chapeau, pmc_familier, pmc_trainee.
 */
public final class Cosmetiques {
    public enum Forme {
        PARTICULES("aura"), AILES("aura"), HALO("aura"), CAPE("cape"), CHAPEAU("chapeau"), FAMILIER("familier"), TRAINEE("trainee");
        public final String emplacement;
        Forme(String e) { emplacement = e; }
    }

    /** Emplacements, dans l'ordre des onglets du menu. */
    public static final List<String> EMPLACEMENTS = List.of("aura", "cape", "chapeau", "familier", "trainee");

    public static String objectif(String emplacement) { return "pmc_" + emplacement; }

    public static String nomEmplacement(String e) {
        return switch (e) {
            case "aura" -> "Auras et ailes";
            case "cape" -> "Capes";
            case "chapeau" -> "Chapeaux";
            case "familier" -> "Familiers";
            default -> "Traînées";
        };
    }

    public record Cosmetique(String id, String nom, Forme forme) {
        public int score() { return 10 + LISTE.indexOf(this); }
        public String emplacement() { return forme.emplacement; }
    }

    private static Cosmetique c(String id, String nom, Forme f) { return new Cosmetique(id, nom, f); }
    private static Cosmetique p(String id, String nom) { return c(id, nom, Forme.PARTICULES); }
    private static Cosmetique a(String id, String nom) { return c(id, nom, Forme.AILES); }

    public static final List<Cosmetique> LISTE = List.of(
        p("coeurs", "Cœurs"), p("notes", "Notes de musique"), p("etoiles", "Étoiles"), p("neige", "Neige"),
        p("flammes", "Flammes"), p("ame", "Flammes d'âme"), p("enchant", "Runes magiques"), p("cerises", "Pétales de cerisier"),
        p("bulles", "Bulles"), p("dragon", "Souffle du dragon"), p("totem", "Aura dorée"),
        p("etincelles", "Étincelles"), p("feux", "Feux d'artifice"), p("portail", "Énergie de l'End"), p("nature", "Nature"),
        p("lucioles", "Lucioles"), p("miel", "Pluie de miel"), p("sculk", "Âmes du sculk"), p("spores", "Spores enchantées"),
        p("sortilege", "Sortilège"), p("larmes", "Larmes d'obsidienne"), p("cendres", "Cendres"), p("colere", "Nuage de colère"),
        a("ailes_ange", "Ailes d'ange"), a("ailes_demon", "Ailes de démon"), a("ailes_fee", "Ailes de fée"),
        a("ailes_ombre", "Ailes de l'ombre"), a("ailes_feu", "Ailes de feu"),
        c("halo", "Halo", Forme.HALO), p("anneau_feu", "Anneau de feu"),
        c("cape_planetmc", "Cape PlanetMC", Forme.CAPE), c("cape_galaxie", "Cape Galaxie", Forme.CAPE), c("cape_feu", "Cape de feu", Forme.CAPE),
        c("cape_glace", "Cape de glace", Forme.CAPE), c("cape_nature", "Cape Nature", Forme.CAPE), c("cape_royale", "Cape royale", Forme.CAPE),
        c("couronne", "Couronne", Forme.CHAPEAU), c("cornes", "Cornes de démon", Forme.CHAPEAU), c("oreilles_chat", "Oreilles de chat", Forme.CHAPEAU),
        c("haut_de_forme", "Haut-de-forme", Forme.CHAPEAU), c("chapeau_sorcier", "Chapeau de sorcier", Forme.CHAPEAU),
        c("fam_fee", "Fée lumineuse", Forme.FAMILIER), c("fam_fantome", "Petit fantôme", Forme.FAMILIER), c("fam_slime", "Mini slime", Forme.FAMILIER),
        c("fam_planete", "Mini-planète", Forme.FAMILIER), c("fam_dragon", "Bébé dragon", Forme.FAMILIER),
        c("tr_etoiles", "Traînée d'étoiles", Forme.TRAINEE), c("tr_flammes", "Traînée de flammes", Forme.TRAINEE), c("tr_petales", "Traînée de pétales", Forme.TRAINEE),
        c("tr_arcenciel", "Traînée arc-en-ciel", Forme.TRAINEE), c("tr_coeurs", "Traînée de cœurs", Forme.TRAINEE), c("tr_ames", "Traînée d'âmes", Forme.TRAINEE),
        c("tr_neige", "Traînée de neige", Forme.TRAINEE)
    );

    public static Cosmetique parScore(int score) {
        int i = score - 10;
        return i >= 0 && i < LISTE.size() ? LISTE.get(i) : null;
    }

    public static Cosmetique parId(String id) {
        for (Cosmetique c : LISTE) if (c.id().equals(id)) return c;
        return null;
    }

    /** Émotes : identifiant, texte affiché au-dessus de la tête. */
    public static final List<String[]> EMOTES = List.of(
        new String[] { "salut", "☺ Salut !" }, new String[] { "gg", "GG !" }, new String[] { "merci", "Merci !" },
        new String[] { "coeur", "❤ ❤ ❤" }, new String[] { "rire", "Haha !" }, new String[] { "question", "???" },
        new String[] { "wow", "Wow !" }, new String[] { "dodo", "Zzz…" }, new String[] { "bravo", "Bravo !" },
        new String[] { "triste", "☹ Oh non…" });

    public static String texteEmote(String id) {
        for (String[] e : EMOTES) if (e[0].equals(id)) return e[1];
        return null;
    }

    private Cosmetiques() {}
}
