package roguePlanets.heldbreath;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;

/**
 * Rides on the Path Throat-Closers fleet, every frame. 8 Dec, after play-testing: even with the base game's "ignore other
 * fleets" flags, the force ran from a stronger independent fleet in the system ("running from" on its tooltip) instead of
 * making for the gate. Whenever its AI decides to flee, this points it back where the story wants it: at the player when
 * HbFleets.enforcePath has it hunting, otherwise at the gate. It never flees the player either (it fights to the last).
 */
public class HbPathSteer implements EveryFrameScript {

    private final CampaignFleetAPI fleet;

    public HbPathSteer(CampaignFleetAPI fleet) {
        this.fleet = fleet;
    }

    public boolean isDone() {
        return !HbFleets.alive(fleet) || fleet.getMemoryWithoutUpdate().getBoolean("$hb_pathDone");
    }

    public boolean runWhilePaused() {
        return false;
    }

    public void advance(float amount) {
        if (isDone() || fleet.getBattle() != null || fleet.getAI() == null || !fleet.getAI().isFleeing()) return;
        SectorEntityToken gate = HbStory.getGate();
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        SectorEntityToken to = "hunt".equals(fleet.getMemoryWithoutUpdate().getString("$hb_pathMode")) ? player : gate;
        if (to == null || to.getContainingLocation() != fleet.getContainingLocation()) return;
        fleet.setMoveDestinationOverride(to.getLocation().x, to.getLocation().y);
    }
}
