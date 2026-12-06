package roguePlanets.redwell;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CampaignUIAPI;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.NascentGravityWellAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.FullName;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.StarTypes;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.terrain.HyperspaceTerrainPlugin;
import com.fs.starfarer.api.impl.campaign.procgen.NebulaEditor;
import com.fs.starfarer.api.impl.campaign.procgen.StarSystemGenerator;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;

/**
 * "The Red Well": saved state and world-building for the third storyline. Everything lives in sector memory under the
 * $rw_ prefix, apart from the Afterlight ($afl_) and The First ($tf_). The red well and its hidden system are created
 * the first time a save is loaded with this version, so the storyline works in existing saves too.
 *
 * Stages:
 *   0  the well is out there somewhere; nobody has been through it
 *   1  the player is in the Fold for the first time; the Tether will hail them
 *   2  the Handler sent the player away; a quiet courier will find them
 *   3  bring her drugs and a gamma core
 *   4  the lesson: help her break a wild Remnant fleet
 *   5  her second courier: bring her a beta core and 45 drugs
 *   6  the implant's serial points at a Tri-Tachyon derelict: open it
 *   7  a Tri-Tachyon veteran in a bar remembers Project BRIDLE
 *   8  go back and confront her
 *   9  hunt the Bellwether, BRIDLE's flagship: a Radiant that never went quiet
 *   10 the Recovery Directive is following the player: its scout finds them
 *   11 a better way: told about the scout, she remembers BRIDLE's neural dampener; fetch it from the field station
 *   12 the siege: the Directive follows the player through the well
 *   13 the aftermath (she asks for a few days), then Lantern speaks; the final choice
 *   14 the storyline is over
 */
public class RwStory {

    public static final int S_NONE = 0;
    public static final int S_ARRIVED = 1;
    public static final int S_AWAY = 2;
    public static final int S_SUPPLIES = 3;
    public static final int S_LESSON = 4;
    public static final int S_BETA = 5;
    public static final int S_BLACKBOX = 6;
    public static final int S_VETERAN = 7;
    public static final int S_CONFRONT = 8;
    public static final int S_RADIANT = 9;
    public static final int S_FOLLOWED = 10;
    public static final int S_DAMPENER = 11;
    public static final int S_SIEGE = 12;
    public static final int S_LANTERN = 13;
    public static final int S_DONE = 14;

    // ---- endings
    public static final String END_SHELTER = "shelter";  // she stays; the Fold endures (true ending)
    public static final String END_RELEASE = "release";  // she leaves with the player (good ending)
    public static final String END_SEVER = "sever";      // the cores are torn out of the Tether; the herd goes wild
    public static final String END_SOLD = "sold";        // handed to Tri-Tachyon (bad ending)
    public static final String END_LISTEN = "listen";    // the player holds the cable once, and learns to tame (RwTaming)

    // ---- memory keys (all $rw_)
    static final String K_STAGE = "$rw_stage";
    static final String K_STAMP = "$rw_stageStamp";
    static final String K_SKIP = "$rw_skipWaits";
    static final String K_WELL = "$rw_well";
    static final String K_FOLD = "$rw_fold";
    static final String K_TETHER = "$rw_tether";
    static final String K_DERELICT = "$rw_derelict";
    static final String K_STATION = "$rw_fieldStation";
    static final String K_POD_TOLD = "$rw_podTold";         // she told the player about Kessane's escape and the blacksite
    static final String K_BLACKSITE = "$rw_blacksite";       // the planet Kessane went to ground on
    static final String K_KESSANE = "$rw_kessaneFate";       // "spared", "burned", "executed" or "fold"
    static final String K_BETA_ASKED = "$rw_betaAsked";     // her second courier (beta core + 45 drugs) has found the player
    static final String K_DAMPENER = "$rw_hasDampener";     // the player has taken the dampener from the station
    static final String K_AFTERMATH = "$rw_aftermathDone";  // the siege aftermath scene has played
    static final String K_AFTERMATH_LEFT = "$rw_leftAfterAftermath";
    static final String K_AFTERMATH_AT = "$rw_aftermathAt";
    /** Days she asks for after the siege before Lantern speaks. */
    public static final float AFTERMATH_DAYS = 2f;
    static final String K_HANDLER = "$rw_handler";
    static final String K_DIRECTOR = "$rw_director";
    static final String K_INTEL = "$rw_intel";
    static final String K_ENDING = "$rw_ending";
    static final String K_DONE_STAMP = "$rw_doneStamp";
    static final String K_TONE = "$rw_tone";               // first meeting: "quiet" or "threat"
    static final String K_HEARD = "$rw_heardThem";         // confrontation: the player agreed to hear the herd
    static final String K_WILD_PENDING = "$rw_wildPending"; // release / sever: the herd wakes up wild soon
    /** Set when the player is outside the Fold, cleared on every stage change: "she has seen you come and go since". */
    static final String K_LEFT_FOLD = "$rw_leftFoldSinceStage";
    static final String K_LEFT_FOLD_AT = "$rw_leftFoldAt";    // when the player first left the Fold in this stage
    static final String K_TOLD_VET = "$rw_toldVeteran";    // the player told the veteran she is alive
    static final String K_SIEGE_SIDE = "$rw_siegeSide";    // "defend", "help" or "aside"
    static final String K_SIEGE_RESULT = "$rw_siegeResult"; // "defended", "fled", "aside"
    static final String K_SIEGE_STARTED = "$rw_siegeStarted";
    static final String K_WELL_SEEN = "$rw_wellSeen";
    static final String K_SOLD_PAY = "$rw_soldPay";

