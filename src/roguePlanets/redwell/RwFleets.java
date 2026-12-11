package roguePlanets.redwell;

import java.util.ArrayList;
import java.util.List;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FleetAssignment;
import com.fs.starfarer.api.fleet.FleetMemberType;
import com.fs.starfarer.api.campaign.BattleAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.combat.BattleCreationContext;
import com.fs.starfarer.api.impl.campaign.FleetInteractionDialogPluginImpl;
import com.fs.starfarer.api.impl.campaign.ids.Skills;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.fleets.FleetFactoryV3;
import com.fs.starfarer.api.impl.campaign.fleets.FleetParamsV3;
import com.fs.starfarer.api.impl.campaign.DModManager;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.FleetTypes;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import com.fs.starfarer.api.impl.campaign.missions.hub.HubMissionWithTriggers;
import com.fs.starfarer.api.util.Misc;

/**
 * Every fleet in "The Red Well": the herd of quiet ones in the Fold, the courier, the drifters that hint at the well,
 * the wild fleet of the lesson, the background echoes, and the Recovery Directive.
 */
public class RwFleets {

    // ---- fleet memory keys
    /** On a fleet that opens the story's comm link instead of an encounter (rules rw_quietBegin / rw_quietComm). */
    public static final String F_TALK = "$rw_talk";
    /** What the fleet is: herd, courier, drifter, echo, wild, scout, directive. */
    public static final String F_KIND = "$rw_fleetKind";

    // ---- sector memory keys
    static final String K_HERD = "$rw_herdFleets";
    static final String K_COURIER = "$rw_courierFleet";
    static final String K_WILD = "$rw_wildFleet";
    static final String K_WILD_START_FP = "$rw_wildStartFP";
    static final String K_DRIFTER = "$rw_drifterFleet";
    static final String K_ECHO = "$rw_echoFleet";
    static final String K_SCOUT = "$rw_scoutFleet";
    static final String K_DIRECTIVE = "$rw_directiveFleets";
    /** A fleet that should come over and talk once it reaches the player, and what the talk is. */
    static final String K_TALKER = "$rw_talker";
    static final String K_TALK_SCENE = "$rw_talkScene";

    static final float CONTACT_RANGE = 220f;

    private static MemoryAPI mem() { return RwStory.mem(); }

    // ---------------------------------------------------------------- helpers

    public static boolean alive(CampaignFleetAPI f) {
        return f != null && f.isAlive() && f.getContainingLocation() != null && f.getFleetData().getNumMembers() > 0;
    }

    @SuppressWarnings("unchecked")
    static List<CampaignFleetAPI> list(String key) {
        Object o = mem().get(key);
        if (o instanceof List) return (List<CampaignFleetAPI>) o;
        List<CampaignFleetAPI> l = new ArrayList<CampaignFleetAPI>();
        mem().set(key, l);
        return l;
    }

    static int countAlive(String key) {
        int n = 0;
        for (CampaignFleetAPI f : list(key)) if (alive(f)) n++;
        return n;
    }

    static List<CampaignFleetAPI> herd() { return list(K_HERD); }

    static CampaignFleetAPI get(String key) { return (CampaignFleetAPI) mem().get(key); }

    static void despawn(String key) {
        CampaignFleetAPI f = get(key);
        if (f != null && f.isAlive()) f.despawn();
        mem().unset(key);
    }

    private static float playerFP() {
        CampaignFleetAPI p = Global.getSector().getPlayerFleet();
        return p == null ? 100f : p.getFleetPoints();
    }

