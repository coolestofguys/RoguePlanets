package roguePlanets.first;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.listeners.SurveyPlanetListener;
import com.fs.starfarer.api.util.IntervalUtil;
import com.fs.starfarer.api.util.Misc;

/**
 * Drives "The First". Registered as a transient script and a transient survey listener in onGameLoad, separately from
 * the Afterlight's scripts. Checks the story about once a second; the Envoy's contact check runs every frame so a
 * fast fleet cannot slip past it.
 */
public class FirstStoryScript implements EveryFrameScript, SurveyPlanetListener {

    /** Days the player must spend outside the surveyed world's system, after the survey, before the Primacy Marker appears. */
    public static final float MARKER_AWAY_DAYS = 14f;
    /** Chance that fully surveying one of the mod's rare worlds starts the story (each survey rolls once). */
    public static final float START_CHANCE = 0.05f;
    /** Memory key: days spent away from that system so far. */
    static final String K_AWAY = "$tf_markerAwayDays";
    /** Days after the relay is opened before the Envoy comes, and before it asks again after "not now". */
    public static final float CHALLENGE_DELAY_DAYS = 7f;
    public static final float CHALLENGE_RETRY_DAYS = 15f;
    /** Days before a lost Envoy tries again to reach the player. */
    public static final float ENVOY_RETRY_DAYS = 3f;

    private final IntervalUtil tick = new IntervalUtil(1f, 1f);
    /** Campaign time since the last check, so the days away can be counted. */
    private transient float sinceCheck;

    @Override
    public void reportPlayerSurveyedPlanet(PlanetAPI planet) {
        try {
            if (planet == null || FirstStory.getStage() != FirstStory.S_NONE) return;
            if (!FirstStory.isRareType(planet)) return;
            StarSystemAPI sys = planet.getStarSystem();
            if (sys != null && sys.getStar() != null && "star_violet".equals(sys.getStar().getTypeId())) return;
            boolean starts = Math.random() < START_CHANCE;
            Global.getLogger(FirstStoryScript.class).info("The First: rolled for the survey of " + planet.getName()
                + (starts ? ": starts" : ": nothing this time"));
            if (!starts) return;
            FirstStory.mem().unset(K_AWAY);
            FirstStory.onRareWorldSurveyed(planet);
        } catch (Throwable t) {
            Global.getLogger(FirstStoryScript.class).warn("The First: survey check failed: " + t);
        }
    }

    @Override
    public void advance(float amount) {
        int stage = FirstStory.getStage();
        if (stage == FirstStory.S_NONE) return;
        if (stage >= FirstStory.S_CHALLENGE && stage <= FirstStory.S_FINAL) FirstEnvoy.tick();

        sinceCheck += amount;
        tick.advance(amount);
        if (!tick.intervalElapsed()) return;
        try {
            tickStage(stage);
        } catch (Throwable t) {
            Global.getLogger(FirstStoryScript.class).warn("The First: stage " + stage + " check failed: " + t);
        }
    }

    private static boolean inStarSystem(CampaignFleetAPI player) {
        return player != null && !player.isInHyperspace() && player.getContainingLocation() instanceof StarSystemAPI;
    }

    private void tickStage(int stage) {
        float days = Global.getSector().getClock().convertToDays(sinceCheck);
        sinceCheck = 0f;
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        if (player == null) return;

        switch (stage) {
            case FirstStory.S_PENDING: {
                PlanetAPI p = FirstStory.getFirstPlanet();
                if (!FirstStory.alive(p)) { // the world is gone (another mod removed it): wait for the next rare world
                    FirstStory.mem().unset(FirstStory.K_FIRST_PLANET);
                    FirstStory.mem().unset(K_AWAY);
                    FirstStory.setStage(FirstStory.S_NONE);
                    return;
                }
                // Only time spent outside that system counts, so it appears after the player has been gone a while
                if (player.getContainingLocation() == p.getContainingLocation()) return; // it appears while nobody is watching
                float away = FirstStory.mem().getFloat(K_AWAY) + days;
                FirstStory.mem().set(K_AWAY, away);
                if (away < MARKER_AWAY_DAYS && !FirstStory.mem().contains(FirstStory.K_SKIP)) return;
                FirstStory.mem().unset(K_AWAY);
                FirstStory.spawnMarker(p);
                FirstStory.setStage(FirstStory.S_MARKER);
                return;
            }
            case FirstStory.S_MARKER: {
                if (!FirstStory.alive(FirstStory.getMarker()) && FirstStory.alive(FirstStory.getFirstPlanet())) {
                    FirstStory.spawnMarker(FirstStory.getFirstPlanet());
                }
                return;
            }
            case FirstStory.S_RELAY: {
                if (!FirstStory.alive(FirstStory.getRelay())) FirstStory.placeRelay();
                return;
            }
            case FirstStory.S_CHALLENGE: {
                if (FirstEnvoy.isOut()) return;
                if (FirstStory.daysInStage() < CHALLENGE_DELAY_DAYS || !FirstEnvoy.retryReady(CHALLENGE_RETRY_DAYS)) return;
                if (!inStarSystem(player) || !FirstStory.isQuietMoment(2000f)) return;
                FirstEnvoy.spawnIntercept(FirstEnvoy.P_CHALLENGE);
                return;
            }
            case FirstStory.S_RACE:
                tickRace(player);
                return;
            case FirstStory.S_OTHER: {
                if (!FirstStory.alive(FirstStory.getOther())) {
                    FirstStory.mem().unset(FirstStory.K_OTHER);
                    FirstStory.placeUnknown();
                }
                return;
            }
            case FirstStory.S_FINAL: {
                if (FirstEnvoy.isOut() || !FirstEnvoy.retryReady(ENVOY_RETRY_DAYS)) return;
                if (!inStarSystem(player) || !FirstStory.isQuietMoment(2000f)) return;
                FirstEnvoy.spawnIntercept(FirstEnvoy.P_FINAL);
                return;
            }
            case FirstStory.S_DONE: {
                if (FirstIntel.get() != null && FirstStory.daysSinceDone() >= FirstIntel.daysKept()) FirstIntel.removeNow();
                return;
            }
            default:
        }
    }