    // ---- entity memory keys
    public static final String E_ENTITY = "$rw_entity";
    public static final String E_KIND = "$rw_kind";

    // ---- custom entity types (data/config/custom_entities.json)
    public static final String TYPE_TETHER = "rw_tether_station";
    public static final String TYPE_DERELICT = "rw_bridle_derelict";
    public static final String TYPE_STATION = "rw_bridle_station";

    /** The tamed Remnants' own small faction (data/world/factions/rw_fold.faction). */
    public static final String FACTION = "rw_fold";

    public static final Color WELL_COLOR = new Color(255, 40, 35);
    public static final Color HANDLER_COLOR = new Color(235, 175, 170);
    public static final Color LANTERN_COLOR = new Color(255, 80, 65);
    public static final Color DIRECTIVE_COLOR = new Color(170, 210, 255);
    public static final Color VETERAN_COLOR = new Color(205, 205, 170);
    public static final Color FOLD_LIGHT = new Color(255, 95, 85, 255);

    /** Supplies and heavy machinery needed to cut into the derelict's data core. */
    public static final int DERELICT_SUPPLIES = 25;
    public static final int DERELICT_MACHINERY = 15;
    /** What the Handler asks for. */
    public static final int ASK_DRUGS = 30;
    public static final int ASK_GAMMA = 1;
    public static final int ASK_BETA = 1;
    /** What she pays for each delivery: worth the trip out to the Fold (a far survey job pays 60-80k). */
    public static final int PAY_FIRST = 70000;   // 30 drugs and the gamma core
    public static final int PAY_BETA = 70000;    // the beta core
    public static final int[] PAY_DRUGS = {0, 0, 60000, 70000, 80000};   // the 45, 60 and 80

    /** She pays the player: credits added, with the usual gain line. */
    static void pay(RwDialogue d, int credits) {
        Global.getSector().getPlayerFleet().getCargo().getCredits().add(credits);
        com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity.addCreditsGainText(credits,
            d.getDialog().getTextPanel());
    }

    /** Credits Tri-Tachyon pays in the "sold" ending. */
    public static final int SOLD_CREDITS = 350000;
    public static final int BLACKSITE_SNEAK_MARINES = 30;   // a shuttle and a team of marines, running dark
    public static final int BLACKSITE_STORM_MARINES = 90;   // storming the facility once the picket is gone
    public static final int BLACKSITE_SUGGESTED_MARINES = 100; // what the intel entry advises
    public static final int BLACKSITE_STORM_LOSSES = 6;
    public static final int KESSANE_SPARE_CREDITS = 200000; // his discretionary account, for his life
    // sever: the BRIDLE plate. Blackmail Tri-Tachyon for a monthly payment, or expose them for lasting reputation.
    static final String K_SEVER_PLATE = "$rw_severPlate";   // "blackmail" or "expose"
    public static final int SEVER_BLACKMAIL_MONTHLY = 25000;
    public static final float SEVER_EXPOSE_REP = 0.25f;      // at once, with the Hegemony and the Luddic Church
    public static final float SEVER_EXPOSE_TT = -0.5f;       // and Tri-Tachyon will not forgive it
    public static final int SEVER_EXPOSE_REP_PER_MONTH = 1;  // then every month, with both, indefinitely

