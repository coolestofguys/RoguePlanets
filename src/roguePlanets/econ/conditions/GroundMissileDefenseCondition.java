package roguePlanets.econ.conditions;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * Ground-to-space missile defense. Heavy Batteries and a Waystation together make a launch-and-tracking network.
 * The effect itself is carried out in combat by {@link roguePlanets.GroundMissilePlugin}, which asks each colony in the
 * battle's system with this condition whether {@link #synergyActive()} is true. This class only holds the rules and the tooltip.
 */
public class GroundMissileDefenseCondition extends BaseMarketConditionPlugin {

    public static final int WAVE_SIZE = 500;
    public static final int WAVES = 1;
    public static final int WAVE_GAP_SECONDS = 10;
    public static final int MISSILES = WAVE_SIZE * WAVES;
    public static final int DELAY_SECONDS = 30;
    /** Each salvo is spread evenly over this many seconds. */
    public static final int SPREAD_SECONDS = 30;

    private boolean colonized() {
        return SynergyTooltip.isColonized(market);
    }

    public boolean hasBatteries() {
        return SynergyTooltip.isFunctional(market, Industries.HEAVYBATTERIES);
    }

    public boolean hasWaystation() {
        return SynergyTooltip.isFunctional(market, Industries.WAYSTATION);
    }

    public boolean synergyActive() {
        return colonized() && hasBatteries() && hasWaystation();
    }

    @Override
    public void apply(String id) {
    }

    @Override
    public void unapply(String id) {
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
        SynergyTooltip.title(tooltip, "Ground-to-Space Missile Defense", market);
        SynergyTooltip.description(tooltip, market,
            "The weak gravity of $planet means a missile leaves its silo most of the way to orbit already, and launch rails cut into the bedrock add the rest. Batteries here could hit anything in the system, if a Waystation overhead tells them where to aim.");

        boolean col = colonized();
        boolean bat = col && hasBatteries();
        boolean way = col && hasWaystation();
        SynergyTooltip.section(tooltip, "Planetary Missile Batteries");
        SynergyTooltip.status(tooltip, "Missile Batteries", bat && way);
        SynergyTooltip.effect(tooltip, "%s Pilum missiles launched at the enemy %s seconds into any battle you fight in this system",
            "" + MISSILES, "" + DELAY_SECONDS);
        SynergyTooltip.text(tooltip,
            "The missiles are launched from your side of the map at random enemy ships. Each colony with this synergy adds its own salvo. "
            + "If a hostile faction holds the synergy and fights in the battle, the salvo is launched at you instead.");
        SynergyTooltip.prerequisites(tooltip, "Heavy Batteries", bat, "Waystation", way);
    }

    @Override
    protected void createTooltipAfterDescription(TooltipMakerAPI tooltip, boolean expanded) {
    }
}
