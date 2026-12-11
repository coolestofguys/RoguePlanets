package roguePlanets.econ.conditions;

import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.Global;
import java.util.ArrayList;
import java.util.List;

import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

public class GeographicallyEfficientZoningCondition extends BaseMarketConditionPlugin {

    @Override
    public void advance(float amount) {
        super.advance(amount);
        if (market == null || amount <= 0f) return;

        // Construction runs a second time each frame, so the progress bar itself moves twice as fast
        // and everything finishes in half the standard time (no early completion needed).
        List<Industry> industries = new ArrayList<Industry>(market.getIndustries());

        for (Industry ind : industries) {
            if (ind == null || ind.getSpec() == null) continue;

            // Never accelerate colony population / size growth
            String indId = ind.getId();
            if (Industries.POPULATION.equals(indId) || "population".equals(indId)) {
                continue;
            }

            try {
                if (ind.isBuilding() || ind.isUpgrading()) {
                    ind.advance(amount);
                }
            } catch (Throwable t) {
                // Ignore transient errors from modded industries mid-construction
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
        SynergyTooltip.title(tooltip, "Geographically Efficient Zoning", market);
        SynergyTooltip.description(tooltip, market,
            "$Planet is covered in broad, flat plains of solid bedrock, with few fault lines or sinkholes. Construction crews can build here quickly and with little trouble.");
        SynergyTooltip.effect(tooltip, "%s construction speed for industries and structures (builds and upgrades take half the time)", "+100%");
    }

    @Override
    protected void createTooltipAfterDescription(TooltipMakerAPI tooltip, boolean expanded) {
    }
}