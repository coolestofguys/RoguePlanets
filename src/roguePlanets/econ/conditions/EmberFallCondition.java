package roguePlanets.econ.conditions;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorEntityToken;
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
        if (!Global.CODEX_TOOLTIP_MODE) tooltip.addTitle("Ember Fall");
        tooltip.addPara(
            "A breach in this world's crust has never closed. Its fissures heave molten rock and shattered bedrock high "
            + "enough to escape the planet's pull, and whatever once stood on the ground goes up with it. A field of "
            + "debris always hangs in orbit, and every month or two the breach throws up a fresh, still-glowing one in "
            + "its place.",
            10f);

        SynergyTooltip.heading(tooltip, "Ember Fall");
        tooltip.addPara("A %s is always in orbit, replaced by a fresh one every %s.", 10f, Misc.getHighlightColor(),
            "salvageable debris field", "30-60 days");

        boolean playerColony = market != null && market.isPlayerOwned() && !market.isPlanetConditionMarketOnly();
        if (playerColony) {
            SynergyTooltip.status(tooltip, "Salvage bonus", true, "ACTIVE");
            tooltip.addPara("Your fleets get %s salvage from anything in this system.", 5f,
                Misc.getPositiveHighlightColor(), "+" + Math.round(EmberFallScript.SALVAGE_BONUS * 100f) + "%");
        } else {
            tooltip.addPara("If you colonize it, your fleets get %s salvage from anything in this system.", 10f,
                Misc.getHighlightColor(), "+" + Math.round(EmberFallScript.SALVAGE_BONUS * 100f) + "%");
        }

        if (!Global.CODEX_TOOLTIP_MODE && market != null && market.getPrimaryEntity() != null) {
            SectorEntityToken field = EmberFallScript.currentField(market.getPrimaryEntity());
            if (field != null) {
                tooltip.addPara("A debris field is drifting in orbit right now.", Misc.getPositiveHighlightColor(), 5f);
            }
        }
    }

    @Override
    protected void createTooltipAfterDescription(TooltipMakerAPI tooltip, boolean expanded) {
    }
}
