package roguePlanets.econ.conditions;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MutableCommodityQuantity;
import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Conditions;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.IntervalUtil;
import com.fs.starfarer.api.util.Misc;

/**
 * Protoplanetary Disk: a young volcanic world still gathering itself out of a disk of dust and rubble.
 * The disk itself (rings, moonlets in the gaps and the hiding terrain) is placed in space when the sector is generated,
 * see RoguePlanetsModPlugin.generateProtoplanetaryDisks(). This condition carries the colony effects:
 *   - constant bombardment: +25% hazard,
 *   - shrouded in dust (author, 10 Dec; replaced the +1 ore and +1 transplutonic ore): in a battle where the colony's
 *     Orbital Station, Battle Station or Star Fortress fights, every ship on the other side has its ballistic and
 *     energy weapon range and its sight range cut (roguePlanets.DustShroudPlugin does that in combat).
 */
public class ProtoplanetaryDiskCondition extends BaseMarketConditionPlugin {

    public static final String CONDITION_ID = "protoplanetary_disk";
    public static final float HAZARD = 0.25f;
    /** Shrouded in dust: ballistic and energy weapon range of ships attacking the station. */
    public static final float ATTACKER_RANGE_MULT = 0.8f;
    /** Shrouded in dust: sight range of ships attacking the station. */
    public static final float ATTACKER_SIGHT_MULT = 0.5f;

    /** No longer used (it timed the old ore bonus), kept because saves store it. */
    private final IntervalUtil dailyCheck = new IntervalUtil(1f, 1f);

    /** True if the colony has an Orbital Station, Battle Station or Star Fortress (any tier). */
    public static boolean hasStation(MarketAPI market) {
        return SynergyTooltip.isColonized(market) && Misc.getStationIndustry(market) != null;
    }

    /** The old accretion bonus (+1 ore, +1 transplutonic ore): cleared from saves made before 10 Dec. */
    private void clearAccretion(String id) {
        Industry mining = market.getIndustry(Industries.MINING);
        if (mining == null) return;
        MutableCommodityQuantity ore = mining.getSupply(Commodities.ORE);
        MutableCommodityQuantity rare = mining.getSupply(Commodities.RARE_ORE);
        if (ore != null && ore.getQuantity() != null) ore.getQuantity().unmodify(id);
        if (rare != null && rare.getQuantity() != null) rare.getQuantity().unmodify(id);
    }

    @Override
    public void apply(String id) {
        if (market == null) return;
        market.getHazard().modifyFlat(id, HAZARD, "Protoplanetary Disk");
    }

    @Override
    public void unapply(String id) {
        if (market == null) return;
        market.getHazard().unmodify(id);
        clearAccretion(id);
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
        SynergyTooltip.title(tooltip, "Protoplanetary Disk", market);
        SynergyTooltip.description(tooltip, market,
            "$Planet is still being born. A broad disk of dust, ice and rubble circles it in bright rings, swept into dark lanes by newborn moonlets, and fresh material rains down onto its molten surface every day. "
            + "A station in orbit sits deep in the dust, where anyone attacking it can barely see it.");

        SynergyTooltip.effect(tooltip, "%s hazard rating", SynergyTooltip.pct(HAZARD));
        SynergyTooltip.text(tooltip, "The disk also hides fleets that stop or move slowly inside it, and slows ships crossing it.");
        SynergyTooltip.section(tooltip, "Dust Shroud");
        SynergyTooltip.status(tooltip, "Dust Shroud", market != null && hasStation(market));
        SynergyTooltip.effect(tooltip, "%s ballistic and energy weapon range for ships attacking the station",
            SynergyTooltip.pct(ATTACKER_RANGE_MULT - 1f));
        SynergyTooltip.effect(tooltip, "%s sight range for ships attacking the station",
            SynergyTooltip.pct(ATTACKER_SIGHT_MULT - 1f));
        SynergyTooltip.prerequisites(tooltip, "Orbital Station, Battle Station or Star Fortress", market != null && hasStation(market));
    }

    @Override
    protected void createTooltipAfterDescription(TooltipMakerAPI tooltip, boolean expanded) {
    }
}
