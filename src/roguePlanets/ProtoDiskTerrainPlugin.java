package roguePlanets;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.impl.campaign.terrain.RingSystemTerrainPlugin;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * The dust disk around a Protoplanetary Disk world. Works like a vanilla ring system (fleets that stop or move slowly
 * inside it are much harder to detect), and on top of that drags on every fleet crossing it.
 */
public class ProtoDiskTerrainPlugin extends RingSystemTerrainPlugin {

    public static final String TERRAIN_ID = "rp_protodisk";
    /** Max burn multiplier while inside the disk. */
    public static final float BURN_MULT = 0.75f;

    @Override
    public void applyEffect(SectorEntityToken entity, float days) {
        super.applyEffect(entity, days);
        if (entity instanceof CampaignFleetAPI) {
            CampaignFleetAPI fleet = (CampaignFleetAPI) entity;
            fleet.getStats().addTemporaryModMult(0.1f, getModId() + "_burn",
                    "Inside a protoplanetary disk", BURN_MULT, fleet.getStats().getFleetwideMaxBurnMod());
        }
    }

    @Override
    public String getNameForTooltip() {
        return "Protoplanetary Disk";
    }

    @Override
    public void createTooltip(TooltipMakerAPI tooltip, boolean expanded) {
        super.createTooltip(tooltip, expanded);
        tooltip.addPara("Reduces the maximum burn level of fleets inside it by %s.", 10f,
                Misc.getNegativeHighlightColor(), "" + (int) Math.round((1f - BURN_MULT) * 100f) + "%");
    }
}
