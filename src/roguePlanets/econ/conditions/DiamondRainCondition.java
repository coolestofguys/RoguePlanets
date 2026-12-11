package roguePlanets.econ.conditions;

import java.util.ArrayList;
import java.util.List;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.MarketConditionSpecAPI;
import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Conditions;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.impl.campaign.procgen.ConditionGenDataSpec;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * Diamond Rain (author, 10 Dec, reworked to follow the real science): deep in this ice giant, carbon is crushed into
 * diamond that sinks through the mantle and gives off heat as it falls (one proposed reason Neptune radiates more than
 * twice the energy it receives). So:
 *  - Inner warmth: counters the effects of Cold and Very Cold. In the base game their only effect is hazard, so
 *    Diamond Rain takes that hazard back off (11 Dec, after play-testing: suppressCondition never worked from a
 *    condition, because Cold and Very Cold apply first and unapply() cleared the suppression every recalculation).
 *    Skipped for a cold condition that something else already suppresses (a Fusion Lamp), so it never counts twice.
 *  - Synergy, Mining + Waystation: Mining's deep-atmosphere platforms carry the seismic probes and the Waystation
 *    houses the researchers, for +5% accessibility and +5% income per colony size.
 *    (11 Dec, author: the flat +10% accessibility was removed, and the income added to the synergy.)
 * The faint glitter on the cloud tops (PhenomenaFxPlugin) is kept as artistic licence.
 * The old +1 transplutonic ore was dropped; unapply() still clears its modifier from saves made before.
 */
public class DiamondRainCondition extends BaseMarketConditionPlugin {

    /** Mining + Waystation synergy: accessibility per colony size. */
    public static final float RESEARCH_ACCESS_PER_SIZE = 0.05f;
    /** Mining + Waystation synergy: income per colony size, in percent. */
    public static final float RESEARCH_INCOME_PERCENT_PER_SIZE = 5f;
    /** Conditions the inner heat counters. */
    public static final String[] COUNTERED = { Conditions.COLD, Conditions.VERY_COLD };

    private transient float refresh = 0f;

    public boolean isSynergyActive() {
        return SynergyTooltip.isFunctional(market, Industries.MINING)
            && SynergyTooltip.isFunctional(market, Industries.WAYSTATION);
    }

    private float researchAccess() {
        return RESEARCH_ACCESS_PER_SIZE * Math.max(0, market.getSize());
    }

    private float researchIncomePercent() {
        return RESEARCH_INCOME_PERCENT_PER_SIZE * Math.max(0, market.getSize());
    }

    private void applySynergy(String id) {
        if (SynergyTooltip.isColonized(market) && isSynergyActive()) {
            market.getAccessibilityMod().modifyFlat(id + "_tours", researchAccess(), "Diamond rain research (Mining and Waystation)");
            market.getIncomeMult().modifyPercent(id + "_tours", researchIncomePercent(), "Diamond rain research (Mining and Waystation)");
        } else {
            market.getAccessibilityMod().unmodifyFlat(id + "_tours");
            market.getIncomeMult().unmodifyPercent(id + "_tours");
        }
    }

    /** The hazard of a countered condition this world has (0 if it hasn't, or something else already cancels it). */
    private float counteredHazard(String cid) {
        if (market == null || !market.hasCondition(cid)) return 0f;
        if (market.getSuppressedConditions() != null && market.getSuppressedConditions().contains(cid)) return 0f;
        // the same place the game's BaseHazardCondition reads it from (condition_gen_data.csv)
        Object spec = Global.getSettings().getSpec(ConditionGenDataSpec.class, cid, true);
        return spec instanceof ConditionGenDataSpec ? Math.max(0f, ((ConditionGenDataSpec) spec).getHazard()) : 0f;
    }

    private float totalCounteredHazard() {
        float h = 0f;
        for (String cid : COUNTERED) h += counteredHazard(cid);
        return h;
    }

    @Override
    public void apply(String id) {
        if (market == null) return;
        float h = totalCounteredHazard();
        if (h > 0f) market.getHazard().modifyFlat(id + "_warmth", -h, "Diamond rain (inner warmth)");
        else market.getHazard().unmodifyFlat(id + "_warmth");
        applySynergy(id);
    }