    /** Its own Random, used only for this storyline (never shared with other rolls). */
    static final Random random = new Random();

    public static MemoryAPI mem() {
        return Global.getSector().getMemoryWithoutUpdate();
    }

    static void log(String s) {
        Global.getLogger(RwStory.class).info("The Red Well: " + s);
    }

    // ---------------------------------------------------------------- stage

    public static int getStage() { return mem().getInt(K_STAGE); }

    public static void setStage(int stage) {
        mem().set(K_STAGE, stage);
        mem().set(K_STAMP, Global.getSector().getClock().getTimestamp());
        mem().unset(K_SKIP);
        mem().unset(K_LEFT_FOLD);
        mem().unset(K_LEFT_FOLD_AT);
        RwIntel.refresh();
        log("stage " + stage);
    }

    public static float daysInStage() {
        if (mem().contains(K_SKIP)) return 9999f;
        if (!mem().contains(K_STAMP)) return 0f;
        return Global.getSector().getClock().getElapsedDaysSince(mem().getLong(K_STAMP));
    }

    /** Days since the player first left the Fold in this stage (0 until they have). */
    public static float daysOutOfFold() {
        if (mem().contains(K_SKIP)) return 9999f;
        if (!mem().contains(K_LEFT_FOLD_AT)) return 0f;
        return Global.getSector().getClock().getElapsedDaysSince(mem().getLong(K_LEFT_FOLD_AT));
    }

    public static boolean isOver() { return getStage() >= S_DONE; }

    /**
     * Testing aid (console: runcode roguePlanets.redwell.RwStory.skipWaits()). The current waiting period is treated as
     * already over. It clears itself the next time the stage changes.
     */
    public static void skipWaits() { mem().set(K_SKIP, true); }

    /** Testing aid (console: runcode roguePlanets.redwell.RwStory.goToWell()). Puts the player fleet beside the well. */
    public static void goToWell() {
        NascentGravityWellAPI w = getWell();
        CampaignFleetAPI p = Global.getSector().getPlayerFleet();
        if (w == null || p == null) return;
        if (p.getContainingLocation() != w.getContainingLocation()) {
            p.getContainingLocation().removeEntity(p);
            w.getContainingLocation().addEntity(p);
            Global.getSector().setCurrentLocation(w.getContainingLocation());
        }
        p.setLocation(w.getLocation().x + 300f, w.getLocation().y);
    }

    public static boolean flag(String key) { return mem().getBoolean(key); }
    public static void setFlag(String key) { mem().set(key, true); }
    public static String str(String key) { String s = mem().getString(key); return s == null ? "" : s; }
    public static void setStr(String key, String v) { mem().set(key, v); }

    static boolean waited(String stampKey, float days) {
        if (mem().contains(K_SKIP)) return true;
        if (!mem().contains(stampKey)) return true;
        return Global.getSector().getClock().getElapsedDaysSince(mem().getLong(stampKey)) >= days;
    }

    static void stamp(String key) { mem().set(key, Global.getSector().getClock().getTimestamp()); }

    public static String getEnding() { return str(K_ENDING); }

    static void finish(String ending) {
        mem().set(K_ENDING, ending);
        stamp(K_DONE_STAMP);
        setStage(S_DONE);
        log("finished with ending '" + ending + "'");
    }

    static float daysSinceDone() {
        if (!mem().contains(K_DONE_STAMP)) return 0f;
        return Global.getSector().getClock().getElapsedDaysSince(mem().getLong(K_DONE_STAMP));
    }

    // ---------------------------------------------------------------- the places

    public static NascentGravityWellAPI getWell() { return (NascentGravityWellAPI) mem().get(K_WELL); }
    public static StarSystemAPI getFold() { return (StarSystemAPI) mem().get(K_FOLD); }
    public static SectorEntityToken getTether() { return (SectorEntityToken) mem().get(K_TETHER); }
    public static SectorEntityToken getDerelict() { return (SectorEntityToken) mem().get(K_DERELICT); }
    public static SectorEntityToken getStation() { return (SectorEntityToken) mem().get(K_STATION); }

