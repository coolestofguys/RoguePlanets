package roguePlanets.first;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CampaignUIAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.FullName;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.WarningBeaconEntityPlugin;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.plugins.SurveyPlugin;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;

/**
 * "The First": saved state and world-building for the Pathfinder storyline. Everything lives in sector memory under
 * the $tf_ prefix, apart from the Afterlight story ($afl_). Nothing is placed at new-game generation: each piece is
 * spawned when the story reaches it, so the storyline works in existing saves.
 *
 * Stages:
 *   0 nothing yet
 *   1 the player has surveyed one of the mod's rare worlds; the Primacy Marker is waiting to appear
 *   2 the Primacy Marker is in orbit: go and listen to it
 *   3 the Pathfinder Relay is placed: go and open it
 *   4 the relay is open; the Envoy will come to issue its challenge
 *   5 the race is on (and, after it, the Ledger meeting)
 *   6 the unknown marker is placed: go and see it
 *   7 the unknown marker has been seen; the Envoy will come for the answer
 *   8 the storyline is over
 */
public class FirstStory {

    public static final int S_NONE = 0;
    public static final int S_PENDING = 1;
    public static final int S_MARKER = 2;
    public static final int S_RELAY = 3;
    public static final int S_CHALLENGE = 4;
    public static final int S_RACE = 5;
    public static final int S_OTHER = 6;
    public static final int S_FINAL = 7;
    public static final int S_DONE = 8;

    // ---- memory keys (all $tf_)
    static final String K_STAGE = "$tf_stage";
    static final String K_STAMP = "$tf_stageStamp";
    static final String K_FIRST_PLANET = "$tf_firstPlanet";
    static final String K_MARKER = "$tf_marker";
    static final String K_RELAY = "$tf_relay";
    static final String K_RACE_TARGET = "$tf_raceTarget";
    static final String K_RACE_STAMP = "$tf_raceStamp";
    static final String K_RACE_ETA = "$tf_raceEta";
    static final String K_RACE_RESULT = "$tf_raceResult";   // "won" or "lost"
    static final String K_RACE_MARGIN = "$tf_raceMargin";   // days between the two arrivals
    static final String K_OTHER_PLANET = "$tf_otherPlanet";
    static final String K_OTHER = "$tf_other";
    static final String K_PERSON = "$tf_person";
    static final String K_INTEL = "$tf_intel";
    static final String K_ENDING = "$tf_ending";
    static final String K_DONE_STAMP = "$tf_doneStamp";
    static final String K_SKIP = "$tf_skipWaits";
    static final String K_CHARTED = "$tf_chartedWorlds";

    /** How many worlds the Pathfinders' charts fully survey in the "truth" ending (balanced at one Class V world). */
    public static final int CHARTED_WORLDS = 1;

    // ---- entity memory keys (on the story's own entities and the Envoy fleet)
    public static final String E_ENTITY = "$tf_entity";
    public static final String E_KIND = "$tf_kind";
    public static final String E_ENVOY = "$tf_envoy";

    // ---- custom entity types (data/config/custom_entities.json)
    public static final String TYPE_MARKER = "tf_primacy_marker";
    public static final String TYPE_RELAY = "tf_pathfinder_relay";
    public static final String TYPE_UNKNOWN = "tf_unknown_marker";

    /** The mod's own rare world types. Surveying one of these is what starts the story. */
    public static final String[] RARE_TYPES = {
        "nocturnal", "eden_world", "hadean_world", "sundered", "snowball", "halite", "chthonian", "subbrown_dwarf",
        "tar_world", "tempest_world"
    };

    public static final Color PATHFINDER_COLOR = new Color(235, 205, 135);
    public static final Color UNKNOWN_COLOR = new Color(175, 235, 220);

    /** Its own Random, used only for picking places and faces (never shared with other rolls). */
    static final Random random = new Random();

    public static MemoryAPI mem() {
        return Global.getSector().getMemoryWithoutUpdate();
    }

    // ---------------------------------------------------------------- stage

    public static int getStage() { return mem().getInt(K_STAGE); }

