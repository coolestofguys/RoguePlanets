package roguePlanets.econ.conditions;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.StatBonus;
import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * Eden worlds. The biosphere can carry exactly one industry, of the player's choice. The cap uses the game's own
 * industry limit, so the colony screen itself greys out a second industry: nothing is ever built and then removed.
 * Structures (spaceport, defenses, Patrol HQ and so on) are unaffected. Also -10% hazard.
 */
public class FragileBiosphereCondition extends BaseMarketConditionPlugin {

    public static final int MAX_INDUSTRIES = 1;

    /** Real seconds between re-checks of the cap (the colony's own limit changes as it grows). */
    private static final float CHECK_SECONDS = 0.25f;
    private transient float checkTimer = 0f;
    /** No longer used. Kept only because 1.0.x saves store it, and a save can't load if a stored field is missing. */
    @SuppressWarnings("unused")
    private float messageCooldown;

    /**
     * Sets the colony's industry limit to exactly MAX_INDUSTRIES. The limit is the sum of every flat bonus (Population
     * and Infrastructure, items and so on) times every multiplier, so this adds the one multiplier that brings that
     * total to exactly one, whatever the rest add up to.
     */
    private void capIndustries(String id) {
        if (market == null) return;
        StatBonus max = market.getStats().getDynamic().getMod(Stats.MAX_INDUSTRIES);
        max.unmodifyMult(id);
        float current = max.computeEffective(0f);
        if (current <= 0f) return; // not a colony yet
        max.modifyMult(id, MAX_INDUSTRIES / current, "Fragile Biosphere");
    }

    @Override
    public void apply(String id) {
        if (market == null) return;
        market.getHazard().modifyFlat(id, -0.10f, "Fragile Biosphere");
        capIndustries(id);
    }

    @Override
    public void unapply(String id) {
        if (market == null) return;
        market.getHazard().unmodify(id);
        market.getStats().getDynamic().getMod(Stats.MAX_INDUSTRIES).unmodifyMult(id);
    }

    @Override
    public void advance(float amount) {
        super.advance(amount);
        if (market == null) return;
        checkTimer -= amount;
        if (checkTimer > 0f) return;
        checkTimer = CHECK_SECONDS;
        capIndustries(getModId()); // keeps it at one as the colony grows
    }

    @Override
    public boolean hasCustomTooltip() {
        return true;
    }

    @Override
    public void createTooltip(TooltipMakerAPI tooltip, boolean expanded) {
        if (!Global.CODEX_TOOLTIP_MODE) {
            createTooltipBody(tooltip, expanded);
            return;
        }
        // Codex page: the codex shows the name itself, and there may be no real colony behind it
        MarketAPI real = market;
        try {
            if (market == null) market = CodexTooltip.placeholderMarket();
            createTooltipBody(tooltip, expanded);
        } catch (Throwable t) {
            CodexTooltip.fallback(tooltip);
        } finally {
            market = real;
        }
    }

    private void createTooltipBody(TooltipMakerAPI tooltip, boolean expanded) {
        if (!Global.CODEX_TOOLTIP_MODE) tooltip.addTitle("Fragile Biosphere");
        tooltip.addPara(
            "The world's hyper-delicate planetary ecosystem can bear only the lightest touch. Its custodians permit a single "
            + "industry on the surface, and nothing more.",
            10f
        );
        tooltip.addPara("%s hazard rating.", 10f, Misc.getPositiveHighlightColor(), "-10%");
        tooltip.addPara("Maximum industries: %s, whatever the colony's size. Structures are not affected.", 10f,
            Misc.getHighlightColor(), "" + MAX_INDUSTRIES);
    }

    @Override
    protected void createTooltipAfterDescription(TooltipMakerAPI tooltip, boolean expanded) {
    }
}
