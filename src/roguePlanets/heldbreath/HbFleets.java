package roguePlanets.heldbreath;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FleetAssignment;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.fleets.FleetFactoryV3;
import com.fs.starfarer.api.impl.campaign.fleets.FleetParamsV3;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.FleetTypes;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import com.fs.starfarer.api.util.Misc;

/**
 * Every fleet in "The Held Breath": Auditor Rhee's small Hegemony squadron (it only ever talks), and the Luddic Path
 * force that comes to close the throat for good.
 */
public class HbFleets {

    /** On a fleet that opens the story's comm link instead of an encounter (rules hb_quietBegin / hb_quietComm). */
    public static final String F_TALK = "$hb_talk";

    static final String K_TALKER = "$hb_talker";
    static final String K_TALK_SCENE = "$hb_talkScene";
    static final String K_PATH_FLEET = "$hb_pathFleet";
    static final String K_PATH_START_FP = "$hb_pathStartFP";

    static final float CONTACT_RANGE = 220f;

    private static MemoryAPI mem() { return HbStory.mem(); }

    public static boolean alive(CampaignFleetAPI f) {
        return f != null && f.isAlive() && f.getContainingLocation() != null && f.getFleetData().getNumMembers() > 0;
    }

    static CampaignFleetAPI get(String key) { return (CampaignFleetAPI) mem().get(key); }

    static void despawn(String key) {
        CampaignFleetAPI f = get(key);
        if (f != null && f.isAlive()) f.despawn();
        mem().unset(key);
    }

    static float playerFP() {
        CampaignFleetAPI p = Global.getSector().getPlayerFleet();
        return p == null ? 100f : p.getFleetPoints();
    }