    public static void setStage(int stage) {
        mem().set(K_STAGE, stage);
        mem().set(K_STAMP, Global.getSector().getClock().getTimestamp());
        mem().unset(K_SKIP);
        FirstIntel.refresh();
    }

    public static float daysInStage() {
        if (mem().contains(K_SKIP)) return 9999f;
        if (!mem().contains(K_STAMP)) return 0f;
        return Global.getSector().getClock().getElapsedDaysSince(mem().getLong(K_STAMP));
    }

    public static boolean isOver() { return getStage() >= S_DONE; }

    /**
     * Testing aid (console: runcode roguePlanets.first.FirstStory.skipWaits()). The next waiting period is treated as
     * already over. It clears itself the next time the stage changes.
     */
    public static void skipWaits() {
        mem().set(K_SKIP, true);
    }

    // ---------------------------------------------------------------- the story's places

    public static PlanetAPI getFirstPlanet() { return (PlanetAPI) mem().get(K_FIRST_PLANET); }
    public static SectorEntityToken getMarker() { return (SectorEntityToken) mem().get(K_MARKER); }
    public static SectorEntityToken getRelay() { return (SectorEntityToken) mem().get(K_RELAY); }
    public static PlanetAPI getRaceTarget() { return (PlanetAPI) mem().get(K_RACE_TARGET); }
    public static PlanetAPI getOtherPlanet() { return (PlanetAPI) mem().get(K_OTHER_PLANET); }
    public static SectorEntityToken getOther() { return (SectorEntityToken) mem().get(K_OTHER); }
    public static String getRaceResult() { String s = mem().getString(K_RACE_RESULT); return s == null ? "" : s; }
    public static String getEnding() { String s = mem().getString(K_ENDING); return s == null ? "" : s; }

    public static boolean isRareType(PlanetAPI planet) {
        if (planet == null) return false;
        String type = planet.getTypeId();
        for (String t : RARE_TYPES) if (t.equals(type)) return true;
        return false;
    }

    public static String systemName(SectorEntityToken e) {
        if (e == null || e.getStarSystem() == null) return "an uncharted";
        return e.getStarSystem().getBaseName();
    }

    /** "a snowball world" style text for a planet. */
    public static String worldKind(PlanetAPI planet) {
        if (planet == null) return "world";
        String s = planet.getTypeNameWithLowerCaseWorld();
        return s == null ? "world" : s.toLowerCase();
    }

    // ---------------------------------------------------------------- the Pathfinder

    /** The Envoy's commander. Made once and kept, so the same face speaks every time. */
    public static PersonAPI getPathfinder() {
        PersonAPI p = (PersonAPI) mem().get(K_PERSON);
        if (p != null) return p;
        p = Global.getSector().getFaction(Factions.INDEPENDENT).createRandomPerson(random);
        boolean female = p.getGender() == FullName.Gender.FEMALE;
        p.setName(new FullName(female ? "Maren" : "Tobin", "Oduya", p.getGender()));
        p.setFaction(Factions.NEUTRAL);
        mem().set(K_PERSON, p);
        return p;
    }

    public static String pfName() { return "Pathfinder " + getPathfinder().getName().getLast(); }
    public static String heShe() { return getPathfinder().getGender() == FullName.Gender.FEMALE ? "she" : "he"; }
    public static String hisHer() { return getPathfinder().getGender() == FullName.Gender.FEMALE ? "her" : "his"; }
    public static String himHer() { return getPathfinder().getGender() == FullName.Gender.FEMALE ? "her" : "him"; }

    // ---------------------------------------------------------------- quiet moments

    /** No dialog or menu open, no battle, no jump in progress and no hostile fleet within the given distance. */
    public static boolean isQuietMoment(float hostileRadius) {
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        if (player == null || player.getContainingLocation() == null) return false;
        CampaignUIAPI ui = Global.getSector().getCampaignUI();
        if (ui.isShowingDialog() || ui.isShowingMenu()) return false;
        if (player.getBattle() != null || player.isInHyperspaceTransition()) return false;
        if (hostileRadius <= 0f) return true;
        for (CampaignFleetAPI f : player.getContainingLocation().getFleets()) {
            if (f == player) continue;
            if (f.isHostileTo(player) && Misc.getDistance(f, player) < hostileRadius) return false;
        }
        return true;
    }

