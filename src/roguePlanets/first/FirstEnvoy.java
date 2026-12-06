package roguePlanets.first;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignEventListener.FleetDespawnReason;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FleetAssignment;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import com.fs.starfarer.api.util.Misc;

/**
 * The Pathfinder Envoy: one old survey cruiser and two drone tenders. It never fights. It comes to the player three
 * times (the challenge, the Ledger, the answer), always with a single purpose, and leaves when the talk is over.
 */
public class FirstEnvoy {

    /** The Envoy's burn level, always; and how many days it gives the player for leaving orbit and so on (only used if
     *  the Envoy itself is somehow missing during the race). */
    public static final float ENVOY_BURN = 19f;
    public static final float ENVOY_HEAD_START_DAYS = 3f;

    public static final String P_CHALLENGE = "challenge";
    public static final String P_LEDGER = "ledger";
    public static final String P_FINAL = "final";

    static final String K_FLEET = "$tf_envoyFleet";
    static final String K_PURPOSE = "$tf_envoyPurpose";
    static final String K_SPAWN_STAMP = "$tf_envoySpawnStamp";
    static final String K_RETRY_STAMP = "$tf_envoyRetryStamp";
    static final String K_WAITING = "$tf_envoyWaiting";   // parked at a world: it does not give up when the player leaves
    static final String K_TALKING = "$tf_envoyTalking";
    static final String K_RACING = "$tf_envoyRacing";     // flying to the race world for real
    static final String K_IDLE = "$tf_envoyIdle";         // turned down: keeping its distance until it asks again
    static final String K_ESCORT = "$tf_envoyEscort";     // after the Ledger: waits in orbit over the oldest entry's world

    private static final float CONTACT_RANGE = 200f;      // like the Visitors: close, but outside the game's own encounter range
    private static final float WAITING_CONTACT_RANGE = 350f;
    private static final float GIVE_UP_DAYS = 12f;

    private static MemoryAPI mem() { return FirstStory.mem(); }

    public static CampaignFleetAPI getFleet() { return (CampaignFleetAPI) mem().get(K_FLEET); }

    public static String getPurpose() {
        String s = mem().getString(K_PURPOSE);
        return s == null ? "" : s;
    }

    public static boolean isOut() { return getFleet() != null; }

    public static boolean retryReady(float days) {
        if (mem().contains(FirstStory.K_SKIP)) return true;
        if (!mem().contains(K_RETRY_STAMP)) return true;
        return Global.getSector().getClock().getElapsedDaysSince(mem().getLong(K_RETRY_STAMP)) >= days;
    }

    /** The next meeting may happen straight away. */
    public static void clearRetry() {
        mem().unset(K_RETRY_STAMP);
    }

    public static void markRetry() {
        mem().set(K_RETRY_STAMP, Global.getSector().getClock().getTimestamp());
    }

    // ---------------------------------------------------------------- the fleet

    private static void addShip(CampaignFleetAPI f, String variant, String fallbackHull, String name) {
        String id = Global.getSettings().doesVariantExist(variant) ? variant : fallbackHull;
        try {
            FleetMemberAPI m = f.getFleetData().addFleetMember(id);
            if (m != null && name != null) m.setShipName(name);
        } catch (Throwable t) {
            Global.getLogger(FirstEnvoy.class).warn("The First: could not add " + id + " to the Envoy: " + t);
        }
    }