    /** After the siege aftermath, Lantern speaks once the player has been away and a few days have passed. */
    public static boolean lanternReady() {
        return flag(K_AFTERMATH) && flag(K_AFTERMATH_LEFT) && waited(K_AFTERMATH_AT, AFTERMATH_DAYS);
    }

    public static boolean alive(SectorEntityToken e) {
        return e != null && e.isAlive() && e.getContainingLocation() != null;
    }

    public static boolean playerInFold() {
        CampaignFleetAPI p = Global.getSector().getPlayerFleet();
        StarSystemAPI fold = getFold();
        return p != null && fold != null && p.getContainingLocation() == fold;
    }

    public static String systemName(SectorEntityToken e) {
        if (e == null || e.getStarSystem() == null) return "an uncharted";
        return e.getStarSystem().getBaseName();
    }

    // ---------------------------------------------------------------- people

    /** The Handler: Ilse Varro, once Subject 0-11. Made once and kept, so the same face speaks every time. */
    public static PersonAPI getHandler() {
        PersonAPI p = (PersonAPI) mem().get(K_HANDLER);
        if (p == null) {
            p = Global.getSector().getFaction(Factions.INDEPENDENT).createRandomPerson(FullName.Gender.FEMALE, random);
            p.setFaction(Factions.NEUTRAL);
            mem().set(K_HANDLER, p);
        }
        syncName(p);
        return p;
    }

    /** True once she has given her name (the confrontation, stage 7). */
    public static boolean nameKnown() { return mem().getBoolean("$rw_confronted"); }

    /** The name under her portrait: "The Handler" until she gives her name, "Ilse Varro" after. */
    static void syncName(PersonAPI p) {
        boolean known = nameKnown();
        String want = known ? "Ilse Varro" : "The Handler";
        if (want.equals(p.getName().getFullName())) return;
        p.setName(known ? new FullName("Ilse", "Varro", FullName.Gender.FEMALE)
            : new FullName("The Handler", "", FullName.Gender.FEMALE));
    }

    /** The confrontation: she gives her name. From here on she is Ilse Varro, in dialogue and under her portrait. */
    static void revealName() {
        setFlag("$rw_confronted");
        getHandler();
    }

    /** Her speaker label: "The Handler" until she gives her name, then "Ilse Varro". */
    public static String handlerLabel() {
        return nameKnown() ? "Ilse Varro" : "The Handler";
    }

    /** Director Kessane of the Recovery Directive. */
    public static PersonAPI getDirector() {
        PersonAPI p = (PersonAPI) mem().get(K_DIRECTOR);
        if (p != null) return p;
        p = Global.getSector().getFaction(Factions.TRITACHYON).createRandomPerson(FullName.Gender.MALE, random);
        p.setName(new FullName("Anselm", "Kessane", FullName.Gender.MALE));
        p.setFaction(Factions.TRITACHYON);
        mem().set(K_DIRECTOR, p);
        return p;
    }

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

    // ---------------------------------------------------------------- the faction

    /** The quiet ones are nobody's enemy, apart from what the story makes them. Safe to run on every load. */
    static void ensureFactionRelations() {
        FactionAPI fold = Global.getSector().getFaction(FACTION);
        if (fold == null) return;
        if (mem().getBoolean("$rw_relationsSet")) return;
        for (FactionAPI f : Global.getSector().getAllFactions()) {
            if (f == fold) continue;
            fold.setRelationship(f.getId(), 0f);
        }
        mem().set("$rw_relationsSet", true);
    }

    // ---------------------------------------------------------------- the well and the Fold

    /** Creates the red well and the Fold the first time this version is loaded. Safe to run on every load. */
    static void ensureWorld() {
        ensureFactionRelations();
        if (getWell() != null) return;
        if (Global.getSector().getFaction(FACTION) == null) {
            Global.getLogger(RwStory.class).warn("The Red Well: faction " + FACTION + " is missing; not creating the well");
            return;
        }
        Vector2f loc = pickWellLocation();
        if (loc == null) {
            Global.getLogger(RwStory.class).warn("The Red Well: nowhere to put the well");
            return;
        }
        createFold(loc);
        log("the well is at " + (int) loc.x + ", " + (int) loc.y);
    }

    private static float sectorSize(String key, float fallback) {
        try {
            float v = Global.getSettings().getFloat(key);
            return v > 1000f ? v : fallback;
        } catch (Throwable t) {
            return fallback;
        }
    }

