package roguePlanets.econ.conditions;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * Synergy: Refining + Fuel Production on an airless world. While both work, the colony owner's fleets in the
 * system get +2 burn. If either is ever disrupted or shut down the reactor melts down: every industry on the planet is
 * disrupted for 180 days and the planet gains +100% hazard until they recover. The monitoring itself is done by
 * roguePlanets.AdditiveReactorScript; this class holds the hazard penalty and the tooltip.
 */
public class VolatileAdditiveReactorCondition extends BaseMarketConditionPlugin {

    public static final String KEY_MELTDOWN = "$additive_meltdown";
    public static final float BURN_BONUS = 2f;
    public static final float MELTDOWN_DAYS = 180f;
    public static final float MELTDOWN_HAZARD = 1.0f;

    private boolean meltdown() {
        return market != null && market.getMemoryWithoutUpdate().getBoolean(KEY_MELTDOWN);
    }

    private boolean refiningOk() {
        return SynergyTooltip.isFunctional(market, Industries.REFINING);
    }

    private boolean fuelOk() {
        return SynergyTooltip.isFunctional(market, Industries.FUELPROD);
    }

    @Override
    public void apply(String id) {
        if (market == null) return;
        if (meltdown()) {
            market.getHazard().modifyFlat(id, MELTDOWN_HAZARD, "Reactor meltdown");
        } else {
            market.getHazard().unmodifyFlat(id);
        }
    }

    @Override
    public void unapply(String id) {
        if (market != null) market.getHazard().unmodifyFlat(id);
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
        SynergyTooltip.title(tooltip, "Volatile Additive Reactor", market);
        SynergyTooltip.description(tooltip, market,
            "Veins of a pale crystal run through the crust of $planet. Lined with it, a reactor can dose refinery output with a fuel additive far too unstable to use anywhere else, and drives running on it burn noticeably hotter. The crystal only holds while it is watched around the clock. If that attention slips, the reactor fails, violently.");

        boolean colonized = SynergyTooltip.isColonized(market);
        boolean melting = colonized && meltdown();
        SynergyTooltip.section(tooltip, "Additive Reactor Status");
        if (melting) SynergyTooltip.status(tooltip, "Additive Reactor", false, "MELTDOWN IN PROGRESS");
        else SynergyTooltip.status(tooltip, "Additive Reactor", colonized && refiningOk() && fuelOk());
        if (melting) {
            SynergyTooltip.text(tooltip, "Every industry on the planet is disrupted until the reactor is brought back under control.");
            SynergyTooltip.effect(tooltip, "%s hazard rating", SynergyTooltip.pct(MELTDOWN_HAZARD));
        }
        SynergyTooltip.effect(tooltip, "%s burn level for fleets of this colony's faction in this system",
            SynergyTooltip.signed(BURN_BONUS));
        SynergyTooltip.text(tooltip, "Stacks with Nav Buoys, but not with another Volatile Additive Reactor in the same system.");
        SynergyTooltip.effect(tooltip, "If Refining or Fuel Production is ever disrupted or shut down, the reactor melts down: every industry on the planet is disrupted for %s days, with %s hazard rating while it lasts.",
            "" + (int) MELTDOWN_DAYS, SynergyTooltip.pct(MELTDOWN_HAZARD));
        SynergyTooltip.prerequisites(tooltip, "Refining", colonized && refiningOk(), "Fuel Production", colonized && fuelOk());
    }

    @Override
    protected void createTooltipAfterDescription(TooltipMakerAPI tooltip, boolean expanded) {
    }
}