    private static CampaignFleetAPI create(String purpose) {
        CampaignFleetAPI f = Global.getFactory().createEmptyFleet(Factions.NEUTRAL, "Pathfinder Envoy", true);
        f.setNoFactionInName(true);
        addShip(f, "apogee_Balanced", "apogee_Hull", "DSV Precedent");
        addShip(f, "shepherd_Frontier", "shepherd_Hull", "Lantern One");
        addShip(f, "shepherd_Frontier", "shepherd_Hull", "Lantern Two");
        if (f.getFleetData().getNumMembers() == 0) return null;

        PersonAPI pf = FirstStory.getPathfinder();
        f.setCommander(pf);
        if (f.getFlagship() != null) f.getFlagship().setCaptain(pf);

        MemoryAPI fm = f.getMemoryWithoutUpdate();
        fm.set(MemFlags.MEMORY_KEY_MAKE_NON_HOSTILE, true);
        fm.set(MemFlags.MEMORY_KEY_MAKE_NON_AGGRESSIVE, true);
        fm.set(MemFlags.MEMORY_KEY_NO_REP_IMPACT, true);
        fm.set(MemFlags.MEMORY_KEY_FLEET_DO_NOT_GET_SIDETRACKED, true);
        fm.set(MemFlags.FLEET_IGNORES_OTHER_FLEETS, true);
        fm.set(MemFlags.FLEET_IGNORED_BY_OTHER_FLEETS, true);
        fm.set(FirstStory.E_ENVOY, true);
        fm.set(FirstStory.E_KIND, "envoy");
        f.setTransponderOn(true);
        f.getFleetData().setSyncNeeded();
        f.getFleetData().syncIfNeeded();
        setBurn(f);

        mem().set(K_FLEET, f);
        mem().set(K_PURPOSE, purpose);
        mem().set(K_SPAWN_STAMP, Global.getSector().getClock().getTimestamp());
        mem().unset(K_TALKING);
        mem().unset(K_WAITING);
        mem().unset(K_RACING);
        mem().unset(K_IDLE);
        mem().unset(K_ESCORT);
        return f;
    }

    /** Old survey hulls, tuned far past anything in the Sector: the fleet always flies at burn ENVOY_BURN. */
    static void setBurn(CampaignFleetAPI f) {
        if (f == null) return;
        float slowest = 999f;
        for (FleetMemberAPI m : f.getFleetData().getMembersListCopy()) {
            slowest = Math.min(slowest, m.getStats().getMaxBurnLevel().getModifiedValue());
        }
        if (slowest > 100f) return;
        f.getStats().getFleetwideMaxBurnMod().modifyFlat("tf_envoy", ENVOY_BURN - slowest, "Pathfinder drives");
    }

    // ---------------------------------------------------------------- the race, and "not now"

    public static boolean isRacing() { return getFleet() != null && mem().getBoolean(K_RACING); }

    /** The player said yes: the Envoy really flies to the race world, through hyperspace, and makes orbit there. */
    public static void startRacing(PlanetAPI target) {
        CampaignFleetAPI f = getFleet();
        if (f == null || !f.isAlive() || target == null) return;
        setBurn(f);
        mem().set(K_RACING, true);
        mem().set(K_PURPOSE, P_LEDGER);
        mem().unset(K_IDLE);
        mem().unset(K_TALKING);
        mem().unset(K_WAITING);
        f.clearAssignments();
        f.addAssignment(FleetAssignment.GO_TO_LOCATION, target, 1000f, "racing to " + target.getName());
    }

    /** True once the racing Envoy has made orbit at the race world. */
    public static boolean racerArrived(PlanetAPI target) {
        CampaignFleetAPI f = getFleet();
        if (f == null || !f.isAlive() || target == null) return false;
        return f.getContainingLocation() == target.getContainingLocation()
            && Misc.getDistance(f, target) < target.getRadius() + 500f;
    }

    /** Rough days until the racing Envoy makes orbit, from where it is now. */
    public static float racerDaysLeft(PlanetAPI target) {
        CampaignFleetAPI f = getFleet();
        if (f == null || target == null) return 0f;
        if (f.getContainingLocation() == target.getContainingLocation()) {
            float speed = Math.max(1f, Misc.getSpeedForBurnLevel(ENVOY_BURN));
            return Global.getSector().getClock().convertToDays(Misc.getDistance(f, target) / speed);
        }
        float lyPerDay = Misc.getLYPerDayAtBurn(f, ENVOY_BURN);
        float ly = Misc.getDistanceLY(f.getLocationInHyperspace(), target.getLocationInHyperspace());
        return (lyPerDay > 0f ? ly / lyPerDay : 5f) + 1f; // plus about a day inside the two systems
    }

    /** The Envoy made orbit first: it stays there, waiting for the player. */
    public static void parkAt(PlanetAPI target) {
        CampaignFleetAPI f = getFleet();
        if (f == null || !f.isAlive() || target == null) return;
        mem().unset(K_RACING);
        mem().set(K_WAITING, true);
        f.clearAssignments();
        f.addAssignment(FleetAssignment.ORBIT_PASSIVE, target, 1000f, "holding orbit");
    }