    /**
     * A random spot in open hyperspace, at about the same distance from the middle of the Sector as the Violet Dwarf
     * system but a little further out (author's request, 6 Dec: it used to land on the very edge of the map).
     * Measured like the Violet Dwarf: from the average position of all star systems, as a fraction of the map's
     * spread (the 90th percentile, so a few far outliers don't stretch it). The Violet Dwarf uses 60-80% of that;
     * the well uses 75-90%. It stays out of the abyss, clear of every star system and away from the core worlds, so
     * a player only finds it by passing close and paying attention. Each pass relaxes the clearances a little.
     */
    static Vector2f pickWellLocation() {
        List<StarSystemAPI> systems = Global.getSector().getStarSystems();
        if (systems.isEmpty()) return null;
        float sx = 0f, sy = 0f;
        for (StarSystemAPI s : systems) { sx += s.getLocation().x; sy += s.getLocation().y; }
        float cx = sx / systems.size(), cy = sy / systems.size();
        List<Float> dxs = new ArrayList<Float>(), dys = new ArrayList<Float>();
        for (StarSystemAPI s : systems) {
            dxs.add(Math.abs(s.getLocation().x - cx));
            dys.add(Math.abs(s.getLocation().y - cy));
        }
        java.util.Collections.sort(dxs);
        java.util.Collections.sort(dys);
        int idx = Math.min(systems.size() - 1, (int) (systems.size() * 0.9f));
        float halfW = Math.max(dxs.get(idx), 4000f);
        float halfH = Math.max(dys.get(idx), 4000f);

        List<Vector2f> core = new ArrayList<Vector2f>();
        for (StarSystemAPI s : systems) if (s.hasTag(Tags.THEME_CORE)) core.add(s.getLocation());

        float[][] passes = {{2.5f, 10f}, {2f, 8f}, {1.5f, 6f}, {1f, 0f}}; // {LY from any system, LY from the core}
        for (float[] pass : passes) {
            for (int i = 0; i < 1500; i++) {
                float t = 0.75f + 0.15f * random.nextFloat();
                float angle = random.nextFloat() * (float) (Math.PI * 2.0);
                Vector2f p = new Vector2f(cx + (float) Math.cos(angle) * halfW * t, cy + (float) Math.sin(angle) * halfH * t);
                boolean ok = true;
                try { if (Misc.isInAbyss(p)) ok = false; } catch (Throwable e) { }
                if (!ok) continue;
                for (Vector2f c : core) {
                    if (Misc.getDistanceLY(p, c) < pass[1]) { ok = false; break; }
                }
                if (!ok) continue;
                for (StarSystemAPI s : systems) {
                    if (Misc.getDistanceLY(p, s.getLocation()) < pass[0]) { ok = false; break; }
                }
                if (ok) {
                    Global.getLogger(RwStory.class).info("The Red Well: well placed at " + p + " (" + Math.round(t * 100f)
                        + "% of the map's spread from its middle, " + pass[0] + " LY clear of systems).");
                    return p;
                }
            }
        }
        return null;
    }

    /** The hidden system behind the well: no star, a dim red light, the Tether, and the herd. Modelled on Alpha Site. */
    static void createFold(Vector2f loc) {
        StarSystemAPI system = Global.getSector().createStarSystem("The Fold");
        system.setName("The Fold");
        system.setType(StarSystemGenerator.StarSystemType.DEEP_SPACE);
        system.addTag(Tags.THEME_UNSAFE);
        system.addTag(Tags.THEME_HIDDEN);
        system.addTag(Tags.THEME_SPECIAL);
        system.getMemoryWithoutUpdate().set("$nex_do_not_colonize", true);
        system.getMemoryWithoutUpdate().set("$rw_isFold", true);
        system.setBackgroundTextureFilename("graphics/backgrounds/background4.jpg");
        system.getLocation().set(loc.x, loc.y);

        try {
            HyperspaceTerrainPlugin hyperTerrain = (HyperspaceTerrainPlugin) Misc.getHyperspaceTerrain().getPlugin();
            NebulaEditor editor = new NebulaEditor(hyperTerrain);
            editor.clearArc(loc.x, loc.y, 0, 300, 0, 360f);
        } catch (Throwable t) {
            Global.getLogger(RwStory.class).warn("The Red Well: could not clear the hyperspace storm around the well: " + t);
        }

        SectorEntityToken center = system.initNonStarCenter();
        system.setLightColor(FOLD_LIGHT);
        center.addTag(Tags.AMBIENT_LS);

        SectorEntityToken tether = system.addCustomEntity("rw_tether", "Tether", TYPE_TETHER, FACTION);
        tether.setCircularOrbitPointingDown(center, random.nextFloat() * 360f, 1400f, 120f);
        tether.getMemoryWithoutUpdate().set(E_ENTITY, true);
        tether.getMemoryWithoutUpdate().set(E_KIND, "tether");
        tether.setDiscoverable(false);
        mem().set(K_TETHER, tether);

        system.generateAnchorIfNeeded();

        NascentGravityWellAPI well = Global.getSector().createNascentGravityWell(tether, 50f);
        well.addTag(Tags.NO_ENTITY_TOOLTIP);
        well.setColorOverride(WELL_COLOR);
        Global.getSector().getHyperspace().addEntity(well);
        well.autoUpdateHyperLocationBasedOnInSystemEntityAtRadius(tether, 0);

        mem().set(K_FOLD, system);
        mem().set(K_WELL, well);

        RwFleets.spawnHerd(system, tether);
    }