    private static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }

    private static void addShip(CampaignFleetAPI f, String variant, String fallbackHull) {
        String id = Global.getSettings().doesVariantExist(variant) ? variant : fallbackHull;
        try {
            FleetMemberAPI m = f.getFleetData().addFleetMember(id);
            if (m != null) m.getRepairTracker().setCR(m.getRepairTracker().getMaxCR());
        } catch (Throwable t) {
            Global.getLogger(RwFleets.class).warn("The Red Well: could not add " + id + ": " + t);
        }
    }

    /** A combat fleet from the game's own generator. */
    private static CampaignFleetAPI generate(String faction, String type, float points, LocationAPI where, boolean aiCores) {
        Vector2f hyperLoc = where instanceof StarSystemAPI ? ((StarSystemAPI) where).getLocation() : new Vector2f();
        FleetParamsV3 params = new FleetParamsV3(hyperLoc, faction, 1f, type, points, 0f, 0f, 0f, 0f, 0f, 0f);
        params.random = RwStory.random;
        if (aiCores) params.aiCores = HubMissionWithTriggers.OfficerQuality.AI_BETA_OR_GAMMA;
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
        fm.set(F_KIND, kind);
    }

    /** Weapons warm: an ordinary fight. */
    static void makeFighting(CampaignFleetAPI f, boolean hostileToPlayer) {
        MemoryAPI fm = f.getMemoryWithoutUpdate();
        fm.unset(MemFlags.MEMORY_KEY_MAKE_NON_HOSTILE);
        fm.unset(MemFlags.NON_HOSTILE_OVERRIDES_MAKE_HOSTILE);
        fm.unset(MemFlags.MEMORY_KEY_MAKE_NON_AGGRESSIVE);
        fm.unset(MemFlags.FLEET_IGNORES_OTHER_FLEETS);
        fm.unset(MemFlags.FLEET_IGNORED_BY_OTHER_FLEETS);
        fm.unset(MemFlags.MEMORY_KEY_FLEET_DO_NOT_GET_SIDETRACKED);
        fm.unset(F_TALK);
        fm.set(MemFlags.MEMORY_KEY_NO_REP_IMPACT, true);
        fm.set(MemFlags.MEMORY_KEY_LOW_REP_IMPACT, true);
        if (hostileToPlayer) {
            fm.set(MemFlags.MEMORY_KEY_MAKE_HOSTILE, true);
            fm.set(MemFlags.MEMORY_KEY_MAKE_AGGRESSIVE, true);
            fm.set(MemFlags.MEMORY_KEY_MAKE_ALWAYS_PURSUE, true);
        } else {
            fm.unset(MemFlags.MEMORY_KEY_MAKE_HOSTILE);
            fm.set(MemFlags.MEMORY_KEY_MAKE_NON_HOSTILE, true);
            fm.set(MemFlags.MEMORY_KEY_MAKE_AGGRESSIVE, true);
        }
    }

    /** Tags every ship so the AI core captaining it isn't dropped as salvage when it dies. */
    static void noCoreDrops(CampaignFleetAPI f) {
        // Fit the ships now and drop the inflater. Otherwise the game re-fits them when the player first meets the
        // fleet, builds fresh variants, and the tag below is lost (that is how the beta core still dropped).
        f.inflateIfNeeded();
        f.setInflater(null);
        for (FleetMemberAPI m : f.getFleetData().getMembersListCopy()) {
            com.fs.starfarer.api.combat.ShipVariantAPI v = m.getVariant();
            v = v.clone(); // its own copy, so the tag never touches a shared stock variant
            v.setSource(com.fs.starfarer.api.loading.VariantSource.REFIT);
            m.setVariant(v, false, false);
            v.addTag(com.fs.starfarer.api.impl.campaign.ids.Tags.VARIANT_DO_NOT_DROP_AI_CORE_FROM_CAPTAIN);
            v.addTag(com.fs.starfarer.api.impl.campaign.ids.Tags.TAG_NO_AUTOFIT);
        }
    }

    /** Places a fleet at a point at the given distance from an entity, on a random bearing. */
    private static void place(CampaignFleetAPI f, SectorEntityToken near, float dist) {
        near.getContainingLocation().addEntity(f);
        Vector2f p = Misc.getPointAtRadius(near.getLocation(), dist, RwStory.random);
        f.setLocation(p.x, p.y);
        f.setFacing(RwStory.random.nextFloat() * 360f);
    }

    // ---------------------------------------------------------------- the herd

    private static final String[] HERD_NAMES = {"Quiet Ordo", "Quiet Sub-Ordo", "Quiet Ordo", "Quiet Sub-Ordo", "Quiet Ordo"};
    private static final float[] HERD_POINTS = {70f, 45f, 60f, 40f, 55f};

    /** Five tamed formations drifting in slow circles around the Tether. */
    static void spawnHerd(StarSystemAPI system, SectorEntityToken tether) {
        List<CampaignFleetAPI> herd = herd();
        for (int i = 0; i < HERD_NAMES.length; i++) {
            CampaignFleetAPI f = createHerdFleet(system, HERD_NAMES[i], HERD_POINTS[i]);
            if (f == null) continue;
            system.addEntity(f);
            f.setCircularOrbit(tether, RwStory.random.nextFloat() * 360f, 700f + i * 420f, 40f + i * 12f);
            herdOrbit(f, tether);
            herd.add(f);
        }
    }

    static CampaignFleetAPI createHerdFleet(LocationAPI where, String name, float points) {
        CampaignFleetAPI f = generate(Factions.REMNANTS, FleetTypes.PATROL_MEDIUM, points, where, true);
        if (f == null) return null;
        f.setFaction(RwStory.FACTION, true);
        f.setName(name);
        f.setNoFactionInName(true);
        f.getMemoryWithoutUpdate().set(K_HERD_POINTS, points);
        makeQuiet(f, "herd");
        return f;
    }

    /** Each herd fleet's size when it was made, so it can be rebuilt after the siege. */
    static final String K_HERD_POINTS = "$rw_herdPoints";

    /**
     * After the player defends the Fold: every herd formation that was destroyed (or left with under a quarter of its
     * ships) comes back, scarred. The herd gathers its wreckage and its cores and puts itself together again; the new
     * ships carry 1-3 d-mods each to show what the siege cost. Returns how many formations were rebuilt.
     */
    static int rebuildHerd() {
        SectorEntityToken tether = RwStory.getTether();
        StarSystemAPI fold = RwStory.getFold();
        if (tether == null || fold == null) return 0;
        List<CampaignFleetAPI> herd = herd();
        int rebuilt = 0;
        for (int i = 0; i < herd.size(); i++) {
            CampaignFleetAPI old = herd.get(i);
            float pts = i < HERD_POINTS.length ? HERD_POINTS[i] : 30f;
            String name = i < HERD_NAMES.length ? HERD_NAMES[i] : "Quiet Fragment";
            if (old != null) {
                if (old.getMemoryWithoutUpdate().contains(K_HERD_POINTS)) {
                    pts = old.getMemoryWithoutUpdate().getFloat(K_HERD_POINTS);
                }
                if (old.getName() != null && old.getName().length() > 0) name = old.getName();
            }
            boolean dead = !alive(old);
            if (!dead && old.getFleetPoints() >= pts * 0.25f) continue;
            if (!dead) old.despawn();
            CampaignFleetAPI f = createHerdFleet(fold, name, pts);
            if (f == null) continue;
            noCoreDrops(f);   // fits the ships now (and gives each its own variant), so the d-mods stay
            for (FleetMemberAPI m : f.getFleetData().getMembersListCopy()) {
                if (m.isFighterWing()) continue;
                DModManager.addDMods(m, true, 1 + RwStory.random.nextInt(3), RwStory.random);
                m.getRepairTracker().setCR(m.getRepairTracker().getMaxCR() * 0.6f);
            }
            fold.addEntity(f);
            place(f, tether, 600f + RwStory.random.nextFloat() * 900f);
            herdOrbit(f, tether);
            herd.set(i, f);
            rebuilt++;
        }
        return rebuilt;
    }

    static void herdOrbit(CampaignFleetAPI f, SectorEntityToken tether) {
        f.clearAssignments();
        f.addAssignment(FleetAssignment.ORBIT_PASSIVE, tether, 1000000f, "drifting");
    }

    /** After the lesson: the survivors of the wild fleet, gentled, join the herd. */
    static void addGentled() {
        SectorEntityToken tether = RwStory.getTether();
        StarSystemAPI fold = RwStory.getFold();
        if (tether == null || fold == null) return;
        CampaignFleetAPI f = createHerdFleet(fold, "Quiet Fragment", 30f);
        if (f == null) return;
        place(f, tether, 2600f);
        herdOrbit(f, tether);
        herd().add(f);
    }

    /** Keeps every living herd fleet doing whatever the story needs; called now and then. */
    static void tendHerd() {
        SectorEntityToken tether = RwStory.getTether();
        if (tether == null) return;
        for (CampaignFleetAPI f : herd()) {
            if (!alive(f)) continue;
            if (!f.getMemoryWithoutUpdate().getBoolean(F_TALK)) continue; // fighting, or gone wild
            if (f.getCurrentAssignment() == null) herdOrbit(f, tether);
        }
    }

    /** "release" and "sever": the herd stops being quiet. They become ordinary Remnants. */
    static void herdGoesWild() {
        for (CampaignFleetAPI f : herd()) {
            if (!alive(f)) continue;
            f.setFaction(Factions.REMNANTS, true);
            makeFighting(f, true);
            f.getMemoryWithoutUpdate().unset(F_KIND);
            f.setName(f.getName().replace("Quiet ", ""));
            f.clearAssignments();
            f.addAssignment(FleetAssignment.PATROL_SYSTEM, RwStory.getFold().getCenter(), 1000000f, "patrolling");
        }
    }

    // ---------------------------------------------------------------- talkers (fleets that come over and hail)

    static CampaignFleetAPI getTalker() {
        CampaignFleetAPI f = get(K_TALKER);
        if (f != null && !alive(f)) { mem().unset(K_TALKER); mem().unset(K_TALK_SCENE); return null; }
        return f;
    }

    static String talkScene() { String s = mem().getString(K_TALK_SCENE); return s == null ? "" : s; }

    /** The fleet will steer straight at the player and, once close, open the given scene. */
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
        SectorEntityToken from = f.getContainingLocation().createToken(
            Misc.getPointAtRadius(f.getLocation(), 6000f, RwStory.random));
        f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN, from, 20f, "leaving");
    }

    // ---------------------------------------------------------------- stage 2: the courier

    static CampaignFleetAPI spawnCourier() { return spawnCourier("courier"); }

    /** A quiet frigate that finds the player and plays one of her recordings (the given talk scene). */
    static CampaignFleetAPI spawnCourier(String scene) {
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        CampaignFleetAPI f = Global.getFactory().createEmptyFleet(RwStory.FACTION, "Quiet Courier", true);
        f.setNoFactionInName(true);
        addShip(f, "glimmer_Assault", "glimmer_Hull");
        if (f.getFleetData().getNumMembers() == 0) return null;
        f.getFleetData().setSyncNeeded();
        f.getFleetData().syncIfNeeded();
        makeQuiet(f, "courier");
        place(f, player, 1300f);
        mem().set(K_COURIER, f);
        setTalker(f, scene);
        return f;
    }

    // ---------------------------------------------------------------- stage 0: drifters (hints)

    /** A lone quiet ship in hyperspace, ignoring the player, heading for the well. Follow it and you find the well. */
    static CampaignFleetAPI spawnDrifter() {
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        SectorEntityToken well = RwStory.getWell();
        if (player == null || well == null) return null;
        CampaignFleetAPI f = Global.getFactory().createEmptyFleet(RwStory.FACTION, "Remnant Drone", true);
        f.setNoFactionInName(true);
        addShip(f, RwStory.random.nextBoolean() ? "glimmer_Support" : "lumen_Standard", "glimmer_Hull");
        if (f.getFleetData().getNumMembers() == 0) return null;
        f.getFleetData().setSyncNeeded();
        f.getFleetData().syncIfNeeded();
        makeQuiet(f, "drifter");
        place(f, player, 1600f + RwStory.random.nextFloat() * 800f);
        f.addAssignment(FleetAssignment.GO_TO_LOCATION, well, 200f, "drifting");
        mem().set(K_DRIFTER, f);
        return f;
    }

    // ---------------------------------------------------------------- after the lesson: echoes

    /** A quiet one that matches the player's course for a while, then leaves. */
    static CampaignFleetAPI spawnEcho() {
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        if (player == null) return null;
        despawn(K_ECHO);
        CampaignFleetAPI f = Global.getFactory().createEmptyFleet(RwStory.FACTION, "Quiet One", true);
        f.setNoFactionInName(true);
        addShip(f, "glimmer_Support", "glimmer_Hull");
        if (f.getFleetData().getNumMembers() == 0) return null;
        f.getFleetData().setSyncNeeded();
        f.getFleetData().syncIfNeeded();
        makeQuiet(f, "echo");
        place(f, player, 1800f);
        f.addAssignment(FleetAssignment.FOLLOW, player, 2f + RwStory.random.nextFloat() * 2f, "keeping pace");
        SectorEntityToken away = player.getContainingLocation().createToken(
            Misc.getPointAtRadius(player.getLocation(), 8000f, RwStory.random));
        f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN, away, 20f, "leaving");
        mem().set(K_ECHO, f);
        return f;
    }

    // ---------------------------------------------------------------- stage 4: the lesson

    static CampaignFleetAPI spawnWild() {
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        StarSystemAPI fold = RwStory.getFold();
        if (player == null || fold == null) return null;
        despawn(K_WILD);
        float pts = clamp(playerFP() * 0.44f, 32f, 208f);
        CampaignFleetAPI f = generate(Factions.REMNANTS, FleetTypes.PATROL_MEDIUM, pts, fold, true);
        if (f == null) return null;
        f.setName("Wild Remnant Ordo");
        f.setNoFactionInName(true);
        makeFighting(f, true);
        f.getMemoryWithoutUpdate().set(F_KIND, "wild");
        // it fights to the last, and its cores don't drop (they would hand the player the next step)
        f.getMemoryWithoutUpdate().set(MemFlags.FLEET_FIGHT_TO_THE_LAST, true);
        // like vanilla Remnants: no retreating in battle, no disengaging after it
        f.getMemoryWithoutUpdate().set(MemFlags.FLEET_INTERACTION_DIALOG_CONFIG_OVERRIDE_GEN, new NoRetreatConfigGen());
        updateRecovery(f);
        noCoreDrops(f);
        mem().set(K_WILD_START_FP, (float) f.getFleetPoints());
        place(f, player, 2600f);
        f.addAssignment(FleetAssignment.INTERCEPT, player, 1000f, "hunting");
        mem().set(K_WILD, f);
        return f;
    }

    /**
     * The encounter settings for a fleet that must fight to the end, as vanilla gives its Remnant stations: it always
     * stands and fights, and in battle its ships never retreat. Saved with the fleet, so it has no fields.
     */
    public static class NoRetreatConfigGen implements FleetInteractionDialogPluginImpl.FIDConfigGen {
        public FleetInteractionDialogPluginImpl.FIDConfig createConfig() {
            CampaignFleetAPI wild = get(K_WILD);
            if (alive(wild)) updateRecovery(wild);
            FleetInteractionDialogPluginImpl.FIDConfig config = new FleetInteractionDialogPluginImpl.FIDConfig();
            config.alwaysAttackVsAttack = true;
            config.showTransponderStatus = false;
            config.delegate = new FleetInteractionDialogPluginImpl.BaseFIDDelegate() {
                @Override
                public void battleContextCreated(InteractionDialogAPI dialog, BattleCreationContext bcc) {
                    bcc.aiRetreatAllowed = false;
                }
            };
            return config;
        }
    }

    /** As vanilla: automated ships can only be recovered by a player with the Automated Ships skill. */
    static void updateRecovery(CampaignFleetAPI f) {
        boolean skill = Global.getSector().getPlayerStats().getSkillLevel(Skills.AUTOMATED_SHIPS) > 0;
        if (skill) f.getMemoryWithoutUpdate().unset(MemFlags.MEMORY_KEY_NO_SHIP_RECOVERY);
        else f.getMemoryWithoutUpdate().set(MemFlags.MEMORY_KEY_NO_SHIP_RECOVERY, true);
    }

    // ---------------------------------------------------------------- the blacksite picket

    static final String K_PICKET = "$rw_picketFleet";

    /**
     * Kessane's picket over the blacksite: Tri-Tachyon, half the player's fleet points (60 to 200), holding orbit. It
     * only fights if the player forces the issue, and it carries no reputation cost: officially, it isn't there.
     */
    static CampaignFleetAPI spawnPicket(PlanetAPI planet) {
        float pts = clamp(playerFP() * 0.5f, 60f, 200f);
        CampaignFleetAPI f = generate(Factions.TRITACHYON, FleetTypes.PATROL_MEDIUM, pts, planet.getContainingLocation(), false);
        if (f == null) return null;
        f.setName("Directive Picket");
        f.setNoFactionInName(true);
        MemoryAPI fm = f.getMemoryWithoutUpdate();
        fm.set(MemFlags.MEMORY_KEY_NO_REP_IMPACT, true);
        fm.set(MemFlags.MEMORY_KEY_FLEET_DO_NOT_GET_SIDETRACKED, true);
        fm.set(MemFlags.FLEET_FIGHT_TO_THE_LAST, true);
        keepPicketCalm(f);
        planet.getContainingLocation().addEntity(f);
        Vector2f p = Misc.getPointAtRadius(planet.getLocation(), planet.getRadius() + 400f, RwStory.random);
        f.setLocation(p.x, p.y);
        f.addAssignment(FleetAssignment.ORBIT_PASSIVE, planet, 1000000f, "holding orbit");
        mem().set(K_PICKET, f);
        return f;
    }

    private static final String PICKET_CALM = "rw_picketCalm";
    private static final String F_PICKET_FORCED = "$rw_picketForced";

    /**
     * 11 Dec, author: the picket holds fire until the player chooses to force past it, whatever the player's standing
     * with Tri-Tachyon. Before this, a player already hostile to Tri-Tachyon was attacked on approach, which took away
     * the sneak option. Called on spawn and every story tick (so a picket from an older save is calmed too).
     */
    static void keepPicketCalm(CampaignFleetAPI f) {
        if (!alive(f) || f.getMemoryWithoutUpdate().getBoolean(F_PICKET_FORCED)) return;
        Misc.setFlagWithReason(f.getMemoryWithoutUpdate(), MemFlags.MEMORY_KEY_MAKE_NON_HOSTILE, PICKET_CALM, true, -1f);
    }

    static void keepPicketCalm() { keepPicketCalm(get(K_PICKET)); }

    /** "Force your way past the picket": it turns on the player. */
    static void picketHostile() {
        CampaignFleetAPI f = get(K_PICKET);
        if (!alive(f)) return;
        MemoryAPI fm = f.getMemoryWithoutUpdate();
        fm.set(F_PICKET_FORCED, true);
        Misc.setFlagWithReason(fm, MemFlags.MEMORY_KEY_MAKE_NON_HOSTILE, PICKET_CALM, false, 0f);
        fm.unset(MemFlags.MEMORY_KEY_MAKE_NON_HOSTILE);
        fm.set(MemFlags.MEMORY_KEY_MAKE_HOSTILE, true);
        fm.set(MemFlags.MEMORY_KEY_MAKE_AGGRESSIVE, true);
        f.clearAssignments();
        f.addAssignment(FleetAssignment.INTERCEPT, Global.getSector().getPlayerFleet(), 1000f, "defending the blacksite");
    }

    // ---------------------------------------------------------------- stage 9: the Bellwether

    static final String K_BELLWETHER = "$rw_bellwetherFleet";
    static final String K_BELLWETHER_DEAD = "$rw_bellwetherDead";

    /**
     * BRIDLE's old flagship: a Radiant with an alpha core, and an escort that scales with the player's fleet (50% of the
     * player's fleet points, 60 to 240). It patrols a dead system and fights anything that comes.
     */
    static CampaignFleetAPI spawnBellwether() {
        StarSystemAPI sys = RwStory.pickBellwetherSystem();
        if (sys == null) return null;
        float pts = clamp(playerFP() * 0.5f, 60f, 240f);
        CampaignFleetAPI f = generate(Factions.REMNANTS, FleetTypes.PATROL_LARGE, pts, sys, true);
        if (f == null) f = Global.getFactory().createEmptyFleet(Factions.REMNANTS, "Bellwether", true);
        String variant = Global.getSettings().doesVariantExist("radiant_Standard") ? "radiant_Standard" : "radiant_Hull";
        FleetMemberAPI flag = f.getFleetData().addFleetMember(variant);
        if (flag == null) return null;
        flag.setShipName("Bellwether");
        try {
            com.fs.starfarer.api.characters.PersonAPI core = Misc.getAICoreOfficerPlugin(
                com.fs.starfarer.api.impl.campaign.ids.Commodities.ALPHA_CORE).createPerson(
                com.fs.starfarer.api.impl.campaign.ids.Commodities.ALPHA_CORE, Factions.REMNANTS, RwStory.random);
            flag.setCaptain(core);
            f.setCommander(core);
        } catch (Throwable t) {
            Global.getLogger(RwFleets.class).warn("The Red Well: no alpha core for the Bellwether: " + t);
        }
        f.getFleetData().setFlagship(flag);
        for (FleetMemberAPI m : f.getFleetData().getMembersListCopy()) {
            m.getRepairTracker().setCR(m.getRepairTracker().getMaxCR());
        }
        f.getFleetData().sort();
        f.getFleetData().setSyncNeeded();
        f.getFleetData().syncIfNeeded();
        f.setName("Bellwether");
        f.setNoFactionInName(true);
        makeFighting(f, true);
        f.getMemoryWithoutUpdate().set(F_KIND, "bellwether");
        f.getMemoryWithoutUpdate().set(MemFlags.MEMORY_KEY_NO_SHIP_RECOVERY, true);
        // it never went quiet, and it never runs: no retreating in battle, no disengaging after it
        f.getMemoryWithoutUpdate().set(MemFlags.FLEET_FIGHT_TO_THE_LAST, true);
        f.getMemoryWithoutUpdate().set(MemFlags.FLEET_INTERACTION_DIALOG_CONFIG_OVERRIDE_GEN, new NoRetreatConfigGen());
        sys.addEntity(f);
        Vector2f at = Misc.getPointAtRadius(sys.getCenter().getLocation(), 2500f + RwStory.random.nextFloat() * 2500f,
            RwStory.random);
        f.setLocation(at.x, at.y);
        f.addAssignment(FleetAssignment.PATROL_SYSTEM, sys.getCenter(), 1000000f, "calling");
        mem().set(K_BELLWETHER, f);
        return f;
    }

    // ---------------------------------------------------------------- stage 10: the Directive's scout

    static CampaignFleetAPI spawnScout() {
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        CampaignFleetAPI f = Global.getFactory().createEmptyFleet(Factions.TRITACHYON, "Unidentified Fleet", true);
        f.setNoFactionInName(true);
        addShip(f, "aurora_Balanced", "aurora_Hull");
        addShip(f, "medusa_Attack", "medusa_Hull");
        addShip(f, "tempest_Attack", "tempest_Hull");
        if (f.getFleetData().getNumMembers() == 0) return null;
        f.setCommander(RwStory.getDirector());
        if (f.getFlagship() != null) f.getFlagship().setCaptain(RwStory.getDirector());
        f.getFleetData().setSyncNeeded();
        f.getFleetData().syncIfNeeded();
        makeQuiet(f, "scout");
        f.setTransponderOn(false);
        place(f, player, 1500f);
        mem().set(K_SCOUT, f);
        setTalker(f, "scout");
        return f;
    }

    // ---------------------------------------------------------------- stage 9: the siege

    static List<CampaignFleetAPI> directive() { return list(K_DIRECTIVE); }

    /** Two Directive task forces, through the well behind the player. They wait for the player's answer. */
    static void spawnDirective() {
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        StarSystemAPI fold = RwStory.getFold();
        if (player == null || fold == null) return;
        List<CampaignFleetAPI> list = directive();
        list.clear();
        float pts = clamp(playerFP() * 0.6f, 80f, 300f);
        for (int i = 0; i < 2; i++) {
            CampaignFleetAPI f = generate(Factions.TRITACHYON, FleetTypes.TASK_FORCE, pts, fold, false);
            if (f == null) continue;
            f.setName("Recovery Directive");
            f.setNoFactionInName(true);
            f.setTransponderOn(false);
            if (i == 0) {
                f.setCommander(RwStory.getDirector());
                if (f.getFlagship() != null) f.getFlagship().setCaptain(RwStory.getDirector());
            }
            makeQuiet(f, "directive");
            place(f, player, 1700f + i * 400f);
            f.addAssignment(FleetAssignment.HOLD, f.getContainingLocation().createToken(f.getLocation()), 1000f, "holding");
            list.add(f);
        }
        if (!list.isEmpty()) setTalker(list.get(0), "siege");
    }

    /** The player said "defend": the Directive turns on the player, and the herd fights beside them. */
    static void siegeDefend() {
        Global.getSector().getFaction(RwStory.FACTION).setRelationship(Factions.TRITACHYON, -1f);
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        List<CampaignFleetAPI> dir = directive();
        for (CampaignFleetAPI f : dir) {
            if (!alive(f)) continue;
            makeFighting(f, true);
            f.clearAssignments();
            f.addAssignment(FleetAssignment.INTERCEPT, player, 1000f, "attacking");
        }
        int i = 0;
        for (CampaignFleetAPI f : herd()) {
            if (!alive(f) || dir.isEmpty()) continue;
            makeFighting(f, false);
            f.getMemoryWithoutUpdate().set(F_KIND, "herd");
            f.clearAssignments();
            CampaignFleetAPI target = dir.get(i++ % dir.size());
            f.addAssignment(FleetAssignment.INTERCEPT, target, 1000f, "defending the Tether");
        }
    }

    /** The player said "help": the herd turns on the player, and the Directive fights beside them. */
    static void siegeHelp() {
        Global.getSector().getFaction(RwStory.FACTION).setRelationship(Factions.TRITACHYON, -1f);
        Global.getSector().getFaction(RwStory.FACTION).setRelationship(Factions.PLAYER, -0.8f);
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        List<CampaignFleetAPI> herd = new ArrayList<CampaignFleetAPI>();
        for (CampaignFleetAPI f : herd()) if (alive(f)) herd.add(f);
        for (CampaignFleetAPI f : herd) {
            makeFighting(f, true);
            f.getMemoryWithoutUpdate().set(F_KIND, "herd");
            f.clearAssignments();
            f.addAssignment(FleetAssignment.INTERCEPT, player, 1000f, "defending the Tether");
        }
        int i = 0;
        for (CampaignFleetAPI f : directive()) {
            if (!alive(f) || herd.isEmpty()) continue;
            makeFighting(f, false);
            f.clearAssignments();
            f.addAssignment(FleetAssignment.INTERCEPT, herd.get(i++ % herd.size()), 1000f, "attacking");
        }
    }

    /** The living herd fleets. */
    static List<CampaignFleetAPI> aliveHerd() {
        List<CampaignFleetAPI> out = new ArrayList<CampaignFleetAPI>();
        for (CampaignFleetAPI f : herd()) if (alive(f)) out.add(f);
        return out;
    }

    /** The living Directive fleets. */
    static List<CampaignFleetAPI> aliveDirective() {
        List<CampaignFleetAPI> out = new ArrayList<CampaignFleetAPI>();
        for (CampaignFleetAPI f : directive()) if (alive(f)) out.add(f);
        return out;
    }

    /**
     * The whole siege as one battle: every herd fleet on one side, every Directive fleet on the other, all gathered
     * around the player so nobody has to fly across the Fold to get there. Returns the fleet for the player to engage
     * (the other side's lead); the game puts the player on the side that isn't hostile to them. Call after siegeDefend
     * or siegeHelp, which set who is hostile to whom.
     */
    static CampaignFleetAPI startSiegeBattle(boolean defend) {
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        List<CampaignFleetAPI> herd = aliveHerd();
        List<CampaignFleetAPI> dir = aliveDirective();
        if (player == null || herd.isEmpty() || dir.isEmpty()) return null;
        // balance: defending, the herd flies gamma cores and the Directive is reinforced to make it a fight;
        // siding with Tri-Tachyon, the herd flies alpha cores. The herd's cores never drop either way.
        for (CampaignFleetAPI f : herd) noCoreDrops(f);
        if (defend) {
            setCores(herd, Commodities.GAMMA_CORE);
            float herdFP = 0f;
            for (CampaignFleetAPI f : herd) herdFP += f.getFleetPoints();
            reinforceDirective(herdFP + playerFP() * SIEGE_PLAYER_SHARE, player);
            dir = aliveDirective();
        } else {
            setCores(herd, Commodities.ALPHA_CORE);
        }
        int i = 0;
        for (CampaignFleetAPI f : herd) gather(f, player, 350f + 120f * (i++));
        i = 0;
        for (CampaignFleetAPI f : dir) gather(f, player, 450f + 150f * (i++));
        for (CampaignFleetAPI f : herd) f.inflateIfNeeded();
        for (CampaignFleetAPI f : dir) f.inflateIfNeeded();

        BattleAPI b = Global.getFactory().createBattle(herd.get(0), dir.get(0));
        BattleAPI.BattleSide hs = b.getSideOne().contains(herd.get(0)) ? BattleAPI.BattleSide.ONE : BattleAPI.BattleSide.TWO;
        BattleAPI.BattleSide ds = hs == BattleAPI.BattleSide.ONE ? BattleAPI.BattleSide.TWO : BattleAPI.BattleSide.ONE;
        for (int k = 1; k < herd.size(); k++) b.join(herd.get(k), hs);
        for (int k = 1; k < dir.size(); k++) b.join(dir.get(k), ds);
        return defend ? dir.get(0) : herd.get(0);
    }

    /** Defending: the Directive's total is the herd's fleet points plus this share of the player's. */
    static final float SIEGE_PLAYER_SHARE = 0.7f;
    static final float SIEGE_MAX_DIRECTIVE_FP = 1000f;

    /** Every ship in these fleets gets an AI core captain of this kind (the herd, at the siege). */
    private static void setCores(List<CampaignFleetAPI> fleets, String coreId) {
        for (CampaignFleetAPI f : fleets) {
            for (FleetMemberAPI m : f.getFleetData().getMembersListCopy()) {
                if (m.isFighterWing()) continue;
                m.setCaptain(Misc.getAICoreOfficerPlugin(coreId).createPerson(coreId, Factions.REMNANTS, RwStory.random));
            }
            if (f.getFlagship() != null) f.setCommander(f.getFlagship().getCaptain());
            f.getFleetData().setSyncNeeded();
            f.getFleetData().syncIfNeeded();
        }
    }

    /** More Directive task forces through the well, until its total reaches target (capped), hostile like the rest. */
    private static void reinforceDirective(float target, CampaignFleetAPI player) {
        target = Math.min(target, SIEGE_MAX_DIRECTIVE_FP);
        float total = 0f;
        for (CampaignFleetAPI f : aliveDirective()) total += f.getFleetPoints();
        List<CampaignFleetAPI> list = directive();
        for (int n = 0; n < 3 && total < target - 40f; n++) {
            float pts = Math.max(60f, Math.min(300f, target - total));
            CampaignFleetAPI f = generate(Factions.TRITACHYON, FleetTypes.TASK_FORCE, pts, RwStory.getFold(), false);
            if (f == null) break;
            f.setName("Recovery Directive");
            f.setNoFactionInName(true);
            f.setTransponderOn(false);
            place(f, player, 600f);
            makeFighting(f, true);
            f.addAssignment(FleetAssignment.INTERCEPT, player, 1000f, "attacking");
            list.add(f);
            total += f.getFleetPoints();
        }
    }

    /** Moves a fleet next to the player, in the same system. */
    private static void gather(CampaignFleetAPI f, CampaignFleetAPI player, float dist) {
        if (f.getContainingLocation() != player.getContainingLocation()) return;
        Vector2f p = Misc.getPointAtRadius(player.getLocation(), dist, RwStory.random);
        f.setLocation(p.x, p.y);
    }

    /** A stand-in fleet for the pre-battle screen: copies of the ships of the given fleets, so nothing real moves. */
    static CampaignFleetAPI displayFleet(String faction, String name, List<CampaignFleetAPI> from) {
        CampaignFleetAPI out = Global.getFactory().createEmptyFleet(faction, name, true);
        for (CampaignFleetAPI f : from) {
            f.inflateIfNeeded();
            for (FleetMemberAPI m : f.getFleetData().getMembersListCopy()) {
                FleetMemberAPI c = Global.getFactory().createFleetMember(FleetMemberType.SHIP, m.getVariant());
                c.setShipName(m.getShipName());
                out.getFleetData().addFleetMember(c);
                c.getRepairTracker().setCR(m.getRepairTracker().getCR());
            }
        }
        return out;
    }

    /** The player stood aside, or left: the herd drives the Directive off out of sight. */
    static void siegeResolveOffscreen() {
        for (CampaignFleetAPI f : directive()) if (f != null && f.isAlive()) f.despawn();
        directive().clear();
        // the herd pays for it: one formation is gone
        for (CampaignFleetAPI f : herd()) {
            if (alive(f)) { f.despawn(); break; }
        }
        calmHerd();
    }

    /** After the siege, whatever is left of the herd goes quiet again. */
    static void calmHerd() {
        SectorEntityToken tether = RwStory.getTether();
        Global.getSector().getFaction(RwStory.FACTION).setRelationship(Factions.TRITACHYON, 0f);
        for (CampaignFleetAPI f : herd()) {
            if (!alive(f)) continue;
            makeQuiet(f, "herd");
            if (tether != null) herdOrbit(f, tether);
        }
    }

    /** Removes the Directive fleets that are left (after the siege). */
    static void clearDirective() {
        for (CampaignFleetAPI f : directive()) {
            if (f != null && f.isAlive()) sendAway(f);
        }
        directive().clear();
    }
}
