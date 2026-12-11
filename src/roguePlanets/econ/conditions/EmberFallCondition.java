package roguePlanets.econ.conditions;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.econ.BaseMarketConditionPlugin;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

import roguePlanets.EmberFallScript;

/**
 * Ember Fall: a crust breach that keeps hurling wreckage and molten slag into orbit. A glowing debris field always
 * hangs beside the planet, and every 30-60 days a fresh one replaces it (EmberFallScript does the spawning). While the
 * player owns a colony here, the player's fleets get better salvage anywhere in this system. Nothing else.
 */
public class EmberFallCondition extends BaseMarketConditionPlugin {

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
        SynergyTooltip.title(tooltip, "Ember Fall", market);
        SynergyTooltip.description(tooltip, market,
            "A breach in the crust of $planet has never closed. It throws molten rock and wreckage high enough to reach orbit, where it cools into drifting debris.");

        SynergyTooltip.effect(tooltip, "A %s always hangs in orbit, replaced by a fresh one every %s",
            "salvageable debris field", "30 to 60 days");
        String bonus = "+" + Math.round(EmberFallScript.SALVAGE_BONUS * 100f) + "%";
        boolean playerColony = market != null && market.isPlayerOwned() && !market.isPlanetConditionMarketOnly();
        if (playerColony) {
            SynergyTooltip.effect(tooltip, "%s salvage for your fleets in this system", bonus);
        } else {
            SynergyTooltip.effect(tooltip, "%s salvage for your fleets in this system while you own a colony here", bonus);
        }

        // 11 Dec, author: no "debris field in orbit right now" line; there always is one
    }

    @Override
    protected void createTooltipAfterDescription(TooltipMakerAPI tooltip, boolean expanded) {
    }
}