    private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }

    /** Deployment points of a fleet's warships: mothballed and civilian ships don't count. */
    static float combatDP(CampaignFleetAPI f) {
        if (f == null) return 0f;
        float dp = 0f;
        for (FleetMemberAPI m : f.getFleetData().getMembersListCopy()) {
            if (m.isMothballed() || m.isCivilian() || m.isFighterWing()) continue;
            dp += m.getDeploymentPointsCost();
        }
        return dp;
    }

    static float playerDP() {
        return combatDP(Global.getSector().getPlayerFleet());
    }

    /**
     * 11 Dec (author's scaling): adds ships of the faction to the fleet until its warships reach targetDP. Fleets come
     * from the game's own fleet generator, a batch at a time; if that ever comes up short, the filler ship closes the gap.
     */
    private static void fillToDP(CampaignFleetAPI f, String faction, float targetDP, LocationAPI where,
                                 String fillerVariant, String fillerHull) {
        for (int tries = 0; tries < 8; tries++) {
            float need = targetDP - combatDP(f);
            if (need <= 0f) break;
            CampaignFleetAPI batch = generate(faction, FleetTypes.PATROL_LARGE, Math.max(10f, need * 0.7f), where);
            if (batch == null) continue;
            for (FleetMemberAPI m : batch.getFleetData().getMembersListCopy()) {
                if (combatDP(f) >= targetDP) break;
                batch.getFleetData().removeFleetMember(m);
                f.getFleetData().addFleetMember(m);
                m.getRepairTracker().setCR(m.getRepairTracker().getMaxCR());
            }
        }
        for (int i = 0; i < 60 && combatDP(f) < targetDP; i++) addShip(f, fillerVariant, fillerHull);
        f.getFleetData().setSyncNeeded();
        f.getFleetData().syncIfNeeded();
    }

    private static void addShip(CampaignFleetAPI f, String variant, String fallbackHull) {
        String id = Global.getSettings().doesVariantExist(variant) ? variant : fallbackHull;
        try {
            FleetMemberAPI m = f.getFleetData().addFleetMember(id);
            if (m != null) m.getRepairTracker().setCR(m.getRepairTracker().getMaxCR());
        } catch (Throwable t) {
            Global.getLogger(HbFleets.class).warn("The Held Breath: could not add " + id + ": " + t);
        }
    }

    private static CampaignFleetAPI generate(String faction, String type, float points, LocationAPI where) {
        Vector2f hyperLoc = where instanceof StarSystemAPI ? ((StarSystemAPI) where).getLocation() : new Vector2f();
        FleetParamsV3 params = new FleetParamsV3(hyperLoc, faction, 1f, type, points, 0f, 0f, 0f, 0f, 0f, 0f);
        params.random = HbStory.random;
        CampaignFleetAPI f = FleetFactoryV3.createFleet(params);
        if (f == null || f.getFleetData().getNumMembers() == 0) return null;
        return f;
    }

    /** Weapons cold: the fleet ignores everyone, nobody bothers it, and clicking on it opens the story's comm link. */
    static void makeQuiet(CampaignFleetAPI f, String kind) {
        MemoryAPI fm = f.getMemoryWithoutUpdate();
        fm.set(MemFlags.MEMORY_KEY_MAKE_NON_HOSTILE, true);
        fm.set(MemFlags.NON_HOSTILE_OVERRIDES_MAKE_HOSTILE, true);
        fm.set(MemFlags.MEMORY_KEY_MAKE_NON_AGGRESSIVE, true);
        fm.set(MemFlags.MEMORY_KEY_NO_REP_IMPACT, true);
        fm.set(MemFlags.MEMORY_KEY_FLEET_DO_NOT_GET_SIDETRACKED, true);
        fm.set(MemFlags.FLEET_IGNORES_OTHER_FLEETS, true);
        fm.set(MemFlags.FLEET_IGNORED_BY_OTHER_FLEETS, true);
        fm.set(MemFlags.MEMORY_KEY_NO_SHIP_RECOVERY, true);
        fm.unset(MemFlags.MEMORY_KEY_MAKE_HOSTILE);
        fm.unset(MemFlags.MEMORY_KEY_MAKE_AGGRESSIVE);
        fm.set(F_TALK, true);
        fm.set("$hb_fleetKind", kind);
    }

    /** Puts the fleet dist from near, on the side away from the player (anywhere around it if the player isn't there). */
    private static void placeBeyond(CampaignFleetAPI f, SectorEntityToken near, CampaignFleetAPI player, float dist) {
        if (player == null || player.getContainingLocation() != near.getContainingLocation()
                || Misc.getDistance(player, near) < 10f) {
            place(f, near, dist);
            return;
        }
        near.getContainingLocation().addEntity(f);
        float angle = Misc.getAngleInDegrees(player.getLocation(), near.getLocation())
            + (HbStory.random.nextFloat() - 0.5f) * 60f;
        Vector2f p = Misc.getUnitVectorAtDegreeAngle(angle);
        p.scale(dist);
        Vector2f.add(p, near.getLocation(), p);
        f.setLocation(p.x, p.y);
        f.setFacing(angle + 180f);
    }

    private static void place(CampaignFleetAPI f, SectorEntityToken near, float dist) {
        near.getContainingLocation().addEntity(f);
        Vector2f p = Misc.getPointAtRadius(near.getLocation(), dist, HbStory.random);
        f.setLocation(p.x, p.y);
        f.setFacing(HbStory.random.nextFloat() * 360f);
    }

    // ---------------------------------------------------------------- talkers

    static CampaignFleetAPI getTalker() {
        CampaignFleetAPI f = get(K_TALKER);
        if (f != null && !alive(f)) { mem().unset(K_TALKER); mem().unset(K_TALK_SCENE); return null; }
        return f;
    }

    static String talkScene() { String s = mem().getString(K_TALK_SCENE); return s == null ? "" : s; }

    static void setTalker(CampaignFleetAPI f, String scene) {
        mem().set(K_TALKER, f);
        mem().set(K_TALK_SCENE, scene);
        f.clearAssignments();
        f.addAssignment(FleetAssignment.INTERCEPT, Global.getSector().getPlayerFleet(), 30f, "approaching your fleet");
    }

    static void clearTalker() {
        mem().unset(K_TALKER);
        mem().unset(K_TALK_SCENE);
    }

    /** Every frame: the talker heads right at the player (fleet AI alone backs off from a bigger fleet). */
    static boolean talkerInRange() {
        CampaignFleetAPI f = getTalker();
        CampaignFleetAPI p = Global.getSector().getPlayerFleet();
        if (f == null || p == null || f.getContainingLocation() != p.getContainingLocation()) return false;
        f.setMoveDestinationOverride(p.getLocation().x, p.getLocation().y);
        return Misc.getDistance(f, p) < CONTACT_RANGE + f.getRadius() + p.getRadius();
    }

    /** A talker that has said its piece leaves at its own pace, and is removed out of sight. */
    static void sendAway(CampaignFleetAPI f) {
        if (f == null || !f.isAlive()) return;
        f.clearAssignments();
        SectorEntityToken to = f.getContainingLocation().createToken(Misc.getPointAtRadius(f.getLocation(), 6000f, HbStory.random));
        f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN, to, 20f, "leaving");
    }

    /** Auditor Rhee's squadron: an Eagle and two escorts, Hegemony colours, weapons cold. */
    static CampaignFleetAPI spawnRhee(String scene) {
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        if (player == null) return null;
        CampaignFleetAPI f = Global.getFactory().createEmptyFleet(Factions.HEGEMONY, "Office of Domain Continuity", true);
        f.setNoFactionInName(true);
        addShip(f, "eagle_Assault", "eagle_Hull");
        addShip(f, "hammerhead_Balanced", "hammerhead_Hull");
        addShip(f, "lasher_CS", "lasher_Hull");
        if ("rheeReturn".equals(scene)) {
            // he comes back with more than he needs, and doesn't use it.
            // 11 Dec, author: at least 85% of the player fleet's deployment points, plus one Onslaught on top
            addShip(f, "dominator_Assault", "dominator_Hull");
            fillToDP(f, Factions.HEGEMONY, playerDP() * 0.85f, player.getContainingLocation(), "enforcer_Assault", "enforcer_Hull");
            addShip(f, "onslaught_Standard", "onslaught_Hull");
        }
        if (f.getFleetData().getNumMembers() == 0) return null;
        f.setCommander(HbStory.getRhee());
        if (f.getFlagship() != null) f.getFlagship().setCaptain(HbStory.getRhee());
        f.getFleetData().setSyncNeeded();
        f.getFleetData().syncIfNeeded();
        makeQuiet(f, "rhee");
        place(f, player, 1500f);
        setTalker(f, scene);
        return f;
    }

    // ---------------------------------------------------------------- the Path

    /**
     * The Luddic Path force: 60% of the player's fleet points (60 to 250), hostile, fighting to the last. It drops in
     * about 1,500 units from the gate (was 4,000) and makes for it, and turns on the player whenever the player comes near.
     *
     * 8 Dec, after play-testing: it used to be sent to intercept the player from 2,600 units away, lost track of them and
     * wandered; and as an ordinary Path fleet it offered the base game's tithe, after which it went neutral and left.
     * Now it holds the gate, never offers the tithe, and is kept hostile every tick (enforcePath). Its comm link belongs
     * to the story: on first contact Hold-fast Ferrier hails the player and makes the Path's case (HbScenes.pathScene).
     */
    static CampaignFleetAPI spawnPath() {
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        SectorEntityToken gate = HbStory.getGate();
        if (player == null || gate == null) return null;
        despawn(K_PATH_FLEET);
        // 11 Dec, author: 85% of the player fleet's deployment points, no cap (was 60% of fleet points, 60 to 250).
        // A floor of 60 DP keeps a tiny fleet from meeting nothing.
        float targetDP = Math.max(60f, playerDP() * 0.85f);
        CampaignFleetAPI f = generate(Factions.LUDDIC_PATH, FleetTypes.PATROL_LARGE, targetDP * 0.6f, gate.getContainingLocation());
        if (f == null) return null;
        fillToDP(f, Factions.LUDDIC_PATH, targetDP, gate.getContainingLocation(), "enforcer_Overdriven", "enforcer_Hull");
        f.setName("Path Throat-Closers");
        f.setNoFactionInName(true);
        f.setCommander(HbStory.getFerrier());
        if (f.getFlagship() != null) f.getFlagship().setCaptain(HbStory.getFerrier());
        f.getMemoryWithoutUpdate().set(F_PATH, true);
        mem().set(K_PATH_START_FP, (float) f.getFleetPoints());
        // 8 Dec, after play-testing: 4,000 units away it took the author about six days to reach the gate. Now 1,500,
        // on the far side of the gate from the player, so it arrives in a day or two and is seen coming.
        // (enforcePath below also gives it HbPathSteer.)
        placeBeyond(f, gate, player, 1500f);
        f.setTransponderOn(true);
        mem().set(K_PATH_FLEET, f);
        enforcePath(f);
        return f;
    }

    /** On the Path force: rule hb_pathComm answers any comm request with their broadcast. */
    public static final String F_PATH = "$hb_pathFleet";
    private static final String F_PATH_MODE = "$hb_pathMode";
    private static final String HOSTILE_REASON = "hb_path";

    /**
     * Every tick while the Path force exists: keeps it hostile (whatever another rule did, such as a mega-tithe paid
     * elsewhere), keeps it from talking, and points it at the gate, or at the player when the player is near the gate or
     * near the fleet.
     */
    static void enforcePath(CampaignFleetAPI f) {
        if (!alive(f) || f.getMemoryWithoutUpdate().getBoolean("$hb_pathDone")) return;
        MemoryAPI fm = f.getMemoryWithoutUpdate();
        Misc.clearFlag(fm, MemFlags.MEMORY_KEY_MAKE_NON_HOSTILE);
        fm.unset(MemFlags.MEMORY_KEY_MAKE_NON_HOSTILE);
        fm.unset(MemFlags.NON_HOSTILE_OVERRIDES_MAKE_HOSTILE);
        fm.unset(MemFlags.MEMORY_KEY_MAKE_NON_AGGRESSIVE);
        Misc.setFlagWithReason(fm, MemFlags.MEMORY_KEY_MAKE_HOSTILE, HOSTILE_REASON, true, -1f);
        fm.set(MemFlags.MEMORY_KEY_MAKE_AGGRESSIVE, true);
        fm.set(MemFlags.MEMORY_KEY_MAKE_ALWAYS_PURSUE, true);
        fm.set(MemFlags.MEMORY_KEY_FLEET_DO_NOT_GET_SIDETRACKED, true);
        fm.set(MemFlags.FLEET_FIGHT_TO_THE_LAST, true);
        fm.set(MemFlags.MEMORY_KEY_IGNORE_PLAYER_COMMS, true);
        // 11 Dec, author ("losing a little rep with the path is fine"): a fight costs the usual -3 with the Path, but
        // doesn't also force the player to Hostile, as a normal battle with an identified player would
        fm.set(MemFlags.MEMORY_KEY_LOW_REP_IMPACT, true);
        // 8 Dec, after play-testing (a scavenger fleet in the system attacked it): it ignores every fleet but the
        // player's, and every other fleet ignores it, the same flags vanilla's Path cell fleets use
        fm.set(MemFlags.FLEET_IGNORES_OTHER_FLEETS, true);
        fm.set(MemFlags.FLEET_IGNORED_BY_OTHER_FLEETS, true);
        fm.set(MemFlags.FLEET_DO_NOT_IGNORE_PLAYER, true);
        // 8 Dec: it still ran from a stronger independent fleet, so these too, and HbPathSteer as the backstop
        fm.set(MemFlags.DO_NOT_TRY_TO_AVOID_NEARBY_FLEETS, true);
        Misc.setFlagWithReason(fm, MemFlags.FLEET_BUSY, HOSTILE_REASON, true, -1f);
        fm.set("$LP_titheAskedFor", true);
        fm.unset("$LP_tithePaid");
        fm.set("$hb_fleetKind", "path");
        // added once, here, so a fleet already spawned in an older save gets it too
        if (!fm.getBoolean("$hb_pathSteer")) {
            fm.set("$hb_pathSteer", true);
            f.addScript(new HbPathSteer(f));
        }

        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        SectorEntityToken gate = HbStory.getGate();
        if (player == null || gate == null || f.getContainingLocation() != gate.getContainingLocation()) return;
        boolean hunt = player.getContainingLocation() == f.getContainingLocation()
            && (Misc.getDistance(player, gate) < 6000f || Misc.getDistance(player, f) < 3000f);
        String want = hunt ? "hunt" : "gate";
        if (want.equals(fm.getString(F_PATH_MODE)) && f.getCurrentAssignment() != null) return;
        fm.set(F_PATH_MODE, want);
        f.clearAssignments();
        if (hunt) {
            f.addAssignment(FleetAssignment.INTERCEPT, player, 1000f, "coming to seal the gate");
        } else {
            f.addAssignment(FleetAssignment.GO_TO_LOCATION, gate, 1000f, "making for the gate");
            f.addAssignment(FleetAssignment.ORBIT_AGGRESSIVE, gate, 1000f, "sealing the gate");
        }
    }

    /** Closed: the Path force has done what it came for. It goes to the gate, then leaves the system. */
    static void pathLeaves(CampaignFleetAPI f) {
        if (!alive(f)) return;
        MemoryAPI fm = f.getMemoryWithoutUpdate();
        fm.set("$hb_pathDone", true);
        fm.unset(MemFlags.FLEET_DO_NOT_IGNORE_PLAYER);
        fm.unset(MemFlags.DO_NOT_TRY_TO_AVOID_NEARBY_FLEETS);
        Misc.setFlagWithReason(fm, MemFlags.FLEET_BUSY, HOSTILE_REASON, false, 0f);
        Misc.clearFlag(fm, MemFlags.MEMORY_KEY_MAKE_HOSTILE);
        fm.unset(MemFlags.MEMORY_KEY_MAKE_HOSTILE);
        fm.unset(MemFlags.MEMORY_KEY_MAKE_AGGRESSIVE);
        fm.unset(MemFlags.MEMORY_KEY_MAKE_ALWAYS_PURSUE);
        Misc.setFlagWithReason(fm, MemFlags.MEMORY_KEY_MAKE_NON_HOSTILE, HOSTILE_REASON, true, -1f);
        mem().unset(K_PATH_FLEET);
        f.clearAssignments();
        SectorEntityToken gate = HbStory.getGate();
        if (gate != null && gate.getContainingLocation() == f.getContainingLocation()) {
            f.addAssignment(FleetAssignment.GO_TO_LOCATION, gate, 5f, "sealing the gate");
        }
        SectorEntityToken out = f.getContainingLocation().createToken(Misc.getPointAtRadius(f.getLocation(), 12000f, HbStory.random));
        f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN, out, 60f, "leaving");
    }

    /** The bounty for the Path force, worked out like a vanilla Pather bounty from the force's size. */
    static int pathBounty() {
        float fp = mem().contains(K_PATH_START_FP) ? mem().getFloat(K_PATH_START_FP) : 100f;
        int difficulty = Math.max(1, Math.min(10, Math.round(fp / 40f)));
        int raw = Math.round(HbStory.PATHER_MULT * (HbStory.BOUNTY_BASE + HbStory.BOUNTY_PER_DIFFICULTY * difficulty));
        return raw / 1000 * 1000;
    }
}
