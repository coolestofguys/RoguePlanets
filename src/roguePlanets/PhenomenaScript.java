package roguePlanets;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CustomCampaignEntityAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;

/**
 * Makes sure every Diamond Rain world in the player's current system has its invisible drawing entity
 * (PhenomenaFxPlugin), like the Tempest World's storm entity. Only the player's system is checked, once a second,
 * so worlds get their entity the first time the player visits; this also covers conditions scattered into an existing
 * save. The entity draws nothing if its world loses the condition.
 */
public class PhenomenaScript implements EveryFrameScript {

    private float timer = 0f;
    private LocationAPI lastChecked;

    public boolean isDone() { return false; }
    public boolean runWhilePaused() { return true; }

    public void advance(float amount) {
        if (Global.getSector() == null) return;
        CampaignFleetAPI pf = Global.getSector().getPlayerFleet();
        if (pf == null) return;
        LocationAPI loc = pf.getContainingLocation();
        timer -= amount;
        if (loc == lastChecked && timer > 0f) return;
        timer = 1f;
        lastChecked = loc;
        if (!(loc instanceof StarSystemAPI)) return;
        try {
            ensureEntities((StarSystemAPI) loc);
        } catch (Throwable t) {
            Global.getLogger(PhenomenaScript.class).warn("Phenomena visuals: " + t);
        }
    }

    private static void ensureEntities(StarSystemAPI system) {
        for (PlanetAPI planet : system.getPlanets()) {
            if (planet.isStar() || !Phenomena.has(planet, Phenomena.DIAMOND_RAIN)) continue;
            if (hasEntity(system, planet)) continue;
            SectorEntityToken fx = system.addCustomEntity(null, null, Phenomena.FX_ENTITY, Factions.NEUTRAL);
            fx.setCircularOrbit(planet, 0f, 0f, 1000f);
        }
    }

    private static boolean hasEntity(StarSystemAPI system, PlanetAPI planet) {
        for (CustomCampaignEntityAPI e : system.getCustomEntities()) {
            if (Phenomena.FX_ENTITY.equals(e.getCustomEntityType()) && e.getOrbitFocus() == planet) return true;
        }
        return false;
    }
}