    // ---------------------------------------------------------------- picking places

    /**
     * A system the story may use: reachable, nobody living there, and not one of the places that belong to something
     * else (hidden or abyssal systems, the core, special or Remnant systems, the Violet Dwarf).
     */
    public static boolean isOpenSystem(StarSystemAPI s) {
        if (s == null || s.getHyperspaceAnchor() == null) return false;
        if (s.hasTag(Tags.THEME_HIDDEN) || s.hasTag(Tags.SYSTEM_CUT_OFF_FROM_HYPER) || s.hasTag(Tags.SYSTEM_ABYSSAL)
            || s.hasTag(Tags.THEME_CORE) || s.hasTag(Tags.THEME_SPECIAL)) return false;
        for (String t : s.getTags()) if (t.startsWith(Tags.THEME_REMNANT)) return false;
        if (s.getStar() != null && "star_violet".equals(s.getStar().getTypeId())) return false;
        if (s.getMemoryWithoutUpdate().getBoolean("$nex_do_not_colonize")) return false;
        return Misc.getMarketsInLocation(s).isEmpty();
    }

    private static float distLY(Vector2f from, StarSystemAPI s) {
        return Misc.getDistanceLY(from, s.getLocation());
    }

    /** How far a system lies from the middle of the sector, in light-years (further out is more "frontier"). */
    private static float fringe(StarSystemAPI s) {
        return Misc.getDistanceLY(new Vector2f(), s.getLocation());
    }

    /** A dead system for the relay, between minLY and maxLY away, leaning toward the frontier. */
    static StarSystemAPI pickRelaySystem(Vector2f from, Set<LocationAPI> exclude) {
        float[][] ranges = {{6f, 18f}, {3f, 30f}, {0f, 99999f}};
        for (float[] r : ranges) {
            WeightedRandomPicker<StarSystemAPI> picker = new WeightedRandomPicker<StarSystemAPI>(random);
            for (StarSystemAPI s : Global.getSector().getStarSystems()) {
                if (!isOpenSystem(s) || exclude.contains(s)) continue;
                float d = distLY(from, s);
                if (d < r[0] || d > r[1]) continue;
                picker.add(s, 1f + fringe(s) / 10f);
            }
            if (!picker.isEmpty()) return picker.pick();
        }
        return null;
    }

    /** A world for the race: unsurveyed if possible, and preferably a Snowball or Halite world. */
    static PlanetAPI pickRaceTarget(Vector2f from, Set<LocationAPI> exclude) {
        float[][] ranges = {{6f, 14f}, {3f, 25f}, {0f, 99999f}};
        for (int pass = 0; pass < 2; pass++) { // first pass needs an unsurveyed world, second takes any
            for (float[] r : ranges) {
                WeightedRandomPicker<PlanetAPI> picker = new WeightedRandomPicker<PlanetAPI>(random);
                for (StarSystemAPI s : Global.getSector().getStarSystems()) {
                    if (!isOpenSystem(s) || exclude.contains(s)) continue;
                    float d = distLY(from, s);
                    if (d < r[0] || d > r[1]) continue;
                    for (PlanetAPI p : s.getPlanets()) {
                        if (p.isStar()) continue;
                        MarketAPI m = p.getMarket();
                        boolean unsurveyed = m == null || m.getSurveyLevel() != MarketAPI.SurveyLevel.FULL;
                        if (pass == 0 && !unsurveyed) continue;
                        String t = p.getTypeId();
                        float w = 1f;
                        if ("snowball".equals(t) || "halite".equals(t)) w = 12f;
                        else if (isRareType(p)) w = 5f;
                        picker.add(p, w);
                    }
                }
                if (!picker.isEmpty()) return picker.pick();
            }
        }
        return null;
    }

