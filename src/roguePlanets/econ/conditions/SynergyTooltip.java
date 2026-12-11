package roguePlanets.econ.conditions;

import java.awt.Color;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.Strings;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * Shared tooltip pieces, so every condition in the mod reads like the base game's own conditions
 * (BaseMarketConditionPlugin, BaseHazardCondition, ResourceDepositsCondition, FreeMarket):
 *
 *   Title                        in the planet's or faction's colour, left out on codex pages (the codex shows it)
 *   Description                  flavour text first, all of it
 *   "+25% hazard rating"         one effect per line, the number first and highlighted, then the stat in lower case
 *   "+1 ore production (Mining)" the industry an effect comes from goes in brackets, as the game does; for a synergy
 *                                both industries do ("(Mining and Waystation)")
 *   Synergy section              (author, 10 Dec: kept from the mod's own style) a section heading, a status line
 *                                ("Additive Reactor: OPERATIONAL" green / "INACTIVE" red), the synergy's effect lines,
 *                                then "Prerequisite Status:" with each industry marked OPERATIONAL (green) or REQUIRED (red)
 *   "Requires ... to have any effect"   in red for a requirement that isn't an industry (FreeMarket's wording)
 *   Plain sentences              for how a mechanic works, with its numbers highlighted
 *   "    - item"                 for lists (the game's bullet)
 *
 * Outside the synergy section: no headings, no "Label: VALUE" lines, no capitalised status words, and values always in
 * the highlight colour (the game doesn't colour them green or red); red is kept for warnings and requirements.
 */
public final class SynergyTooltip {

    private SynergyTooltip() {
    }

    public static final float PAD = 10f;
    public static final float BULLET_PAD = 3f;
    public static final String BULLET = BaseIntelPlugin.BULLET;
    /** The game's multiplication sign. */
    public static final String X = Strings.X;

    public static boolean isColonized(MarketAPI market) {
        return market != null && !market.isPlanetConditionMarketOnly() && market.getSize() > 0;
    }

    /** True if the colony has this industry and it is currently working (not disrupted). */
    public static boolean isFunctional(MarketAPI market, String industryId) {
        if (!isColonized(market)) return false;
        Industry industry = market.getIndustry(industryId);
        return industry != null && industry.isFunctional();
    }

    /** The title, as the game draws it. Left out on codex pages, which show the name themselves. */
    public static void title(TooltipMakerAPI tooltip, String name, MarketAPI market) {
        if (Global.CODEX_TOOLTIP_MODE) return;
        Color color = market != null ? market.getTextColorForFactionOrPlanet() : Misc.getTextColor();
        tooltip.addTitle(name, color);
    }

    /**
     * The world's name, as the game's own $marketName token gives it ("Gamma Guaya I"). Codex pages have no real
     * world behind them, so they read "this world".
     */
    public static String planetName(MarketAPI market) {
        if (Global.CODEX_TOOLTIP_MODE || market == null) return "this world";
        String name = market.getName();
        return name == null || name.isEmpty() ? "this world" : name;
    }

    /**
     * The flavour description. Like the game's own descriptions, it names the planet: $planet and $Planet (start of
     * a sentence) are replaced with the world's name.
     */
    public static void description(TooltipMakerAPI tooltip, MarketAPI market, String text) {
        String name = planetName(market);
        tooltip.addPara(text.replace("$Planet", Misc.ucFirst(name)).replace("$planet", name), PAD);
    }

    /** A paragraph of plain text. */
    public static void text(TooltipMakerAPI tooltip, String text) {
        tooltip.addPara(text, PAD);
    }

    /** An effect line or sentence with its numbers highlighted, e.g. effect(t, "%s hazard rating", "+25%"). */
    public static void effect(TooltipMakerAPI tooltip, String format, String... values) {
        tooltip.addPara(format, PAD, Misc.getHighlightColor(), values);
    }

    /** A list item under the line before it. */
    public static void bullet(TooltipMakerAPI tooltip, String format, String... values) {
        tooltip.addPara(BULLET + format, BULLET_PAD, Misc.getHighlightColor(), values);
    }

    /** A warning or unmet requirement, in red. */
    public static void warning(TooltipMakerAPI tooltip, String text) {
        tooltip.addPara(text, Misc.getNegativeHighlightColor(), PAD);
    }

    /**
     * The game's own requirement line ("Requires a spaceport to have any effect"), shown in red only while the
     * requirement isn't met. what reads like "functional Mining and a Waystation".
     */
    public static void requires(TooltipMakerAPI tooltip, boolean met, String what) {
        if (!met) warning(tooltip, "Requires " + what + " to have any effect");
    }

    /** As requires(), for a condition where only part of the effect needs the industries: "Tours require ...". */
    public static void requires(TooltipMakerAPI tooltip, boolean met, String subject, String what) {
        if (!met) warning(tooltip, subject + " " + what);
    }

    /** A synergy's section heading, in the middle like the game's own section headings. */
    public static void section(TooltipMakerAPI tooltip, String title) {
        tooltip.addSectionHeading(title, Alignment.MID, PAD);
    }

    /** The synergy's status line under its heading: "Additive Reactor: OPERATIONAL" (green) or "INACTIVE" (red). */
    public static void status(TooltipMakerAPI tooltip, String label, boolean active) {
        status(tooltip, label, active, active ? "OPERATIONAL" : "INACTIVE");
    }

    /** As status(), with a word of its own ("MELTDOWN", "EXHAUSTED"...). */
    public static void status(TooltipMakerAPI tooltip, String label, boolean good, String word) {
        tooltip.addPara(label + ": %s", PAD, good ? Misc.getPositiveHighlightColor() : Misc.getNegativeHighlightColor(), word);
    }

    /**
     * The synergy's prerequisite list: "Prerequisite Status:" then " - Refining: OPERATIONAL" in green or
     * " - Refining: REQUIRED" in red, one line each. Takes pairs of (String name, Boolean met).
     */
    public static void prerequisites(TooltipMakerAPI tooltip, Object... namesAndMet) {
        tooltip.addPara("Prerequisite Status:", PAD);
        for (int i = 0; i + 1 < namesAndMet.length; i += 2) {
            String name = String.valueOf(namesAndMet[i]);
            boolean met = Boolean.TRUE.equals(namesAndMet[i + 1]);
            tooltip.addPara(" - " + name + ": %s", BULLET_PAD,
                met ? Misc.getPositiveHighlightColor() : Misc.getNegativeHighlightColor(),
                met ? "OPERATIONAL" : "REQUIRED");
        }
    }

    /** "+5" or "-3": a signed whole number. */
    public static String signed(float value) {
        int v = Math.round(value);
        return (v > 0 ? "+" : "") + v;
    }

    /** "+25%" or "-50%" from a fraction (0.25, -0.5). */
    public static String pct(float fraction) {
        int v = Math.round(fraction * 100f);
        return (v > 0 ? "+" : "") + v + "%";
    }

    /** "×2" or "×0.5", the game's multiplier style. */
    public static String mult(float m) {
        String s = (m == (int) m) ? String.valueOf((int) m) : String.valueOf(m);
        return X + s;
    }
}
