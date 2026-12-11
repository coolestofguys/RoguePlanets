package roguePlanets.econ.conditions;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.CommodityOnMarketAPI;
import com.fs.starfarer.api.campaign.econ.MonthlyReport;
import com.fs.starfarer.api.campaign.econ.MonthlyReport.FDNode;
import com.fs.starfarer.api.campaign.listeners.EconomyTickListener;
import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.impl.campaign.shared.SharedData;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * Synergy: Mining + Light Industry. While both are working, this colony's recreational drug exports sell at a
 * premium (high-purity product). The extra income is added to the colony's Drugs line of the monthly income
 * report on every economy tick, so no new commodity is needed.
 */
public class RadiolyticCatalystCondition extends BaseMarketConditionPlugin implements EconomyTickListener {

    /** Drug export income is multiplied by this while the synergy is active (3 = triple). */
    public static final float DRUG_EXPORT_MULT = 3f;

    private boolean isColonized() {
        return SynergyTooltip.isColonized(market);
    }

    private boolean isMiningActive() {
        return SynergyTooltip.isFunctional(market, Industries.MINING);
    }

    private boolean isLightIndustryActive() {
        return SynergyTooltip.isFunctional(market, Industries.LIGHTINDUSTRY);
    }

    public boolean isSynergyActive() {
        return isMiningActive() && isLightIndustryActive();
    }

    /** Current base monthly drug export income of this colony (before the bonus). */
    public int getBaseDrugExportIncome() {
        if (market == null) return 0;
        CommodityOnMarketAPI com = market.getCommodityData(Commodities.DRUGS);
        return com == null ? 0 : com.getExportIncome();
    }

    public float getBonusIncome() {
        return getBaseDrugExportIncome() * (DRUG_EXPORT_MULT - 1f);
    }

    @Override
    public void apply(String id) {
        if (!Global.getSector().getListenerManager().hasListener(this)) {
            Global.getSector().getListenerManager().addListener(this);
        }
    }

    @Override
    public void unapply(String id) {
        // the listener stays registered; it retires itself once the condition is gone from its market
    }

    /** True while this plugin is still the live condition on its market. */
    private boolean isLive() {
        return market != null && market.getCondition("radiolytic_catalyst") != null
            && market.getCondition("radiolytic_catalyst").getPlugin() == this;
    }

    @Override
    public void reportEconomyTick(int iterIndex) {
        if (!isLive()) {
            Global.getSector().getListenerManager().removeListener(this);
            return;
        }
        if (market == null || !market.isPlayerOwned() || !market.isInEconomy()) return;
        if (!isSynergyActive()) return;

        float bonus = getBonusIncome();
        if (bonus <= 0f) return;

        float f = 1f / Global.getSettings().getFloat("economyIterPerMonth");

        MonthlyReport report = SharedData.getData().getCurrentReport();
        FDNode marketsNode = report.getNode(MonthlyReport.OUTPOSTS);
        FDNode mNode = report.getNode(marketsNode, market.getId());
        FDNode exportNode = report.getNode(mNode, "exports");
        FDNode bonusNode = report.getNode(exportNode, "radiolytic_catalyst_bonus");
        bonusNode.name = "High-grade drugs (Radiolytic Catalyst)";
        bonusNode.custom = "radiolytic_catalyst_bonus";
        bonusNode.mapEntity = market.getPrimaryEntity();
        bonusNode.income += bonus * f;
    }

    @Override
    public void reportEconomyMonthEnd() {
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
        SynergyTooltip.title(tooltip, "Radiolytic Catalyst", market);
        SynergyTooltip.description(tooltip, market,
            "Radioactive minerals in the crust of $planet give off a steady, low level of radiation. Mined and piped into chemical vats, they act as a catalyst that turns cheap precursors into very pure, very potent drugs.");

        boolean col = isColonized();
        boolean on = col && isSynergyActive();
        SynergyTooltip.section(tooltip, "Catalytic Synthesis");
        SynergyTooltip.status(tooltip, "Catalytic Synthesis", on);
        int pct = Math.round((DRUG_EXPORT_MULT - 1f) * 100f);
        SynergyTooltip.effect(tooltip, "%s income from recreational drugs exports", "+" + pct + "%");
        if (on) {
            if (getBaseDrugExportIncome() > 0) {
                SynergyTooltip.effect(tooltip, "Currently %s per month.", "+" + Misc.getDGSCredits(getBonusIncome()));
            } else {
                SynergyTooltip.text(tooltip, "The colony has no drugs export income yet: drugs have to be produced and exported, which needs a Free Port.");
            }
        }
        SynergyTooltip.prerequisites(tooltip, "Mining", col && isMiningActive(), "Light Industry", col && isLightIndustryActive());
    }

    @Override
    protected void createTooltipAfterDescription(TooltipMakerAPI tooltip, boolean expanded) {
    }
}