    /** The race: the player wins by reaching orbit before the Envoy's arrival time; after that the Envoy is there. */
    private void tickRace(CampaignFleetAPI player) {
        PlanetAPI target = FirstStory.getRaceTarget();
        if (target == null) return;
        String result = FirstStory.getRaceResult();
        float elapsed = FirstStory.raceElapsed();
        float eta = FirstStory.raceEta();
        boolean here = player.getContainingLocation() == target.getContainingLocation();

        if (result.length() == 0 && FirstEnvoy.isRacing()) {
            // The Envoy is really flying there: whoever makes orbit first wins
            boolean inOrbit = here && Misc.getDistance(player, target) < target.getRadius() + 500f;
            if (FirstEnvoy.racerArrived(target)) {
                FirstStory.setRaceEta(elapsed);
                FirstStory.setRaceResult("lost", 0f);
                FirstEnvoy.parkAt(target);
                result = "lost";
            } else if (inOrbit) {
                FirstStory.setRaceResult("won", FirstEnvoy.racerDaysLeft(target));
                FirstEnvoy.clearRetry();
                result = "won";
            } else {
                FirstStory.setRaceEta(elapsed + FirstEnvoy.racerDaysLeft(target)); // for the intel's estimate
                return;
            }
        }

        if (result.length() == 0) {
            // Fallback for a race with no Envoy in the world (saves from before the Envoy flew for real)
            boolean inOrbit = here && Misc.getDistance(player, target) < target.getRadius() + 500f;
            if (inOrbit && elapsed < eta) {
                FirstStory.setRaceResult("won", eta - elapsed);
                FirstEnvoy.clearRetry();
                result = "won";
            } else if (elapsed >= eta) {
                FirstStory.setRaceResult("lost", 0f);
                result = "lost";
            } else {
                return;
            }
        }

        if ("won".equals(result) && FirstEnvoy.isRacing()) {
            // still on its way: it comes over once it reaches the player's system, or, if the player has moved on by
            // the time it makes orbit, it slips away and finds them later
            CampaignFleetAPI f = FirstEnvoy.getFleet();
            if (f.getContainingLocation() == player.getContainingLocation() && inStarSystem(player)) FirstEnvoy.comeToPlayer();
            else if (FirstEnvoy.racerArrived(target)) FirstEnvoy.remove(false);
            return;
        }
        if ("lost".equals(result) && FirstEnvoy.isOut()) {
            // it is parked in orbit; the margin is how late the player was
            if (here && FirstStory.raceMargin() <= 0f) FirstStory.setRaceResult("lost", Math.max(0.01f, elapsed - eta));
            return;
        }
        if (FirstEnvoy.isOut()) return;
        if ("won".equals(result)) {
            // it arrives just behind the player, and follows them if they slip away before it can hail
            if (!FirstEnvoy.retryReady(ENVOY_RETRY_DAYS) || !inStarSystem(player) || !FirstStory.isQuietMoment(2000f)) return;
            FirstEnvoy.spawnIntercept(FirstEnvoy.P_LEDGER);
        } else if (here) {
            // it got there first, and is parked in orbit when the player arrives; the margin is how late the player was
            FirstStory.setRaceResult("lost", elapsed - eta);
            FirstEnvoy.spawnWaiting(target, FirstEnvoy.P_LEDGER);
        }
    }

    @Override public boolean isDone() { return false; }
    @Override public boolean runWhilePaused() { return false; }

}