    /** The world in the oldest Ledger entry: a Sundered world if there is one, else the nearest thing to it. */
    static PlanetAPI pickOtherPlanet(Vector2f from, Set<LocationAPI> exclude) {
        String[][] tiers = {{"sundered"}, {"chthonian"}, {"hadean_world"}, null};
        for (String[] tier : tiers) {
            for (float minLY : new float[] {6f, 0f}) {
                WeightedRandomPicker<PlanetAPI> picker = new WeightedRandomPicker<PlanetAPI>(random);
                for (StarSystemAPI s : Global.getSector().getStarSystems()) {
                    if (!isOpenSystem(s) || exclude.contains(s)) continue;
                    if (distLY(from, s) < minLY) continue;
                    for (PlanetAPI p : s.getPlanets()) {
                        if (p.isStar() || p.isGasGiant()) continue;
                        String t = p.getTypeId() == null ? "" : p.getTypeId();
                        boolean ok;
                        if (tier != null) {
                            ok = false;
                            for (String want : tier) if (want.equals(t)) ok = true;
                        } else {
                            ok = t.contains("barren") || t.contains("rocky") || t.contains("irradiated") || t.contains("lava");
                        }
                        if (ok) picker.add(p, 1f + fringe(s) / 10f);
                    }
                }
                if (!picker.isEmpty()) return picker.pick();
            }
        }
        return null;
    }

    static Set<LocationAPI> usedLocations() {
        Set<LocationAPI> set = new HashSet<LocationAPI>();
        SectorEntityToken[] es = {getFirstPlanet(), getRelay(), getRaceTarget(), getOtherPlanet()};
        for (SectorEntityToken e : es) if (e != null && e.getContainingLocation() != null) set.add(e.getContainingLocation());
        return set;
    }

    // ---------------------------------------------------------------- spawning

    private static void tagEntity(SectorEntityToken e, String kind) {
        e.getMemoryWithoutUpdate().set(E_ENTITY, true);
        e.getMemoryWithoutUpdate().set(E_KIND, kind);
        e.setDiscoverable(false);
    }

    /** Stage 2: the Primacy Marker appears in orbit around the world the player surveyed. */
    static SectorEntityToken spawnMarker(PlanetAPI planet) {
        LocationAPI loc = planet.getContainingLocation();
        SectorEntityToken m = loc.addCustomEntity(null, "Primacy Marker", TYPE_MARKER, Factions.NEUTRAL);
        m.setCircularOrbitPointingDown(planet, random.nextFloat() * 360f, planet.getRadius() + 160f, 35f);
        tagEntity(m, "marker");
        m.getMemoryWithoutUpdate().set(WarningBeaconEntityPlugin.GLOW_COLOR_KEY, PATHFINDER_COLOR);
        m.getMemoryWithoutUpdate().set(WarningBeaconEntityPlugin.PING_COLOR_KEY, PATHFINDER_COLOR);
        mem().set(K_MARKER, m);
        return m;
    }

    /** Stage 3: the Pathfinder Relay, in a dead system somewhere further out. */
    static SectorEntityToken spawnRelay(StarSystemAPI sys) {
        SectorEntityToken r = sys.addCustomEntity(null, "Pathfinder Relay", TYPE_RELAY, Factions.NEUTRAL);
        PlanetAPI host = null;
        for (PlanetAPI p : sys.getPlanets()) if (!p.isStar()) { host = p; if (random.nextBoolean()) break; }
        if (host != null) {
            r.setCircularOrbitPointingDown(host, random.nextFloat() * 360f, host.getRadius() + 250f, 60f);
        } else {
            r.setCircularOrbitPointingDown(sys.getCenter(), random.nextFloat() * 360f, 3000f + random.nextFloat() * 2000f, 150f);
        }
        tagEntity(r, "relay");
        mem().set(K_RELAY, r);
        return r;
    }

