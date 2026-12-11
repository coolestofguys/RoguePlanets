package roguePlanets.econ.conditions;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketImmigrationModifier;
import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.impl.campaign.population.CoreImmigrationPluginImpl;
import com.fs.starfarer.api.impl.campaign.population.PopulationComposition;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * A diamond-bearing core, worked by a diamond-tooled industrial base. It adds nothing to any industry's output.
 * Synergy: when a working Mining industry AND a working Megaport are both present,
 * the colony gets the full effect of hazard pay (growth incentives) built in, at no cost. The hazard pay
 * toggle is held off, since the bonus is already applied.
 */
public class DiamondCoreCondition extends BaseMarketConditionPlugin implements MarketImmigrationModifier {

    private boolean colonized() {
        return SynergyTooltip.isColonized(market);
    }

    public boolean hasMining() {
        return SynergyTooltip.isFunctional(market, Industries.MINING);
    }

    public boolean hasMegaport() {
        return SynergyTooltip.isFunctional(market, Industries.MEGAPORT);
    }

    public boolean synergyActive() {
        return colonized() && hasMining() && hasMegaport();
    }

    /** Holds the hazard pay toggle off while the synergy is active, since its effect is already applied by modifyIncoming below. */
    private void update() {
        if (market == null) return;
        if (synergyActive()) {
            if (market.isImmigrationIncentivesOn()) market.setImmigrationIncentivesOn(Boolean.FALSE);
            if (market.getIncentiveCredits() > 0f) market.setIncentiveCredits(0f);
        }
    }

    /** Same growth points the game's hazard pay gives: it cancels the hazard penalty and adds a few points on top. */
    @Override
    public void modifyIncoming(MarketAPI m, PopulationComposition incoming) {
        if (m == null || incoming == null || m != market || !synergyActive()) return;
        if (m.getSize() >= Misc.getMaxMarketSize(m)) return;
        float points = CoreImmigrationPluginImpl.INCENTIVE_POINTS_EXTRA - CoreImmigrationPluginImpl.getImmigrationHazardPenalty(m);
        if (points > 0f) incoming.getWeight().modifyFlat("rp_diamond_core_growth", points, "Diamond Core");
    }

    @Override
    public void apply(String id) {
        if (market != null) market.addTransientImmigrationModifier(this);
        update();
    }

    @Override
    public void unapply(String id) {
        if (market == null) return;
        market.removeTransientImmigrationModifier(this);
    }

    @Override
    public void advance(float amount) {
        super.advance(amount);
        update();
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
        SynergyTooltip.title(tooltip, "Diamond Core", market);
        SynergyTooltip.description(tooltip, market,
            "Pressure has turned much of the interior of $planet into diamond. With Mining and a Megaport working together, the whole colony shares in the trade, and nobody here needs hazard pay to stay.");

        boolean col = colonized();
        boolean mine = col && hasMining();
        boolean port = col && hasMegaport();
        SynergyTooltip.section(tooltip, "Shared Diamond Hauls");
        SynergyTooltip.status(tooltip, "Shared Hauls", mine && port);
        SynergyTooltip.effect(tooltip, "Population growth as if %s were always in force, at no cost", "hazard pay");
        SynergyTooltip.text(tooltip, "The Hazard Pay toggle is held off while this is in effect, since the bonus is already applied.");
        SynergyTooltip.prerequisites(tooltip, "Mining", mine, "Megaport", port);
    }

    @Override
    protected void createTooltipAfterDescription(TooltipMakerAPI tooltip, boolean expanded) {
    }
}
