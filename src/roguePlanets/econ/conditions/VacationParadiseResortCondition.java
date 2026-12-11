package roguePlanets.econ.conditions;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import java.awt.Color;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.IntervalUtil;
import com.fs.starfarer.api.util.Misc;

public class VacationParadiseResortCondition extends BaseMarketConditionPlugin {

    public static final float INCOME_PER_STABILITY = 0.05f; // +5% income per point above 5

    /** Re-checks the resort once a day; the economy also re-applies it whenever the market refreshes. */
    private final IntervalUtil dailyCheck = new IntervalUtil(1f, 1f);

    private boolean isColonized() {
        return SynergyTooltip.isColonized(market);
    }

    private boolean isFoodProductionActive() {
        if (!isColonized()) return false;
        return SynergyTooltip.isFunctional(market, Industries.FARMING)
            || SynergyTooltip.isFunctional(market, Industries.AQUACULTURE);
    }

    private boolean isCommerceActive() {
        if (!isColonized()) return false;
        return SynergyTooltip.isFunctional(market, Industries.COMMERCE);
    }

    public boolean isResortActive() {
        return isColonized() && isFoodProductionActive() && isCommerceActive();
    }

    private int getStabilityValue() {
        if (market == null) return 0;
        return Math.max(0, Math.min(10, Math.round(market.getStability().getModifiedValue())));
    }

    private int getStabilityDiff() {
        return getStabilityValue() - 5;
    }

    private String getRatingReviewText(int stability) {
        if (stability >= 10) return "10/10 - Galactic Five-Star Paradise";
        if (stability >= 8)  return stability + "/10 - Highly Recommended Getaway";
        if (stability >= 6)  return stability + "/10 - Favorable Tourist Destination";
        if (stability == 5)  return "5/10 - Average / Mixed Reviews";
        if (stability >= 3)  return stability + "/10 - Disappointing / Travel Warning";
        return stability + "/10 - Critical Hazard / Avoid At All Costs";
    }

    private Color getRatingColor(int stability) {
        if (stability >= 6) return Misc.getPositiveHighlightColor();
        if (stability == 5) return Misc.getHighlightColor();
        return Misc.getNegativeHighlightColor();
    }

    private void applyModifiers(String id) {
        if (market == null) return;

        if (isResortActive()) {
            // The trade-off for the income bonus: ground defenses are multiplied to 0 whatever the colony builds
            market.getStats().getDynamic().getMod(Stats.GROUND_DEFENSES_MOD).modifyMult(
                id,
                0f,
                "Vacation Paradise & Resort (Demilitarized Luxury Sanctuary)"
            );

            // Tourism revenue scales with stability, for the colony's whole income
            int diff = getStabilityDiff();
            if (diff != 0) {
                market.getIncomeMult().modifyMult(id, 1f + diff * INCOME_PER_STABILITY, "Resort Reviews");
            } else {
                market.getIncomeMult().unmodify(id);
            }
        } else {
            clearModifiers(id);
        }
    }

    private void clearModifiers(String id) {
        market.getStats().getDynamic().getMod(Stats.GROUND_DEFENSES_MOD).unmodifyMult(id);
        market.getIncomeMult().unmodify(id);
        // an older version also moved the hazard rating
        market.getHazard().unmodify(id);
    }

    @Override
    public void apply(String id) {
        if (market == null) return;
        applyModifiers(id);
    }

    @Override
    public void unapply(String id) {
        if (market == null) return;
        clearModifiers(id);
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
        SynergyTooltip.title(tooltip, "Vacation Paradise & Resort", market);
        SynergyTooltip.description(tooltip, market,
            "With its beaches, coastlines and spices, $planet could become a holiday destination for the wealthy of the whole sector. A resort world has no room for military installations, though, and tourists don't come back to a place with bad reviews.");

        boolean colonized = isColonized();
        boolean on = colonized && isResortActive();
        String per = "+" + Math.round(INCOME_PER_STABILITY * 100f) + "%";
        SynergyTooltip.section(tooltip, "Resort Review Board");
        SynergyTooltip.status(tooltip, "Resort Operations", on, on ? "OPEN" : "SUSPENDED");
        SynergyTooltip.effect(tooltip, "%s colony income for each point of stability above 5, and the same penalty for each point below", per);
        SynergyTooltip.effect(tooltip, "%s ground defense strength", SynergyTooltip.mult(0f));
        if (colonized) {
            int stability = getStabilityValue();
            int diff = getStabilityDiff();
            SynergyTooltip.effect(tooltip, "Sector resort review: %s", getRatingReviewText(stability));
            if (on) {
                SynergyTooltip.effect(tooltip, "%s colony income from tourism at the current stability",
                    (diff >= 0 ? "+" : "") + Math.round(diff * INCOME_PER_STABILITY * 100f) + "%");
            }
        }
        SynergyTooltip.prerequisites(tooltip, "Farming or Aquaculture", colonized && isFoodProductionActive(),
            "Commerce", colonized && isCommerceActive());
    }

    @Override
    protected void createTooltipAfterDescription(TooltipMakerAPI tooltip, boolean expanded) {
    }
}
