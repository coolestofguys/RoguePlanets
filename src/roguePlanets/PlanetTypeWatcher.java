package roguePlanets;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.StarSystemAPI;

/**
 * Keeps the mod's planet descriptions honest when another mod changes a planet's type (TASC terraforming, for one).
 * The mod's worlds carry a custom description named after their type. If a world is no longer that type, its custom
 * description is dropped, so it shows the normal description of whatever it became. Checks every few days; does
 * nothing at all if no world has changed type. Nothing here is saved.
 */
public class PlanetTypeWatcher implements EveryFrameScript {

    private static final Set<String> MOD_TYPES = new HashSet<String>(Arrays.asList(
        "halite", "chthonian", "subbrown_dwarf", "snowball", "tar_world", "tempest_world", "sundered",
        "planetesimal", "hydrocarbon_giant"));
    private static final float CHECK_DAYS = 3f;

    private float daysLeft = 0f;

    public boolean isDone() { return false; }
    public boolean runWhilePaused() { return false; }

    public void advance(float amount) {
        if (Global.getSector() == null) return;
        daysLeft -= Global.getSector().getClock().convertToDays(amount);
        if (daysLeft > 0f) return;
        daysLeft = CHECK_DAYS;
        check();
    }

    public static void check() {
        try {
            for (StarSystemAPI system : Global.getSector().getStarSystems()) {
                for (PlanetAPI p : system.getPlanets()) {
                    String desc = p.getCustomDescriptionId();
                    if (desc == null || !MOD_TYPES.contains(desc) || desc.equals(p.getTypeId())) continue;
                    p.setCustomDescriptionId(null);
                    Global.getLogger(PlanetTypeWatcher.class).info("[" + p.getName() + "] is now type " + p.getTypeId()
                        + " (was " + desc + "), so its old description was removed.");
                }
            }
        } catch (Throwable t) {
            Global.getLogger(PlanetTypeWatcher.class).warn("Planet type check failed: " + t);
        }
    }
}