    /** The player won and the Envoy has caught up with them: it comes over to talk. */
    public static void comeToPlayer() {
        CampaignFleetAPI f = getFleet();
        if (f == null || !f.isAlive()) return;
        mem().unset(K_RACING);
        mem().unset(K_WAITING);
        mem().set(K_SPAWN_STAMP, Global.getSector().getClock().getTimestamp());
        f.clearAssignments();
        f.addAssignment(FleetAssignment.INTERCEPT, Global.getSector().getPlayerFleet(), 100f, "hailing you");
    }

    /**
     * After the Ledger: the Envoy holds position here until the player leaves the system, then (unseen) is already in
     * orbit over the oldest entry's world when the player gets there. It never goes down to the surface.
     */
    public static void escort() {
        CampaignFleetAPI f = getFleet();
        mem().unset(K_TALKING);
        if (f == null || !f.isAlive()) { remove(false); return; }
        mem().set(K_ESCORT, true);
        mem().set(K_PURPOSE, P_FINAL);
        mem().unset(K_WAITING);
        mem().unset(K_RACING);
        mem().unset(K_IDLE);
        f.clearAssignments();
        f.addAssignment(FleetAssignment.HOLD, null, 1000f, "waiting for you to set out");
    }

    public static boolean isEscorting() { return getFleet() != null && mem().getBoolean(K_ESCORT); }

    /** Moves the escorting Envoy into orbit over the given world, wherever it is. */
    private static void jumpToOrbit(CampaignFleetAPI f, PlanetAPI planet) {
        LocationAPI from = f.getContainingLocation();
        if (from != null) from.removeEntity(f);
        planet.getContainingLocation().addEntity(f);
        float angle = FirstStory.random.nextFloat() * 360f;
        float dist = planet.getRadius() + 300f;
        f.setLocation(planet.getLocation().x + (float) Math.cos(Math.toRadians(angle)) * dist,
                      planet.getLocation().y + (float) Math.sin(Math.toRadians(angle)) * dist);
        f.clearAssignments();
        f.addAssignment(FleetAssignment.ORBIT_PASSIVE, planet, 1000f, "holding orbit over " + planet.getName());
    }

