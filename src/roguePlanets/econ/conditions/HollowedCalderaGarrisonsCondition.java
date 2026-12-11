package roguePlanets.econ.conditions;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.IntervalUtil;
import com.fs.starfarer.api.util.Misc;

public class HollowedCalderaGarrisonsCondition extends BaseMarketConditionPlugin {

    public static final float DEFENSE_MULT = 1.5f;
    public static final float DEFENSE_PENALTY_MULT = 0.5f;

    /** Re-checks once a day; the economy also re-applies the condition whenever the market refreshes. */
    private final IntervalUtil dailyCheck = new IntervalUtil(1f, 1f);

    private boolean isColonized() {
        return market != null && !market.isPlanetConditionMarketOnly() && market.getSize() > 0;
    }

    private boolean isMiningActive() {
        if (!isColonized()) return false;
        Industry mining = market.getIndustry(Industries.MINING);
        return mining != null && mining.isFunctional();
    }

    private boolean isMilitaryBaseActive() {
        if (!isColonized()) return false;
        Industry mb = market.getIndustry(Industries.MILITARYBASE);
        if (mb != null && mb.isFunctional()) return true;
        Industry hc = market.getIndustry(Industries.HIGHCOMMAND);
        return hc != null && hc.isFunctional();
    }

    public boolean isSynergyActive() {
        return isMiningActive() && isMilitaryBaseActive();
    }

    private void applyModifiers(String id) {
        if (market == null) return;

        if (isColonized()) {
            if (isSynergyActive()) {
                market.getStats().getDynamic().getMod(Stats.GROUND_DEFENSES_MOD).modifyMult(
                    id,
                    DEFENSE_MULT,
                    "Excavated Subterranean Bastions"
                );
            } else {
                market.getStats().getDynamic().getMod(Stats.GROUND_DEFENSES_MOD).modifyMult(
                    id,
                    DEFENSE_PENALTY_MULT,
                    "Unsecured Subterranean Infiltration Shafts"
                );
            }
        } else {
            market.getStats().getDynamic().getMod(Stats.GROUND_DEFENSES_MOD).unmodifyMult(id);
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
        market.getStats().getDynamic().getMod(Stats.GROUND_DEFENSES_MOD).unmodifyMult(id);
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
        SynergyTooltip.title(tooltip, "Hollowed Caldera Garrisons", market);
        SynergyTooltip.description(tooltip, market,
            "The crust of $planet is full of drained magma chambers and old lava tubes. Mined out and garrisoned, they make excellent bunkers. Left unguarded, they make an easy way in for attackers.");

        boolean colonized = isColonized();
        boolean active = isSynergyActive();
        SynergyTooltip.section(tooltip, "Subterranean Fortification");
        SynergyTooltip.status(tooltip, "Garrison Bastions", colonized && active, colonized && active ? "OPERATIONAL" : colonized ? "COMPROMISED" : "INACTIVE");
        SynergyTooltip.effect(tooltip, "%s ground defense strength while both are functional",
            SynergyTooltip.mult(DEFENSE_MULT));
        SynergyTooltip.effect(tooltip, "%s ground defense strength instead while either is missing or disrupted",
            SynergyTooltip.mult(DEFENSE_PENALTY_MULT));
        SynergyTooltip.prerequisites(tooltip, "Mining", colonized && isMiningActive(),
            "Military Base or High Command", colonized && isMilitaryBaseActive());
    }

    @Override
    protected void createTooltipAfterDescription(TooltipMakerAPI tooltip, boolean expanded) {
    }
}
