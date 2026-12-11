package roguePlanets.econ.conditions;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.IntervalUtil;
import com.fs.starfarer.api.util.Misc;

/**
 * Synergy: Mining + Orbital Works. While both are working, the Orbital Works makes extra Heavy Armaments and
 * Heavy Machinery, at the price of lower stability and accessibility (the containment protocols for the volatiles).
 */
public class DegenerateVolatilesCondition extends BaseMarketConditionPlugin {

    public static final int ARMAMENTS_SUPPLY = 2;
    public static final int MACHINERY_SUPPLY = 2;
    public static final int STABILITY_PENALTY = 1;
    public static final float ACCESSIBILITY_PENALTY = 0.15f;

    /** Re-checks once a day; the economy also re-applies the condition whenever the market refreshes. */
    private final IntervalUtil dailyCheck = new IntervalUtil(1f, 1f);

    private boolean isColonized() {
        return SynergyTooltip.isColonized(market);
    }

    private boolean isMiningActive() {
        return SynergyTooltip.isFunctional(market, Industries.MINING);
    }

    private boolean isOrbitalWorksActive() {
        return SynergyTooltip.isFunctional(market, Industries.ORBITALWORKS);
    }

    public boolean isSynergyActive() {
        return isMiningActive() && isOrbitalWorksActive();
    }

    private void clearSupplyBonuses(String id) {
        Industry works = market.getIndustry(Industries.ORBITALWORKS);
        if (works != null) {
            works.getSupply(Commodities.HAND_WEAPONS).getQuantity().unmodify(id);
            works.getSupply(Commodities.HEAVY_MACHINERY).getQuantity().unmodify(id);
        }
    }

    private void applyModifiers(String id) {
        if (market == null) return;

        if (isSynergyActive()) {
            Industry works = market.getIndustry(Industries.ORBITALWORKS);
            // Commodities.HAND_WEAPONS is the internal ID for Heavy Armaments in Starsector
            works.getSupply(Commodities.HAND_WEAPONS).getQuantity().modifyFlat(id, ARMAMENTS_SUPPLY, "Degenerate Volatiles");
            works.getSupply(Commodities.HEAVY_MACHINERY).getQuantity().modifyFlat(id, MACHINERY_SUPPLY, "Degenerate Volatiles");
            market.getStability().modifyFlat(id, -STABILITY_PENALTY, "Degenerate Volatiles");
            market.getAccessibilityMod().modifyFlat(id, -ACCESSIBILITY_PENALTY, "Degenerate Volatiles");
        } else {
            clearSupplyBonuses(id);
            market.getStability().unmodify(id);
            market.getAccessibilityMod().unmodify(id);
        }
    }

    @Override
    public void apply(String id) {
        applyModifiers(id);
    }

    @Override
    public void unapply(String id) {
        if (market == null) return;
        clearSupplyBonuses(id);
        market.getStability().unmodify(id);
        market.getAccessibilityMod().unmodify(id);
    }

    @Override
    public void advance(float amount) {
        super.advance(amount);
        if (market == null) return;
        dailyCheck.advance(Global.getSector().getClock().convertToDays(amount));
        if (dailyCheck.intervalElapsed()) {
            applyModifiers(getModId());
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
        SynergyTooltip.title(tooltip, "Degenerate Volatiles", market);
        SynergyTooltip.description(tooltip, market,
            "Volatiles deep inside $planet have been crushed into an unusually reactive state. Fed to an orbital foundry, they make a powerful catalyst for heavy industry, but handling them safely takes strict containment rules that slow traffic and wear on the colony.");

        boolean col = isColonized();
        boolean on = col && isSynergyActive();
        SynergyTooltip.section(tooltip, "Degenerate Extraction");
        SynergyTooltip.status(tooltip, "Catalyst Feed", on);
        SynergyTooltip.effect(tooltip, "%s heavy armaments production (Orbital Works)", "+" + ARMAMENTS_SUPPLY);
        SynergyTooltip.effect(tooltip, "%s heavy machinery production (Orbital Works)", "+" + MACHINERY_SUPPLY);
        SynergyTooltip.effect(tooltip, "%s stability", "-" + STABILITY_PENALTY);
        SynergyTooltip.effect(tooltip, "%s accessibility", SynergyTooltip.pct(-ACCESSIBILITY_PENALTY));
        SynergyTooltip.prerequisites(tooltip, "Mining", col && isMiningActive(), "Orbital Works", col && isOrbitalWorksActive());
    }

    @Override
    protected void createTooltipAfterDescription(TooltipMakerAPI tooltip, boolean expanded) {
    }
}