    @Override
    public void unapply(String id) {
        if (market == null) return;
        // the first version suppressed Cold/Very Cold; this clears that from older saves
        for (String cid : COUNTERED) market.unsuppressCondition(cid);
        market.getHazard().unmodifyFlat(id + "_warmth");
        market.getAccessibilityMod().unmodifyFlat(id);
        market.getAccessibilityMod().unmodifyFlat(id + "_tours");
        market.getIncomeMult().unmodifyPercent(id + "_tours");
        // the transplutonic ore of the first version (9 Dec): clear it from saves that had it
        Industry mining = market.getIndustry(Industries.MINING);
        if (mining != null) mining.getSupply(Commodities.RARE_ORE).getQuantity().unmodifyFlat(id);
    }

    @Override
    public void advance(float amount) {
        super.advance(amount);
        if (market == null || !SynergyTooltip.isColonized(market) || Global.getSector() == null) return;
        // catches a Mining industry or Waystation built or disrupted since the last refresh
        refresh -= Global.getSector().getClock().convertToDays(amount);
        if (refresh <= 0f) {
            refresh = 1f;
            applySynergy(getModId());
        }
    }

    /** "Cold" or "Cold and Very Cold": the countered conditions this world has, or all of them if it has none. */
    private String counteredNames() {
        List<String> present = new ArrayList<String>();
        List<String> all = new ArrayList<String>();
        for (String cid : COUNTERED) {
            MarketConditionSpecAPI spec = Global.getSettings().getMarketConditionSpec(cid);
            String name = spec != null ? spec.getName() : cid;
            all.add(name);
            if (market != null && market.hasCondition(cid)) present.add(name);
        }
        return Misc.getAndJoined(present.isEmpty() ? all : present);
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
        SynergyTooltip.title(tooltip, "Diamond Rain", market);
        SynergyTooltip.description(tooltip, market,
            "Deep inside $planet, crushing pressure turns carbon into diamond, and the stones sink for thousands of kilometres through the mantle, giving off heat as they fall. "
            + "The giant is warmer than it should be, and its clouds glitter faintly. Researchers come from across the sector to study it, "
            + "and a colony with deep-atmosphere platforms to carry their probes and a Waystation to house them can host them properly.");

        float h = totalCounteredHazard();
        if (h > 0f) {
            SynergyTooltip.effect(tooltip, "%s hazard rating (counters " + counteredNames() + ")", "-" + Math.round(h * 100f) + "%");
        } else {
            tooltip.addPara("Counters the effects of " + counteredNames() + ".", SynergyTooltip.PAD);
        }
        boolean colonized = market != null && SynergyTooltip.isColonized(market);
        SynergyTooltip.section(tooltip, "Research Platform");
        SynergyTooltip.status(tooltip, "Research Platform", colonized && isSynergyActive());
        if (colonized) {
            SynergyTooltip.effect(tooltip, "%s accessibility from research traffic (based on colony size)",
                SynergyTooltip.pct(researchAccess()));
            SynergyTooltip.effect(tooltip, "%s income from research traffic (based on colony size)",
                "+" + Math.round(researchIncomePercent()) + "%");
        } else {
            SynergyTooltip.effect(tooltip, "%s accessibility per colony size from research traffic",
                SynergyTooltip.pct(RESEARCH_ACCESS_PER_SIZE));
            SynergyTooltip.effect(tooltip, "%s income per colony size from research traffic",
                "+" + Math.round(RESEARCH_INCOME_PERCENT_PER_SIZE) + "%");
        }
        SynergyTooltip.prerequisites(tooltip,
            "Mining", colonized && SynergyTooltip.isFunctional(market, Industries.MINING),
            "Waystation", colonized && SynergyTooltip.isFunctional(market, Industries.WAYSTATION));
    }

    @Override
    protected void createTooltipAfterDescription(TooltipMakerAPI tooltip, boolean expanded) {
    }
}