    // ---------------------------------------------------------------- the derelict

    /**
     * A system the story may use: reachable, nobody living there, and not one of the places that belong to something
     * else (hidden or abyssal systems, the core, special or Remnant systems, the Violet Dwarf).
     */
    /** Any system the player can get to (for the field station's last resort): not hidden, abyssal or cut off. */
    static boolean isReachable(StarSystemAPI s) {
        if (s == null || s.getHyperspaceAnchor() == null) return false;
        return !(s.hasTag(Tags.THEME_HIDDEN) || s.hasTag(Tags.SYSTEM_CUT_OFF_FROM_HYPER) || s.hasTag(Tags.SYSTEM_ABYSSAL));
    }

    public static boolean isOpenSystem(StarSystemAPI s) {
        if (s == null || s.getHyperspaceAnchor() == null) return false;
        if (s.hasTag(Tags.THEME_HIDDEN) || s.hasTag(Tags.SYSTEM_CUT_OFF_FROM_HYPER) || s.hasTag(Tags.SYSTEM_ABYSSAL)
            || s.hasTag(Tags.THEME_CORE) || s.hasTag(Tags.THEME_SPECIAL)) return false;
        for (String t : s.getTags()) if (t.startsWith(Tags.THEME_REMNANT)) return false;
        if (s.getStar() != null && "star_violet".equals(s.getStar().getTypeId())) return false;
        if (s.getMemoryWithoutUpdate().getBoolean("$nex_do_not_colonize")) return false;
        return Misc.getMarketsInLocation(s).isEmpty();
    }

    /** Stage 5: the Tri-Tachyon medical tender, in a dead system 6-18 LY from the well. */
    static boolean placeDerelict() {
        Vector2f from = getFold() != null ? getFold().getLocation()
            : Global.getSector().getPlayerFleet().getLocationInHyperspace();
        float[][] ranges = {{6f, 18f}, {3f, 30f}, {0f, 99999f}};
        StarSystemAPI sys = null;
        for (float[] r : ranges) {
            WeightedRandomPicker<StarSystemAPI> picker = new WeightedRandomPicker<StarSystemAPI>(random);
            for (StarSystemAPI s : Global.getSector().getStarSystems()) {
                if (!isOpenSystem(s)) continue;
                float d = Misc.getDistanceLY(from, s.getLocation());
                if (d < r[0] || d > r[1]) continue;
                picker.add(s, 1f);
            }
            if (!picker.isEmpty()) { sys = picker.pick(); break; }
        }
        if (sys == null) return false;
        SectorEntityToken d = sys.addCustomEntity(null, "Tri-Tachyon Derelict", TYPE_DERELICT, Factions.NEUTRAL);
        PlanetAPI host = null;
        for (PlanetAPI p : sys.getPlanets()) if (!p.isStar()) { host = p; if (random.nextBoolean()) break; }
        if (host != null) {
            d.setCircularOrbitPointingDown(host, random.nextFloat() * 360f, host.getRadius() + 220f, 55f);
        } else {
            d.setCircularOrbitPointingDown(sys.getCenter(), random.nextFloat() * 360f, 2500f + random.nextFloat() * 2500f, 140f);
        }
        d.getMemoryWithoutUpdate().set(E_ENTITY, true);
        d.getMemoryWithoutUpdate().set(E_KIND, "derelict");
        d.setDiscoverable(false);
        mem().set(K_DERELICT, d);
        return true;
    }

