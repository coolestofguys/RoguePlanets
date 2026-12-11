package roguePlanets.econ.conditions;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.IntervalUtil;
import com.fs.starfarer.api.util.Misc;

public class SupercooledCryoSinksCondition extends BaseMarketConditionPlugin {

    public static final float SENSOR_BONUS = 700f;
    public static final float HAZARD_PENALTY = 0.50f;
    public static final float STABILITY_PENALTY = -3f;
    public static final float GRACE_PERIOD_DAYS = 120f;

    public static final String GRACE_TIMER_KEY = "$cryosinks_days_active";

    private float getDaysActive() {
        if (market == null) return 0f;
        return market.getMemoryWithoutUpdate().getFloat(GRACE_TIMER_KEY);
    }

    private void addDaysActive(float days) {
        if (market == null) return;
        float current = getDaysActive();
        market.getMemoryWithoutUpdate().set(GRACE_TIMER_KEY, current + days);
    }

    private boolean isColonized() {
        return market != null && !market.isPlanetConditionMarketOnly() && market.getSize() > 0;
    }

    private boolean isInGracePeriod() {
        if (!isColonized()) return true;
        return getDaysActive() < GRACE_PERIOD_DAYS;
    }

    private boolean isHighStability() {
        if (!isColonized()) return false;
        // Requires stability strictly greater than 5 (i.e. 6 or higher)
        return market.getStabilityValue() > 5;
    }

    /** Re-checks the hazard and stability penalty once a day; the sensor bonus follows the player and is checked every frame. */
    private final IntervalUtil dailyCheck = new IntervalUtil(1f, 1f);

    /** The sensor bonus: only while stabilized, only on a colony the player owns, and only in that colony's system. */
    private void updateSensorBonus(String id) {
        CampaignFleetAPI playerFleet = Global.getSector() != null ? Global.getSector().getPlayerFleet() : null;
        if (playerFleet == null || market == null) return;

        boolean on = isColonized() && market.isPlayerOwned() && isHighStability()
            && playerFleet.getContainingLocation() == market.getContainingLocation();
        if (on) {
            playerFleet.getStats().getSensorRangeMod().modifyFlat(id, SENSOR_BONUS, "Supercooled Cryo-Sinks");
        } else {
            playerFleet.getStats().getSensorRangeMod().unmodifyFlat(id);
        }
    }

    private void removeSensorBonus(String id) {
        CampaignFleetAPI playerFleet = Global.getSector() != null ? Global.getSector().getPlayerFleet() : null;
        if (playerFleet != null) {
            playerFleet.getStats().getSensorRangeMod().unmodifyFlat(id);
        }
    }

    /** Hazard and stability penalty: only once the founding grace period is over and stability is 5 or lower. */
    private void updatePenalty(String id) {
        if (market == null) return;
        if (isColonized() && !isHighStability() && !isInGracePeriod()) {
            market.getHazard().modifyFlat(id, HAZARD_PENALTY, "Supercooled Cryo-Sinks (Catastrophic Flash Freeze)");
            market.getStability().modifyFlat(id, STABILITY_PENALTY, "Ruptured Cryogenic Wellheads");
        } else {
            market.getHazard().unmodify(id);
            market.getStability().unmodify(id);
        }
    }

    @Override
    public void apply(String id) {
        if (market == null) return;
        updatePenalty(id);
        updateSensorBonus(id);
    }

    @Override
    public void unapply(String id) {
        if (market == null) return;
        market.getHazard().unmodify(id);
        market.getStability().unmodify(id);
        removeSensorBonus(id);
    }

    @Override
    public void advance(float amount) {
        super.advance(amount);
        if (market == null || !isColonized()) return;

        String id = getModId();
        updateSensorBonus(id);

        if (Global.getSector() != null && Global.getSector().getClock() != null) {
            float days = Global.getSector().getClock().convertToDays(amount);
            if (days > 0 && getDaysActive() < GRACE_PERIOD_DAYS) {
                addDaysActive(days);
            }
            dailyCheck.advance(days);
            if (dailyCheck.intervalElapsed()) {
                updatePenalty(id);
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
        SynergyTooltip.title(tooltip, "Supercooled Cryo-Sinks", market);
        SynergyTooltip.description(tooltip, market,
            "Vast reservoirs of liquid nitrogen and ammonia lie under the crust of $planet. They make near-perfect heat sinks for sensor arrays that can see across the whole system, but only while the colony keeps the containment in order. If it slips, the reservoirs vent and freeze everything nearby.");

        boolean colonized = isColonized();
        boolean highStability = isHighStability();
        boolean grace = isInGracePeriod();

        SynergyTooltip.effect(tooltip, "%s sensor range for your fleets in this system while stability is above %s, on a colony you own (stacks with Domain-era sensor arrays)",
            "+" + (int) SENSOR_BONUS, "5");
        SynergyTooltip.effect(tooltip, "%s hazard rating and %s stability while stability is %s or lower: the cryo-vents rupture in flash freezes and the array goes offline",
            SynergyTooltip.pct(HAZARD_PENALTY), SynergyTooltip.signed(STABILITY_PENALTY), "5");

        if (!colonized) {
            SynergyTooltip.effect(tooltip, "A new colony gets a %s-day grace period before the containment checks begin.", "" + (int) GRACE_PERIOD_DAYS);
        } else if (highStability) {
            SynergyTooltip.text(tooltip, "Containment is holding.");
        } else if (grace) {
            int remainingDays = Math.max(0, Math.round(GRACE_PERIOD_DAYS - getDaysActive()));
            SynergyTooltip.effect(tooltip, "Founding grace period: %s days left. The sensor array stays offline until stability is above %s, but the vents can't rupture yet.",
                "" + remainingDays, "5");
        } else {
            SynergyTooltip.warning(tooltip, "Flash freeze: stability is 5 or lower, the cryo-vents have ruptured and the sensor array is offline.");
        }
    }

    @Override
    protected void createTooltipAfterDescription(TooltipMakerAPI tooltip, boolean expanded) {
    }
}