package roguePlanets;

import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.econ.MarketAPI;

/**
 * Shared ids and numbers for Diamond Rain and its shimmer (PhenomenaFxPlugin, placed by PhenomenaScript).
 */
public final class Phenomena {

    private Phenomena() {
    }

    public static final String DIAMOND_RAIN = "diamond_rain";

    /** Custom entity type of the invisible drawing entity (data/config/custom_entities.json). */
    public static final String FX_ENTITY = "rp_phenomena_fx";

    public static boolean has(SectorEntityToken planet, String conditionId) {
        if (planet == null) return false;
        MarketAPI m = planet.getMarket();
        return m != null && m.hasCondition(conditionId);
    }
}
