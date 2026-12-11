package roguePlanets.econ.conditions;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import java.util.Map;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.combat.MutableStat;
import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.IntervalUtil;
import com.fs.starfarer.api.util.Misc;

public class SmugglersHavenCondition extends BaseMarketConditionPlugin {

    public static final float TARIFF_MULT = 0.25f; // 75% reduction (player pays only 25% tariff)

    /** Re-checks once a day; the economy also re-applies the condition whenever the market refreshes. */
    private final IntervalUtil dailyCheck = new IntervalUtil(1f, 1f);

    private boolean isColonized() {
        return market != null && !market.isPlanetConditionMarketOnly() && market.getSize() > 0;
    }

    private boolean isCommerceActive() {
        if (!isColonized()) return false;
        Industry commerce = market.getIndustry(Industries.COMMERCE);
        return commerce != null && commerce.isFunctional();
    }

    private boolean isHeavyIndustryActive() {
        if (!isColonized()) return false;
        Industry hi = market.getIndustry(Industries.HEAVYINDUSTRY);
        if (hi != null && hi.isFunctional()) return true;
        Industry ow = market.getIndustry(Industries.ORBITALWORKS);
        return ow != null && ow.isFunctional();
    }

    public boolean isSynergyActive() {
        return isColonized() && isCommerceActive() && isHeavyIndustryActive();
    }

    private float calculatePenaltiesToNullify() {
        if (market == null) return 0f;
        float totalPenalty = 0f;

        // Inspect active flat stability modifiers for Commerce and Free Port penalties
        Map<String, MutableStat.StatMod> flatMods = market.getStability().getFlatMods();
        if (flatMods != null) {
            for (Map.Entry<String, MutableStat.StatMod> entry : flatMods.entrySet()) {
                String key = entry.getKey() != null ? entry.getKey().toLowerCase() : "";
                String desc = entry.getValue().getDesc() != null ? entry.getValue().getDesc().toLowerCase() : "";
                float val = entry.getValue().getValue();

                if (val < 0) {
                    if (key.contains("free_port") || desc.contains("free port") || key.contains("freeport")
                            || key.contains("commerce") || desc.contains("commerce")) {
                        totalPenalty += Math.abs(val);
                    }
                }
            }
        }

        // Fallback: If Free Port is active but hasn't applied a named flat mod yet, offset vanilla's 3-point penalty
        if (market.isFreePort() && totalPenalty == 0f) {
            totalPenalty = 3f;
        }

        return totalPenalty;
    }

    private void applyModifiers(String id) {
        if (market == null) return;

        if (isSynergyActive()) {
            // 75% Tariff reduction on the market (multiplies baseline 30% tariff down to 7.5%)
            market.getTariff().modifyMult(
                id,
                TARIFF_MULT,
                "Smugglers' Haven (75% Tariff Reduction)"
            );

            // Nullify Free Port & Commerce stability penalties by granting an exact offset
            float penaltyOffset = calculatePenaltiesToNullify();
            if (penaltyOffset > 0f) {
                market.getStability().modifyFlat(
                    id,
                    penaltyOffset,
                    "Smugglers' Haven (Black Market Order)"
                );
            } else {
                market.getStability().unmodifyFlat(id);
            }
        } else {
            market.getTariff().unmodifyMult(id);
            market.getStability().unmodifyFlat(id);
        }
    }

    @Override
    public void apply(String id) {
        if (market == null) return;
        applyModifiers(id);
    }

    @Override
    public void unapply(String id) {
        if (market == null) return;
        market.getTariff().unmodifyMult(id);
        market.getStability().unmodifyFlat(id);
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
        SynergyTooltip.title(tooltip, "Smugglers' Haven", market);
        SynergyTooltip.description(tooltip, market,
            "Under the dunes and canyons of $planet is a lawless market where outlaws, scavengers and rogue traders do their business. Given real industry and open commerce, it runs itself, and the cartels keep order better than any official could.");

        boolean col = isColonized();
        boolean on = col && isSynergyActive();
        SynergyTooltip.section(tooltip, "Black-Market Haven");
        SynergyTooltip.status(tooltip, "Smugglers' Hub", on);
        SynergyTooltip.effect(tooltip, "%s tariffs for you at this colony, down to %s",
            SynergyTooltip.pct(TARIFF_MULT - 1f), "7.5%");
        SynergyTooltip.effect(tooltip, "Stability penalties from Commerce and Free Port status are %s",
            "cancelled");
        if (on) {
            float nullified = calculatePenaltiesToNullify();
            if (nullified > 0) SynergyTooltip.effect(tooltip, "%s stability, cancelling those penalties", "+" + (int) nullified);
        }
        SynergyTooltip.prerequisites(tooltip, "Commerce", col && isCommerceActive(),
            "Heavy Industry or Orbital Works", col && isHeavyIndustryActive());
    }

    @Override
    protected void createTooltipAfterDescription(TooltipMakerAPI tooltip, boolean expanded) {
    }
}