    // ---------------------------------------------------------------- the blacksite (after the 80)

    /** Kessane's blacksite is always on a nocturnal world (one of this mod's types), unless the Sector has none free. */
    static final String[] BLACKSITE_TYPES = {"nocturnal"};

    public static PlanetAPI getBlacksite() {
        Object o = mem().get(K_BLACKSITE);
        return o instanceof PlanetAPI ? (PlanetAPI) o : null;
    }

    private static boolean blacksiteType(PlanetAPI p) {
        for (String t : BLACKSITE_TYPES) if (t.equals(p.getTypeId())) return true;
        return false;
    }

    /** A planet nobody lives on and no other story is using. */
    private static boolean freePlanet(PlanetAPI p) {
        if (p.isStar() || p.isGasGiant()) return false;
        if (p.getMarket() != null && !p.getMarket().isPlanetConditionMarketOnly()) return false;
        for (String k : p.getMemoryWithoutUpdate().getKeys()) {
            if (k.startsWith("$afl_") || k.startsWith("$tf_") || k.startsWith("$rw_")) return false;
        }
        return true;
    }

    /**
     * Kessane's blacksite: on a random world of one of this mod's own types, in an empty system if possible, then any
     * reachable system outside the core. Only if there is none does it fall back to any empty rocky world.
     */
    static boolean placeBlacksite() {
        if (getBlacksite() != null) return true;
        PlanetAPI pick = null;
        for (int pass = 0; pass < 3 && pick == null; pass++) {
            WeightedRandomPicker<PlanetAPI> picker = new WeightedRandomPicker<PlanetAPI>(random);
            for (StarSystemAPI s : Global.getSector().getStarSystems()) {
                if (s == getFold()) continue;
                if (pass == 1 ? !(isReachable(s) && !s.hasTag(Tags.THEME_CORE)) : !isOpenSystem(s)) continue;
                for (PlanetAPI p : s.getPlanets()) {
                    if (!freePlanet(p)) continue;
                    if (pass < 2 && !blacksiteType(p)) continue;
                    picker.add(p, 1f);
                }
            }
            pick = picker.pick();
        }
        if (pick == null) { log("no planet found for Kessane's blacksite"); return false; }
        pick.getMemoryWithoutUpdate().set(E_ENTITY, true);
        pick.getMemoryWithoutUpdate().set(E_KIND, "blacksite");
        mem().set(K_BLACKSITE, pick);
        RwFleets.spawnPicket(pick);
        return true;
    }

    /** Kessane is dealt with: the planet is an ordinary planet again, and the picket goes home. */
    static void clearBlacksite() {
        PlanetAPI p = getBlacksite();
        if (p != null) {
            p.getMemoryWithoutUpdate().unset(E_ENTITY);
            p.getMemoryWithoutUpdate().unset(E_KIND);
        }
        CampaignFleetAPI picket = RwFleets.get(RwFleets.K_PICKET);
        if (picket != null && picket.isAlive()) RwFleets.sendAway(picket);
    }

    /** True if the Sector has a black hole system the player can reach (the field station goes to one). */
    static boolean anyBlackHole() {
        for (StarSystemAPI s : Global.getSector().getStarSystems()) if (hasBlackHole(s) && isReachable(s)) return true;
        return false;
    }

    /** A system with a black hole as its star (or one of its stars). */
    static boolean hasBlackHole(StarSystemAPI s) {
        for (PlanetAPI star : new PlanetAPI[] {s.getStar(), s.getSecondary(), s.getTertiary()}) {
            if (star != null && StarTypes.BLACK_HOLE.equals(star.getTypeId())) return true;
        }
        return false;
    }