    /** Stage 6: the marker that isn't theirs. */
    static SectorEntityToken spawnUnknown(PlanetAPI planet) {
        LocationAPI loc = planet.getContainingLocation();
        SectorEntityToken m = loc.addCustomEntity(null, "Unknown Marker", TYPE_UNKNOWN, Factions.NEUTRAL);
        m.setCircularOrbitPointingDown(planet, random.nextFloat() * 360f, planet.getRadius() + 70f, 90f);
        tagEntity(m, "unknown");
        m.getMemoryWithoutUpdate().set(WarningBeaconEntityPlugin.GLOW_COLOR_KEY, UNKNOWN_COLOR);
        m.getMemoryWithoutUpdate().set(WarningBeaconEntityPlugin.PING_COLOR_KEY, UNKNOWN_COLOR);
        m.getMemoryWithoutUpdate().set(WarningBeaconEntityPlugin.PING_FREQ_KEY, 0.25f);
        mem().set(K_OTHER, m);
        mem().set(K_OTHER_PLANET, planet);
        return m;
    }

    // ---------------------------------------------------------------- the Corps' charts ("truth" ending)

    /** Systems the charts may cover: anywhere nobody lives that the player can reach (Remnant systems included). */
    private static boolean isChartable(StarSystemAPI s) {
        if (s == null || s.getHyperspaceAnchor() == null) return false;
        if (s.hasTag(Tags.THEME_HIDDEN) || s.hasTag(Tags.SYSTEM_CUT_OFF_FROM_HYPER) || s.hasTag(Tags.SYSTEM_ABYSSAL)) return false;
        if (s.getStar() != null && "star_violet".equals(s.getStar().getTypeId())) return false;
        if (s.getMemoryWithoutUpdate().getBoolean("$nex_do_not_colonize")) return false;
        return Misc.getMarketsInLocation(s).isEmpty();
    }

    /** Unsurveyed worlds whose survey would give the given class of data (the game's own rating). */
    private static List<PlanetAPI> worldsOfClass(SurveyPlugin plugin, String dataClass) {
        List<PlanetAPI> list = new ArrayList<PlanetAPI>();
        for (StarSystemAPI s : Global.getSector().getStarSystems()) {
            if (!isChartable(s)) continue;
            for (PlanetAPI p : s.getPlanets()) {
                if (p.isStar() || p.getMarket() == null) continue;
                if (p.getMarket().getSurveyLevel() == MarketAPI.SurveyLevel.FULL) continue;
                if (dataClass.equals(plugin.getSurveyDataType(p))) list.add(p);
            }
        }
        Collections.shuffle(list, random);
        return list;
    }

    /** Adds worlds to the picks, first only new world types in new systems, then anything left. */
    private static void pickVaried(List<PlanetAPI> from, List<PlanetAPI> picks, int count) {
        for (int pass = 0; pass < 2 && picks.size() < count; pass++) {
            for (PlanetAPI p : from) {
                if (picks.size() >= count) return;
                if (picks.contains(p)) continue;
                if (pass == 0) {
                    boolean repeat = false;
                    for (PlanetAPI q : picks) {
                        if (q.getContainingLocation() == p.getContainingLocation()) repeat = true;
                        if (q.getTypeId() != null && q.getTypeId().equals(p.getTypeId())) repeat = true;
                    }
                    if (repeat) continue;
                }
                picks.add(p);
            }
        }
    }

    /**
     * Fully surveys the best unclaimed worlds in the sector: Class V where possible (varied types, different
     * systems), topped up with Class IV if there aren't enough. Returns the worlds, which are also remembered.
     */
    static List<PlanetAPI> chartBestWorlds(int count) {
        List<PlanetAPI> picks = new ArrayList<PlanetAPI>();
        SurveyPlugin plugin = (SurveyPlugin) Global.getSettings().getNewPluginInstance("surveyPlugin");
        pickVaried(worldsOfClass(plugin, Commodities.SURVEY_DATA_5), picks, count);
        if (picks.size() < count) pickVaried(worldsOfClass(plugin, Commodities.SURVEY_DATA_4), picks, count);
        for (PlanetAPI p : picks) Misc.setFullySurveyed(p.getMarket(), null, false);
        mem().set(K_CHARTED, picks);
        return picks;
    }

    @SuppressWarnings("unchecked")
    public static List<PlanetAPI> getChartedWorlds() {
        Object o = mem().get(K_CHARTED);
        return o instanceof List ? (List<PlanetAPI>) o : new ArrayList<PlanetAPI>();
    }

    // ---------------------------------------------------------------- stage changes