    /**
     * The story is over: the Envoy stops being a story fleet and flies home to the Pathfinder Relay, where it stays in
     * orbit. If the relay is gone, it leaves through the nearest jump point and despawns there.
     */
    public static void goHome() {
        CampaignFleetAPI f = getFleet();
        mem().unset(K_PURPOSE);
        mem().unset(K_TALKING);
        mem().unset(K_WAITING);
        mem().unset(K_RACING);
        mem().unset(K_IDLE);
        mem().unset(K_ESCORT);
        if (f == null || !f.isAlive()) { mem().unset(K_FLEET); return; }
        f.clearAssignments();
        SectorEntityToken relay = FirstStory.getRelay();
        if (relay != null && relay.isAlive() && relay.getContainingLocation() != null) {
            f.addAssignment(FleetAssignment.GO_TO_LOCATION, relay, 1000f, "returning to the Pathfinder Relay");
            f.addAssignment(FleetAssignment.ORBIT_PASSIVE, relay, 1000000f, "holding at the Pathfinder Relay");
        } else {
            SectorEntityToken exit = Misc.findNearestJumpPointTo(f);
            f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN, exit != null ? exit : f, 1000f, "heading home");
        }
    }

    /** After the story: puts a fresh Envoy in orbit at the relay (an old save where it had vanished, for instance). */
    public static CampaignFleetAPI spawnAtRelay() {
        SectorEntityToken relay = FirstStory.getRelay();
        if (relay == null || !relay.isAlive() || relay.getContainingLocation() == null) return null;
        CampaignFleetAPI f = create("home");
        if (f == null) return null;
        mem().unset(K_PURPOSE);
        relay.getContainingLocation().addEntity(f);
        f.setLocation(relay.getLocation().x + 200f, relay.getLocation().y);
        f.addAssignment(FleetAssignment.ORBIT_PASSIVE, relay, 1000000f, "holding at the Pathfinder Relay");
        return f;
    }

    /** After the story: the Envoy leaves through the nearest jump point and is gone for good. */
    public static void leaveForGood() {
        CampaignFleetAPI f = getFleet();
        mem().unset(K_FLEET);
        mem().unset(K_PURPOSE);
        if (f == null || !f.isAlive()) return;
        f.clearAssignments();
        SectorEntityToken exit = Misc.findNearestJumpPointTo(f);
        f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN, exit != null ? exit : f, 1000f, "leaving");
    }

    /** The player said "not now": the Envoy stays in the system, keeping its distance, until it is time to ask again. */
    public static void goIdle() {
        CampaignFleetAPI f = getFleet();
        mem().unset(K_TALKING);
        markRetry();
        if (f == null || !f.isAlive()) { remove(true); return; }
        mem().set(K_IDLE, true);
        f.clearAssignments();
        SectorEntityToken anchor = null;
        float best = Float.MAX_VALUE;
        if (f.getContainingLocation() != null) {
            for (PlanetAPI p : f.getContainingLocation().getPlanets()) {
                float dist = Misc.getDistance(f, p) + (p.isStar() ? 100000f : 0f); // a planet if there is one
                if (dist < best) { best = dist; anchor = p; }
            }
        }
        if (anchor != null) f.addAssignment(FleetAssignment.ORBIT_PASSIVE, anchor, 1000f, "keeping its distance");
        else f.addAssignment(FleetAssignment.HOLD, null, 1000f, "keeping its distance");
    }

    /** Creates the Envoy a little way off and sends it to meet the player. */
    public static boolean spawnIntercept(String purpose) {
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        LocationAPI loc = player.getContainingLocation();
        if (loc == null) return false;
        CampaignFleetAPI f = create(purpose);
        if (f == null) return false;
        float angle = FirstStory.random.nextFloat() * 360f;
        float dist = 1500f;
        loc.addEntity(f);
        f.setLocation(player.getLocation().x + (float) Math.cos(Math.toRadians(angle)) * dist,
                      player.getLocation().y + (float) Math.sin(Math.toRadians(angle)) * dist);
        f.addAssignment(FleetAssignment.INTERCEPT, player, 100f, "hailing you");
        return true;
    }

    /** Parks the Envoy in orbit around a world, where it waits for the player however long it takes. */
    public static boolean spawnWaiting(PlanetAPI planet, String purpose) {
        CampaignFleetAPI f = create(purpose);
        if (f == null) return false;
        planet.getContainingLocation().addEntity(f);
        f.setLocation(planet.getLocation().x + planet.getRadius() + 250f, planet.getLocation().y);
        f.addAssignment(FleetAssignment.ORBIT_PASSIVE, planet, 1000f, "holding orbit");
        mem().set(K_WAITING, true);
        return true;
    }

    /** Takes the Envoy out of the world. With retry, it waits a little before trying again. */
    public static void remove(boolean retry) {
        CampaignFleetAPI f = getFleet();
        if (f != null && f.isAlive()) f.despawn(FleetDespawnReason.OTHER, null);
        mem().unset(K_FLEET);
        mem().unset(K_PURPOSE);
        mem().unset(K_TALKING);
        mem().unset(K_WAITING);
        mem().unset(K_RACING);
        mem().unset(K_IDLE);
        mem().unset(K_ESCORT);
        if (retry) markRetry();
    }

    // ---------------------------------------------------------------- contact

    /** Called every frame. Opens the conversation when the Envoy reaches the player; tidies up if it is lost. */
    public static void tick() {
        CampaignFleetAPI f = getFleet();
        if (f == null || mem().getBoolean(K_TALKING)) return;
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        if (player == null) return;

        if (!f.isAlive()) {
            remove(true);
            return;
        }
        boolean sameLoc = f.getContainingLocation() == player.getContainingLocation();
        if (mem().getBoolean(K_ESCORT)) {
            PlanetAPI other = FirstStory.getOtherPlanet();
            if (FirstStory.getStage() >= FirstStory.S_FINAL) {
                // the player has been down and back up: now it comes over to hear what they found
                mem().unset(K_ESCORT);
                mem().set(K_PURPOSE, P_FINAL);
                if (sameLoc) comeToPlayer();
                else remove(false); // it will find the player wherever they are
                return;
            }
            if (other == null || !other.isAlive()) return;
            boolean atOther = f.getContainingLocation() == other.getContainingLocation();
            if (!atOther && !sameLoc && player.getContainingLocation() != other.getContainingLocation()) {
                jumpToOrbit(f, other); // while nobody is watching
            } else if (atOther && f.getAssignmentsCopy().isEmpty()) {
                f.addAssignment(FleetAssignment.ORBIT_PASSIVE, other, 1000f, "holding orbit over " + other.getName());
            }
            return;
        }
        if (mem().getBoolean(K_RACING)) return; // FirstStoryScript watches the race
        if (mem().getBoolean(K_IDLE)) {
            if (!retryReady(FirstStoryScript.CHALLENGE_RETRY_DAYS)) return;
            if (sameLoc) {
                // time to ask again, in person
                mem().unset(K_IDLE);
                mem().set(K_SPAWN_STAMP, Global.getSector().getClock().getTimestamp());
                f.clearAssignments();
                f.addAssignment(FleetAssignment.INTERCEPT, player, 100f, "hailing you");
            } else {
                // the player has moved on: it slips away unseen and finds them wherever they are
                remove(false);
            }
            return;
        }
        if (mem().getBoolean(K_WAITING)) {
            if (f.getAssignmentsCopy().isEmpty() && FirstStory.getRaceTarget() != null) {
                f.addAssignment(FleetAssignment.ORBIT_PASSIVE, FirstStory.getRaceTarget(), 1000f, "holding orbit");
            }
            if (!sameLoc || Misc.getDistance(f, player) > WAITING_CONTACT_RANGE) return;
        } else {
            boolean tooOld = Global.getSector().getClock().getElapsedDaysSince(mem().getLong(K_SPAWN_STAMP)) > GIVE_UP_DAYS;
            if (!sameLoc || tooOld) {
                remove(true);
                return;
            }
            if (Misc.getDistance(f, player) > CONTACT_RANGE) {
                // Steer straight for the player every frame: the fleet AI alone tends to shy away from a bigger fleet
                f.setMoveDestinationOverride(player.getLocation().x, player.getLocation().y);
                return;
            }
        }
        if (!FirstStory.isQuietMoment(0f)) return; // wait for any dialog or menu to close

        f.clearAssignments();
        f.addAssignment(FleetAssignment.HOLD, null, 5f, "waiting");
        FirstDialogue d = FirstScenes.envoyScene(f, getPurpose(), false);
        if (d == null) return;
        mem().set(K_TALKING, true);
        if (!Global.getSector().getCampaignUI().showInteractionDialog(d, f)) mem().unset(K_TALKING);
    }

    /**
     * The player clicked the Envoy. Its encounter always opens a comm link (rule tf_envoyBegin); when the link opens
     * (rule tf_envoyComm) the conversation takes over the dialog, skipping the hail the game has already shown.
     */
    public static boolean openInDialog(InteractionDialogAPI dialog, CampaignFleetAPI f) {
        if (f != getFleet()) return false;
        if (mem().getBoolean(K_RACING)) return false; // mid-race it doesn't stop to talk
        if (mem().getBoolean(K_ESCORT)) return false; // it has said what it had to say; FirstScenes answers briefly
        FirstDialogue d = FirstScenes.envoyScene(f, getPurpose(), true);
        if (d == null) return false;
        mem().set(K_TALKING, true);
        f.clearAssignments();
        f.addAssignment(FleetAssignment.HOLD, null, 5f, "waiting");
        d.takeOver(dialog);
        return true;
    }

    /** A conversation ended without settling anything (the player walked away): the Envoy may hail again. */
    public static void talkInterrupted() {
        mem().unset(K_TALKING);
        CampaignFleetAPI f = getFleet();
        if (f == null || !f.isAlive()) return;
        f.clearAssignments();
        if (mem().getBoolean(K_WAITING) && FirstStory.getRaceTarget() != null) {
            f.addAssignment(FleetAssignment.ORBIT_PASSIVE, FirstStory.getRaceTarget(), 1000f, "holding orbit");
        } else if (FirstStory.getStage() == FirstStory.S_CHALLENGE) {
            goIdle();
        } else {
            remove(true);
        }
    }
}
