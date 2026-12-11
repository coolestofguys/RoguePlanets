package roguePlanets.econ.conditions;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketImmigrationModifier;
import com.fs.starfarer.api.impl.campaign.population.PopulationComposition;
import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.IntervalUtil;
import com.fs.starfarer.api.util.Misc;

public class ChronoSpatialDilationCondition extends BaseMarketConditionPlugin implements MarketImmigrationModifier {

    public static final float ACCESSIBILITY_BONUS = 0.50f;   // +50% Accessibility
    public static final float UPKEEP_MULT = 2.0f;           // 2x Structure Upkeep
    public static final float FLEET_QUALITY_PENALTY = -1.0f; // -100% Ship Quality (guarantees maximum D-mods)
    /** 11 Dec, author's buff: population growth per colony size (the game's Habitable gives about 1 per size). */
    public static final float GROWTH_PER_SIZE = 2f;

    /** Catches industries built since the last refresh; the economy also re-applies the condition on every market refresh. */
    private final IntervalUtil dailyCheck = new IntervalUtil(1f, 1f);

    @Override
    public void apply(String id) {
        if (market == null) return;

        market.addTransientImmigrationModifier(this);

        // +50% Accessibility bonus
        market.getAccessibilityMod().modifyFlat(id, ACCESSIBILITY_BONUS, "Chrono-Spatial Dilation");

        // -100% Ship Quality (patrols spawn with maximum D-mods)
        market.getStats().getDynamic().getMod(Stats.FLEET_QUALITY_MOD).modifyFlat(id, FLEET_QUALITY_PENALTY, "Chrono-Spatial Dilation");

        // 2x Industry and Structure Upkeep multiplier
        for (Industry ind : market.getIndustries()) {
            if (ind.getUpkeep() != null) {
                ind.getUpkeep().modifyMult(id, UPKEEP_MULT, "Chrono-Spatial Dilation");
            }
        }
    }

    @Override
    public void unapply(String id) {
        if (market == null) return;

        market.removeTransientImmigrationModifier(this);
        market.getAccessibilityMod().unmodify(id);
        market.getStats().getDynamic().getMod(Stats.FLEET_QUALITY_MOD).unmodify(id);

        for (Industry ind : market.getIndustries()) {
            if (ind.getUpkeep() != null) {
                ind.getUpkeep().unmodifyMult(id);
            }
        }
    }

    private float growth() {
        return GROWTH_PER_SIZE * Math.max(0, market.getSize());
    }

    /** Faster time on the surface: more generations, more growth. */
    @Override
    public void modifyIncoming(MarketAPI m, PopulationComposition incoming) {
        if (market == null || market.isPlanetConditionMarketOnly()) return;
        incoming.getWeight().modifyFlat(getModId(), growth(), "Chrono-Spatial Dilation");
    }

    @Override
    public void advance(float amount) {
        super.advance(amount);
        if (market == null) return;
        dailyCheck.advance(Global.getSector().getClock().convertToDays(amount));
        if (dailyCheck.intervalElapsed()) {
            // Disrupted structures recover twice as fast: each day also takes one extra day off the disruption
            for (Industry ind : market.getIndustries()) {
                if (ind.isDisrupted()) {
                    float left = ind.getDisruptedDays() - dailyCheck.getIntervalDuration();
                    ind.setDisrupted(Math.max(0f, left));
                }
            }

            String id = getModId();
            for (Industry ind : market.getIndustries()) {
                if (ind.getUpkeep() != null) {
                    ind.getUpkeep().modifyMult(id, UPKEEP_MULT, "Chrono-Spatial Dilation");
                }
            }
        }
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
        SynergyTooltip.title(tooltip, "Chrono-Spatial Dilation", market);
        SynergyTooltip.description(tooltip, market,
            "Time on $planet runs ahead of the rest of the system. The spaceport resets its clocks every shift, machinery wears out in months, and a ship docked for a week leaves with a season of wear on its hull. Children born here are grown before their cousins off-world have learned to read.");

        SynergyTooltip.effect(tooltip, "%s accessibility", SynergyTooltip.pct(ACCESSIBILITY_BONUS));
        SynergyTooltip.effect(tooltip, "%s upkeep for all industries and structures", SynergyTooltip.mult(UPKEEP_MULT));
        SynergyTooltip.effect(tooltip, "Disrupted industries and structures recover %s", "twice as fast");
        if (market != null && SynergyTooltip.isColonized(market)) {
            SynergyTooltip.effect(tooltip, "%s population growth (based on colony size)", "+" + Math.round(growth()));
        } else {
            SynergyTooltip.effect(tooltip, "%s population growth per colony size", "+" + Math.round(GROWTH_PER_SIZE));
        }
        SynergyTooltip.effect(tooltip, "%s ship quality", SynergyTooltip.pct(FLEET_QUALITY_PENALTY));
    }
}