    /** A rare world has just been surveyed. The first one starts the story. */
    static void onRareWorldSurveyed(PlanetAPI planet) {
        if (getStage() != S_NONE) return;
        mem().set(K_FIRST_PLANET, planet);
        setStage(S_PENDING);
        Global.getLogger(FirstStory.class).info("The First: started by the survey of " + planet.getName());
    }

    /** Places the relay after the player has heard the marker. Returns false if nowhere could be found. */
    static boolean placeRelay() {
        SectorEntityToken marker = getMarker();
        Vector2f from = marker != null ? marker.getLocationInHyperspace()
            : Global.getSector().getPlayerFleet().getLocationInHyperspace();
        StarSystemAPI sys = pickRelaySystem(from, usedLocations());
        if (sys == null) return false;
        spawnRelay(sys);
        setStage(S_RELAY);
        return true;
    }

    /** Starts the race to the given world. The Envoy's arrival time is worked out from where the player is now. */
    static void startRace(PlanetAPI target) {
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        float ly = Misc.getDistanceLY(player.getLocationInHyperspace(), target.getLocationInHyperspace());
        float lyPerDay = Misc.getLYPerDayAtBurn(player, FirstEnvoy.ENVOY_BURN);
        float eta = (lyPerDay > 0f ? ly / lyPerDay : 10f) + FirstEnvoy.ENVOY_HEAD_START_DAYS;
        mem().set(K_RACE_TARGET, target);
        mem().set(K_RACE_STAMP, Global.getSector().getClock().getTimestamp());
        mem().set(K_RACE_ETA, eta);
        mem().unset(K_RACE_RESULT);
        setStage(S_RACE);
    }

    static float raceElapsed() {
        if (!mem().contains(K_RACE_STAMP)) return 0f;
        return Global.getSector().getClock().getElapsedDaysSince(mem().getLong(K_RACE_STAMP));
    }

    static float raceEta() { return mem().getFloat(K_RACE_ETA); }

    /** The Envoy's expected arrival, in days since the race began (kept up to date while it flies). */
    static void setRaceEta(float days) { mem().set(K_RACE_ETA, days); }

    static void setRaceResult(String result, float marginDays) {
        mem().set(K_RACE_RESULT, result);
        mem().set(K_RACE_MARGIN, Math.max(0f, marginDays));
        FirstIntel.refresh();
    }

    static float raceMargin() { return mem().getFloat(K_RACE_MARGIN); }

    /** After the Ledger: the oldest entry's world gets its marker. Returns false if nowhere could be found. */
    static boolean placeUnknown() {
        Vector2f from = Global.getSector().getPlayerFleet().getLocationInHyperspace();
        PlanetAPI p = getOtherPlanet();
        if (p == null || !p.isAlive()) p = pickOtherPlanet(from, usedLocations());
        if (p == null) return false;
        spawnUnknown(p);
        setStage(S_OTHER);
        return true;
    }

    /** Picks (and remembers) the oldest entry's world before the Ledger is shown, so the dialogue can name it. */
    static PlanetAPI chooseOtherPlanet() {
        PlanetAPI p = getOtherPlanet();
        if (p != null && p.isAlive()) return p;
        p = pickOtherPlanet(Global.getSector().getPlayerFleet().getLocationInHyperspace(), usedLocations());
        if (p != null) mem().set(K_OTHER_PLANET, p);
        return p;
    }

    static void finish(String ending) {
        mem().set(K_ENDING, ending);
        mem().set(K_DONE_STAMP, Global.getSector().getClock().getTimestamp());
        setStage(S_DONE);
        Global.getLogger(FirstStory.class).info("The First: finished with ending '" + ending + "'");
    }

    static float daysSinceDone() {
        if (!mem().contains(K_DONE_STAMP)) return 0f;
        return Global.getSector().getClock().getElapsedDaysSince(mem().getLong(K_DONE_STAMP));
    }

    /** Every story entity still in the world, for clean-up checks. */
    static boolean alive(SectorEntityToken e) {
        return e != null && e.isAlive() && e.getContainingLocation() != null;
    }
}
