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
 *   - accretion: +1 ore and +1 transplutonic ore from a working Mining industry (where those deposits exist).
 */
public class ProtoplanetaryDiskCondition extends BaseMarketConditionPlugin {

    public static final String CONDITION_ID = "protoplanetary_disk";
    public static final float HAZARD = 0.25f;
    public static final float ACCRETION_BONUS = 1f;

    private final IntervalUtil dailyCheck = new IntervalUtil(1f, 1f);

    private static boolean hasAny(MarketAPI m, String... ids) {
        for (String id : ids) if (m.hasCondition(id)) return true;
        return false;
    }

    private boolean hasOre() {
        return hasAny(market, Conditions.ORE_SPARSE, Conditions.ORE_MODERATE, Conditions.ORE_ABUNDANT,
                Conditions.ORE_RICH, Conditions.ORE_ULTRARICH);
    }

    private boolean hasRareOre() {
        return hasAny(market, Conditions.RARE_ORE_SPARSE, Conditions.RARE_ORE_MODERATE, Conditions.RARE_ORE_ABUNDANT,
                Conditions.RARE_ORE_RICH, Conditions.RARE_ORE_ULTRARICH);
    }

    private void applyAccretion(String id) {
        Industry mining = market.getIndustry(Industries.MINING);
        if (mining == null) return;
        boolean working = mining.isFunctional();
        MutableCommodityQuantity ore = mining.getSupply(Commodities.ORE);
        MutableCommodityQuantity rare = mining.getSupply(Commodities.RARE_ORE);
        if (ore != null && ore.getQuantity() != null) {
            if (working && hasOre()) ore.getQuantity().modifyFlat(id, ACCRETION_BONUS, "Protoplanetary Disk");
            else ore.getQuantity().unmodify(id);
        }
        if (rare != null && rare.getQuantity() != null) {
            if (working && hasRareOre()) rare.getQuantity().modifyFlat(id, ACCRETION_BONUS, "Protoplanetary Disk");
            else rare.getQuantity().unmodify(id);
        }
    }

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
        if (SynergyTooltip.isColonized(market)) applyAccretion(id);
    }

    @Override
    public void unapply(String id) {
        if (market == null) return;
        market.getHazard().unmodify(id);
        clearAccretion(id);
    }

    @Override
    public void advance(float amount) {
        super.advance(amount);
        if (market == null || !SynergyTooltip.isColonized(market)) return;
        // catches a Mining industry built or disrupted since the last refresh
        dailyCheck.advance(Global.getSector().getClock().convertToDays(amount));
        if (dailyCheck.intervalElapsed()) applyAccretion(getModId());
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
        if (!Global.CODEX_TOOLTIP_MODE) tooltip.addTitle("Protoplanetary Disk");
        tooltip.addPara("This world is still being born. A broad disk of dust, ice and rubble circles it in bright rings, "
                + "swept into dark lanes by newborn moonlets, and fresh material rains down onto its molten surface every day.", 10f);

        SynergyTooltip.heading(tooltip, "Accretion");
        tooltip.addPara("Hazard rating: %s", 10f, Misc.getNegativeHighlightColor(), "+" + (int) Math.round(HAZARD * 100f) + "%");

        if (SynergyTooltip.isColonized(market)) {
            boolean mining = SynergyTooltip.isFunctional(market, Industries.MINING);
            SynergyTooltip.status(tooltip, "Accretion mining", mining, mining ? "ACTIVE" : "INACTIVE");
            if (mining) {
                if (hasOre()) tooltip.addPara("Mining ore production: %s", 5f, Misc.getPositiveHighlightColor(), "+1");
                if (hasRareOre()) tooltip.addPara("Mining transplutonic ore production: %s", 5f, Misc.getPositiveHighlightColor(), "+1");
            } else {
                SynergyTooltip.note(tooltip, "A working Mining industry gains +1 ore and +1 transplutonic ore from the material raining in.");
            }
        } else {
            SynergyTooltip.uncolonized(tooltip, "Accretion mining",
                    "A Mining colony here gains +1 ore and +1 transplutonic ore from the material raining in, where those deposits exist.");
        }
        SynergyTooltip.note(tooltip, "The disk around this world hides fleets that stop or move slowly inside it, and slows ships crossing it.");
    }

    @Override
    protected void createTooltipAfterDescription(TooltipMakerAPI tooltip, boolean expanded) {
    }
}