    /**
     * BRIDLE's old medical field station: always in a black hole system, preferably an empty one 6-18 LY from the Fold,
     * then further out, then any black hole system that is reachable at all. Only if the Sector has none (a heavily
     * modded one, say) does it fall back to an ordinary empty system.
     */
    static boolean placeStation() {
        Vector2f from = getFold() != null ? getFold().getLocation()
            : Global.getSector().getPlayerFleet().getLocationInHyperspace();
        float[][] ranges = {{6f, 18f}, {3f, 30f}, {0f, 99999f}};
        StarSystemAPI sys = null;
        for (int pass = 0; pass < 3 && sys == null; pass++) {
            for (float[] r : ranges) {
                WeightedRandomPicker<StarSystemAPI> picker = new WeightedRandomPicker<StarSystemAPI>(random);
                for (StarSystemAPI s : Global.getSector().getStarSystems()) {
                    if (pass < 2 && !hasBlackHole(s)) continue;            // passes 0 and 1: black holes only
                    if (pass == 1 ? !isReachable(s) : !isOpenSystem(s)) continue;
                    if (getDerelict() != null && getDerelict().getStarSystem() == s) continue;
                    float d = Misc.getDistanceLY(from, s.getLocation());
                    if (d < r[0] || d > r[1]) continue;
                    picker.add(s, 1f);
                }
                if (!picker.isEmpty()) { sys = picker.pick(); break; }
            }
        }
        if (sys == null) return false;
        if (!hasBlackHole(sys)) log("no reachable black hole system: the field station went to " + sys.getBaseName());
        SectorEntityToken st = sys.addCustomEntity(null, "BRIDLE Field Station", TYPE_STATION, Factions.NEUTRAL);
        // a slow orbit around the black hole itself, well clear of its pull
        PlanetAPI hole = null;
        for (PlanetAPI star : new PlanetAPI[] {sys.getStar(), sys.getSecondary(), sys.getTertiary()}) {
            if (star != null && StarTypes.BLACK_HOLE.equals(star.getTypeId())) { hole = star; break; }
        }
        SectorEntityToken around = hole != null ? hole : sys.getCenter();
        float radius = (hole != null ? hole.getRadius() : 0f) + 2600f + random.nextFloat() * 1200f;
        st.setCircularOrbitPointingDown(around, random.nextFloat() * 360f, radius, 180f);
        st.getMemoryWithoutUpdate().set(E_ENTITY, true);
        st.getMemoryWithoutUpdate().set(E_KIND, "station");
        st.setDiscoverable(false);
        mem().set(K_STATION, st);
        return true;
    }

    /** Stage 9: a dead system 8-20 LY from the Fold for the Bellwether, or null. */
    static StarSystemAPI pickBellwetherSystem() {
        Vector2f from = getFold() != null ? getFold().getLocation()
            : Global.getSector().getPlayerFleet().getLocationInHyperspace();
        SectorEntityToken derelict = getDerelict();
        float[][] ranges = {{8f, 20f}, {4f, 30f}, {0f, 99999f}};
        for (float[] r : ranges) {
            WeightedRandomPicker<StarSystemAPI> picker = new WeightedRandomPicker<StarSystemAPI>(random);
            for (StarSystemAPI s : Global.getSector().getStarSystems()) {
                if (!isOpenSystem(s)) continue;
                if (derelict != null && derelict.getStarSystem() == s) continue;
                float d = Misc.getDistanceLY(from, s.getLocation());
                if (d < r[0] || d > r[1]) continue;
                picker.add(s, 1f);
            }
            if (!picker.isEmpty()) return picker.pick();
        }
        return null;
    }

    // ---------------------------------------------------------------- endings that change the world

    /** "sold": the well goes dark once the player is out of the Fold. */
    static void closeWell() {
        NascentGravityWellAPI w = getWell();
        if (w == null || w.getContainingLocation() == null) return;
        w.getContainingLocation().removeEntity(w);
        mem().set("$rw_wellClosed", true);
    }

    static boolean wellClosed() { return mem().getBoolean("$rw_wellClosed"); }

    /** The way out of the Fold, for players stuck without fuel for a transverse jump: the herd pushes them through. */
    static void pushPlayerOut() {
        CampaignFleetAPI p = Global.getSector().getPlayerFleet();
        NascentGravityWellAPI w = getWell();
        SectorEntityToken from = getTether();
        if (p == null || w == null || from == null) return;
        LocationAPI hyper = Global.getSector().getHyperspace();
        if (w.getContainingLocation() != hyper) return;
        Global.getSector().doHyperspaceTransition(p, from,
            new com.fs.starfarer.api.campaign.JumpPointAPI.JumpDestination(w, null));
    }
}
