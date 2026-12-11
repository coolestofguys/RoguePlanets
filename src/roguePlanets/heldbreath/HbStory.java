package roguePlanets.heldbreath;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CampaignUIAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.FullName;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;

/**
 * "The Held Breath": state, people and places. A Domain liner, the Halcyon Approach, entered a gate in the same second
 * the Collapse happened and never came out. For the 1,400 people aboard about four minutes have passed. One real,
 * inactive vanilla gate is chosen for it, and a breathing ice-white glow is laid over it (the gate itself stays
 * vanilla, so the Janus Device and the Galatia gate quest work as normal).
 *
 * Fully separate from the other storylines: its own package, memory prefix ($hb_), rule commands and script.
 * Who gave the hold order, and what is on the other end of the jump now, are never answered.
 */
public class HbStory {

    // ---------------------------------------------------------------- stages
    public static final int S_NONE = 0;      // the gate is out there, glowing
    public static final int S_REPLY = 1;     // the player answered the frozen hail; the captain's reply is arriving
    public static final int S_LUSK = 2;      // the player chose a path; the next message (Lusk) is arriving
    public static final int S_TENDER = 3;    // find the Gate Authority tender station and its throat tuner
    public static final int S_TUNE = 4;      // fit the tuner at the gate
    public static final int S_LETTER = 5;    // Wenna Daley's letter: find her family
    public static final int S_RHEE = 6;      // the Hegemony's auditor will find the player
    public static final int S_TRUTH = 7;     // Vey learns what happened (or already knows)
    public static final int S_PATH = 8;      // the Luddic Path comes to close the throat
    public static final int S_FINALE = 9;    // the choice, with Vey, at the gate
    public static final int S_SETTLE = 10;   // Arrival (honest): the player picks the world
    public static final int S_DONE = 11;

    // ---------------------------------------------------------------- endings
    public static final String END_ARRIVAL = "arrival";   // they come through (true ending)
    public static final String END_ONWARD = "onward";     // the jump finishes, to wherever the far end is now
    public static final String END_HELD = "held";         // the tuner is turned down; four minutes, forever
    public static final String END_CUSTODY = "custody";   // the Hegemony takes the ship (bad; only if the player sided with Rhee)
    public static final String END_CLOSED = "closed";     // the player stands aside and the Path closes the throat (dark)

    // ---------------------------------------------------------------- sector memory keys
    static final String K_STAGE = "$hb_stage";
    static final String K_STAMP = "$hb_stageStamp";
    static final String K_SKIP = "$hb_skipWait";
    static final String K_GATE = "$hb_gateEntity";
    static final String K_GLOW = "$hb_glowEntity";
    static final String K_TENDER = "$hb_tenderEntity";
    static final String K_INTEL = "$hb_intel";
    static final String K_ENDING = "$hb_ending";
    static final String K_DONE_STAMP = "$hb_doneStamp";
    static final String K_HINTED = "$hb_hinted";
    /** When the player first left the gate's system in the current stage (Rhee counts from it). */
    static final String K_LEFT_GATE = "$hb_leftGateAt";
    /** "truth", "lie" or "silence": the answer to Vey's first reply. */
    public static final String K_PATH = "$hb_path";
    /** The player kept playing gate control through the truth scene. */
    public static final String K_LIE_KEPT = "$hb_lieKept";
    /** "sided" or "refused": the answer to Auditor Rhee. */
    public static final String K_RHEE = "$hb_rhee";
    /** "found" (the family's reply came back) or "none". */
    public static final String K_LETTER = "$hb_letter";
    /** The family was found at the bar (the reply is in the player's hands). */
    public static final String K_LETTER_FOUND = "$hb_letterFound";
    static final String K_LETTER_MARKET = "$hb_letterMarket";
    /** Arrival (honest): "player" or a faction id. */
    public static final String K_SETTLE_FOR = "$hb_settleFor";
    /** The colony the Halcyon's people founded (player, faction or their own). */
    public static final String K_COLONY = "$hb_colonyMarket";
    static final String K_TUNER = "$hb_haveTuner";
    static final String K_TENDER_OPEN = "$hb_tenderOpen";
    static final String K_TENDER_SALVAGED = "$hb_tenderSalvaged";
    static final String K_VIGNETTES = "$hb_vignettesSeen";
    static final String K_LAST_VIGNETTE_VISIT = "$hb_lastVignetteStamp";
    static final String K_PATH_PAID = "$hb_pathPaid";
    static final String K_RHEE_RETURNED = "$hb_rheeReturned";
    static final String K_ONWARD_HEARD = "$hb_onwardHeard";
    /** Global flags the rules read. */
    public static final String G_THROAT_HELD = "$hb_throatHeld";
    public static final String G_SETTLE_PENDING = "$hb_settlePending";

    // ---- people (kept so the same faces speak every time)
    static final String K_VEY = "$hb_vey";
    static final String K_LUSK = "$hb_lusk";
    static final String K_RHEE_PERSON = "$hb_rheePerson";
    static final String K_WENNA = "$hb_wenna";
    static final String K_FERRIER = "$hb_ferrier";
    /** The player has heard the Path's case (global: rule hb_pathBegin hails only the first time). */
    public static final String G_PATH_HEARD = "$hb_pathHeard";

    // ---- entity memory keys
    /** On the chosen gate: rules hb_gateOpt / hb_gateUseBlock look for it. */
    public static final String E_GATE = "$hb_gate";
    /** On the tender station: rule hb_entityOpen hands its dialog to the story. */
    public static final String E_ENTITY = "$hb_entity";
    public static final String E_KIND = "$hb_kind";

    public static final String TYPE_GLOW = "hb_gate_glow";
    public static final String TYPE_TENDER = "hb_tender_station";

    // ---------------------------------------------------------------- tuning
    /** Days for the captain's first reply to arrive (time in the throat barely moves). */
    public static final float REPLY_DAYS = 9f;
    /** Days for the next message (Lusk's, or Vey's) after the player's answer. */
    public static final float LUSK_DAYS = 6f;
    /**
     * Auditor Rhee finds the player at least this many days after the player first leaves the gate's system once the
     * letter is resolved, and never in the gate's system (author's change, 7 Dec; was 3 days after the letter).
     */
    public static final float RHEE_DAYS_AWAY = 7f;
    /** Onward: days after the ending before the buoy holds its single timestamp (never announced). */
    public static final float ONWARD_ECHO_DAYS = 90f;

    public static final int TENDER_SUPPLIES = 30;
    public static final int TENDER_MACHINERY = 20;

    /**
     * Rewards (author's rule, 7 Dec: pay for the player's time the way the base game's survey, probe-scan and bounty
     * missions would). The story takes about 5-6 fringe-scale trips and one real fight: about 450,000-550,000 in all.
     */
    public static final int PAY_TUNER = 70000;          // about one fringe survey
    public static final int PAY_LETTER = 50000;         // a core round trip
    public static final int PAY_LIE_ARRIVAL = 100000;   // "for the work, not for you"
    public static final int PAY_ONWARD = 200000;        // the whole strongroom
    public static final int PAY_HELD = 120000;          // plus Lusk's Gate Authority notes
    public static final int PAY_CUSTODY = 300000;       // from Rhee
    /**
     * Closed (author's request, 8 Dec: a gritty branch where the player lets the Path close the throat). The reward is the
     * author's: the blessing of Ludd (+25 with the Luddic Path) and the knowledge that comes with it, every Pilgrim World
     * fully surveyed (HbPilgrimIntel). Only if the Sector has no Pilgrim Worlds at all, the Path pays in tithes instead.
     */
    public static final float CLOSED_PATH_REP = 0.25f;
    public static final int PAY_CLOSED_NO_PILGRIMS = 150000;
    public static final float CLOSED_HEGEMONY_REP = -0.15f;  // only if the player had promised them to Rhee
    public static final int FACTION_GRANT = 150000;     // "Join [faction]": the faction's settlement grant
    public static final float FACTION_REP = 0.30f;      // and +30 with it
    public static final int CUSTODY_REP_PER_MONTH = 1;  // Custody: +1 Hegemony every month
    /** The Path fight pays like a vanilla Pather bounty: PATHER_MULT x (base + per difficulty x difficulty). */
    public static final float PATHER_MULT = 0.8f;
    public static final int BOUNTY_BASE = 70000;
    public static final int BOUNTY_PER_DIFFICULTY = 25000;
    /** "Build it with me": the colony starts one size larger than a normal new colony. */
    public static final int PLAYER_COLONY_SIZE = 4;
    public static final int NPC_COLONY_SIZE = 4;

    // ---------------------------------------------------------------- colours
    public static final Color GLOW_COLOR = new Color(205, 232, 255);
    public static final Color VEY_COLOR = new Color(200, 225, 255);
    public static final Color LUSK_COLOR = new Color(170, 230, 215);
    public static final Color RHEE_COLOR = new Color(255, 205, 140);
    public static final Color PASSENGER_COLOR = new Color(225, 215, 200);
    public static final Color PATH_COLOR = new Color(220, 120, 90);

    /** Its own Random, used only for this storyline. */
    static final Random random = new Random();

    public static MemoryAPI mem() { return Global.getSector().getMemoryWithoutUpdate(); }

    static void log(String s) { Global.getLogger(HbStory.class).info("The Held Breath: " + s); }

    // ---------------------------------------------------------------- stage

    public static int getStage() { return mem().getInt(K_STAGE); }

    public static void setStage(int stage) {
        mem().set(K_STAGE, stage);
        stamp(K_STAMP);
        mem().unset(K_SKIP);
        mem().unset(K_LEFT_GATE);
        HbIntel.refresh();
        log("stage " + stage);
    }

    public static float daysInStage() {
        if (mem().contains(K_SKIP)) return 9999f;
        if (!mem().contains(K_STAMP)) return 0f;
        return Global.getSector().getClock().getElapsedDaysSince(mem().getLong(K_STAMP));
    }

    /** Days since the player first left the gate's system in this stage; -1 if they haven't yet. */
    public static float daysAwayFromGate() {
        if (mem().contains(K_SKIP)) return 9999f;
        if (!mem().contains(K_LEFT_GATE)) return -1f;
        return Global.getSector().getClock().getElapsedDaysSince(mem().getLong(K_LEFT_GATE));
    }

    public static boolean isOver() { return getStage() >= S_DONE; }

    /** Testing aid (console: runcode roguePlanets.heldbreath.HbStory.skipWaits()). The current wait counts as over. */
    public static void skipWaits() { mem().set(K_SKIP, true); }

    /** Testing aid (console: runcode roguePlanets.heldbreath.HbStory.goToGate()). Puts the player fleet beside the gate. */
    public static void goToGate() { goTo(getGate()); }

    /** Testing aid (console: runcode roguePlanets.heldbreath.HbStory.goToTender()). Beside the tender, once it's placed. */
    public static void goToTender() { goTo(getTender()); }

    /** Testing aid (console: runcode roguePlanets.heldbreath.HbStory.goToLetter()). Beside the port with Wenna's family. */
    public static void goToLetter() {
        MarketAPI m = letterMarket();
        goTo(m == null ? null : m.getPrimaryEntity());
    }

    private static void goTo(SectorEntityToken t) {
        CampaignFleetAPI p = Global.getSector().getPlayerFleet();
        if (t == null || p == null || t.getContainingLocation() == null) return;
        if (p.getContainingLocation() != t.getContainingLocation()) {
            p.getContainingLocation().removeEntity(p);
            t.getContainingLocation().addEntity(p);
            Global.getSector().setCurrentLocation(t.getContainingLocation());
        }
        p.setLocation(t.getLocation().x + 400f, t.getLocation().y);
    }

    public static boolean flag(String key) { return mem().getBoolean(key); }
    public static void setFlag(String key) { mem().set(key, true); }
    public static String str(String key) { String s = mem().getString(key); return s == null ? "" : s; }
    public static void setStr(String key, String v) { mem().set(key, v); }

    static void stamp(String key) { mem().set(key, Global.getSector().getClock().getTimestamp()); }

    public static String getEnding() { return str(K_ENDING); }

    static void finish(String ending) {
        mem().set(K_ENDING, ending);
        stamp(K_DONE_STAMP);
        setStage(S_DONE);
        log("finished with ending '" + ending + "'");
    }

    static float daysSinceDone() {
        if (mem().contains(K_SKIP)) return 9999f;
        if (!mem().contains(K_DONE_STAMP)) return 0f;
        return Global.getSector().getClock().getElapsedDaysSince(mem().getLong(K_DONE_STAMP));
    }

    // ---------------------------------------------------------------- the path the player chose

    public static String path() { return str(K_PATH); }
    public static boolean lied() { return "lie".equals(path()); }
    public static boolean truthPath() { return "truth".equals(path()); }
    public static boolean silencePath() { return "silence".equals(path()); }
    public static boolean sidedWithRhee() { return "sided".equals(str(K_RHEE)); }
    public static boolean lieKept() { return flag(K_LIE_KEPT); }

    /**
     * 11 Dec, author: on the lie route nobody aboard but Lusk knows, so Wenna can't send her letter. Instead Lusk, on his
     * private tightbeam, asks the player to find out whether anyone ever looked for them (the memorial wall). Set when
     * that errand is given, so a lie-route save that already has Wenna's letter keeps the letter.
     */
    public static final String K_MEMORIAL = "$hb_luskErrand";
    public static boolean luskErrand() { return flag(K_MEMORIAL); }

    // ---------------------------------------------------------------- payments

    static void pay(HbDialogue d, int credits) {
        Global.getSector().getPlayerFleet().getCargo().getCredits().add(credits);
        com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity.addCreditsGainText(credits, d.getDialog().getTextPanel());
    }

    // ---------------------------------------------------------------- places

    public static SectorEntityToken getGate() { return (SectorEntityToken) mem().get(K_GATE); }
    public static SectorEntityToken getGlow() { return (SectorEntityToken) mem().get(K_GLOW); }
    public static SectorEntityToken getTender() { return (SectorEntityToken) mem().get(K_TENDER); }

    public static boolean alive(SectorEntityToken e) {
        return e != null && e.isAlive() && e.getContainingLocation() != null;
    }

    public static String systemName(SectorEntityToken e) {
        if (e == null || e.getStarSystem() == null) return "an uncharted";
        return e.getStarSystem().getBaseName();
    }

    public static boolean playerAtGateSystem() {
        CampaignFleetAPI p = Global.getSector().getPlayerFleet();
        SectorEntityToken g = getGate();
        return p != null && g != null && p.getContainingLocation() == g.getContainingLocation();
    }

    /** True while the glow breathes over the gate (and the throat is occupied). */
    public static boolean glowOn() { return mem().getBoolean("$hb_glowOn"); }

    static void setGlow(boolean on) {
        mem().set("$hb_glowOn", on);
        mem().set(G_THROAT_HELD, on);
    }

    // ---------------------------------------------------------------- people

    private static PersonAPI person(String key, String faction, String first, String last, FullName.Gender g, String rank, String post) {
        PersonAPI p = (PersonAPI) mem().get(key);
        if (p != null) return p;
        p = Global.getSector().getFaction(faction).createRandomPerson(g, random);
        p.setName(new FullName(first, last, g));
        p.setFaction(faction);
        if (rank != null) p.setRankId(rank);
        if (post != null) p.setPostId(post);
        mem().set(key, p);
        return p;
    }

    /** Captain Marcus Vey of the Domain liner Halcyon Approach (author's request: male, named Marcus Vey). */
    public static PersonAPI getVey() {
        return person(K_VEY, Factions.INDEPENDENT, "Marcus", "Vey", FullName.Gender.MALE, Ranks.SPACE_CAPTAIN, Ranks.POST_FLEET_COMMANDER);
    }

    /** Teodor Lusk, Gate Authority transit engineer, travelling as a passenger. */
    public static PersonAPI getLusk() {
        return person(K_LUSK, Factions.INDEPENDENT, "Teodor", "Lusk", FullName.Gender.MALE, Ranks.CITIZEN, Ranks.POST_ADMINISTRATOR);
    }

    /** Auditor Casimir Rhee, Hegemony Office of Domain Continuity. Sincere, not a villain. */
    public static PersonAPI getRhee() {
        return person(K_RHEE_PERSON, Factions.HEGEMONY, "Casimir", "Rhee", FullName.Gender.MALE, Ranks.SPACE_COMMANDER, Ranks.POST_AGENT);
    }

    /** Hold-fast Ferrier, preacher-captain of the Path force that comes to close the throat. */
    public static PersonAPI getFerrier() {
        return person(K_FERRIER, Factions.LUDDIC_PATH, "Hold-fast", "Ferrier", FullName.Gender.MALE, Ranks.SPACE_CAPTAIN, Ranks.POST_FLEET_COMMANDER);
    }

    /** Wenna Daley, the passenger with the letter. */
    public static PersonAPI getWenna() {
        return person(K_WENNA, Factions.INDEPENDENT, "Wenna", "Daley", FullName.Gender.FEMALE, Ranks.CITIZEN, Ranks.POST_CITIZEN);
    }

    // ---------------------------------------------------------------- quiet moments

    /** No dialog or menu open, no battle, no jump in progress and no hostile fleet within the given distance. */
    /** A system with at least one real, inhabited market in it. */
    public static boolean isInhabited(StarSystemAPI s) {
        if (s == null) return false;
        for (MarketAPI m : Misc.getMarketsInLocation(s)) {
            if (!m.isPlanetConditionMarketOnly() && m.getSize() > 0 && !m.isHidden()) return true;
        }
        return false;
    }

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

    // ---------------------------------------------------------------- the gate

    /** Picks the gate and lays the glow over it, the first time this version is loaded. Safe on every load. */
    static void ensureWorld() {
        SectorEntityToken gate = getGate();
        if (gate == null) {
            gate = pickGate();
            if (gate == null) {
                Global.getLogger(HbStory.class).warn("The Held Breath: no suitable inactive gate; the story will not start");
                return;
            }
            mem().set(K_GATE, gate);
            gate.getMemoryWithoutUpdate().set(E_GATE, true);
            setGlow(true);
            log("the held gate is in " + systemName(gate));
        }
        // the glow entity: made if missing (and again if something removed it), only while it should breathe
        if (glowOn() && !alive(getGlow())) addGlow(gate);
        mem().set(G_THROAT_HELD, glowOn());
    }

    private static void addGlow(SectorEntityToken gate) {
        if (gate.getContainingLocation() == null) return;
        SectorEntityToken glow = gate.getContainingLocation().addCustomEntity(null, null, TYPE_GLOW, Factions.NEUTRAL);
        glow.setCircularOrbit(gate, 0f, 0f, 1000f);
        glow.setDiscoverable(false);
        mem().set(K_GLOW, glow);
    }

    /** The glow fades out for good (every ending but Held). */
    static void removeGlow() {
        setGlow(false);
        SectorEntityToken g = getGlow();
        if (g != null && g.getContainingLocation() != null) g.getContainingLocation().removeEntity(g);
        mem().unset(K_GLOW);
    }

    /**
     * An inactive vanilla gate, out in the fringe: in a system nobody lives in, not hidden, abyssal or cut off, not
     * part of the core, and not the Magec gate the Galatia quest uses. Picked at random from the farther half by
     * distance from the core worlds. If no gate qualifies, the rules relax (any gate outside the core).
     */
    static SectorEntityToken pickGate() {
        Vector2f core;
        try { core = Misc.getCoreCenter(); } catch (Throwable t) { core = null; }
        if (core == null) core = new Vector2f();
        for (int pass = 0; pass < 2; pass++) {
            List<Object[]> found = new ArrayList<Object[]>();
            for (StarSystemAPI s : Global.getSector().getStarSystems()) {
                if (s.getHyperspaceAnchor() == null) continue;
                if (s.hasTag(Tags.THEME_HIDDEN) || s.hasTag(Tags.SYSTEM_CUT_OFF_FROM_HYPER) || s.hasTag(Tags.SYSTEM_ABYSSAL)) continue;
                if (s.hasTag(Tags.THEME_CORE) || s.hasTag(Tags.THEME_CORE_POPULATED)) continue;
                if ("magec".equals(s.getId())) continue;
                if (pass == 0 && !Misc.getMarketsInLocation(s).isEmpty()) continue;
                for (SectorEntityToken e : s.getEntitiesWithTag(Tags.GATE)) {
                    if (e.getCustomEntitySpec() == null || !"inactive_gate".equals(e.getCustomEntityType())) continue;
                    found.add(new Object[] {e, Misc.getDistanceLY(core, s.getLocation())});
                }
            }
            if (found.isEmpty()) continue;
            java.util.Collections.sort(found, (a, b) -> Float.compare((Float) b[1], (Float) a[1]));
            int keep = Math.max(1, (found.size() + 1) / 2);
            WeightedRandomPicker<SectorEntityToken> picker = new WeightedRandomPicker<SectorEntityToken>(random);
            for (int i = 0; i < keep; i++) picker.add((SectorEntityToken) found.get(i)[0], 1f);
            return picker.pick();
        }
        return null;
    }

    // ---------------------------------------------------------------- the tender station

    /** A system the story may use: reachable, nobody living there, and not belonging to something else. */
    public static boolean isOpenSystem(StarSystemAPI s) {
        if (s == null || s.getHyperspaceAnchor() == null) return false;
        if (s.hasTag(Tags.THEME_HIDDEN) || s.hasTag(Tags.SYSTEM_CUT_OFF_FROM_HYPER) || s.hasTag(Tags.SYSTEM_ABYSSAL)
            || s.hasTag(Tags.THEME_CORE) || s.hasTag(Tags.THEME_SPECIAL)) return false;
        for (String t : s.getTags()) if (t.startsWith(Tags.THEME_REMNANT)) return false;
        if (s.getStar() != null && "star_violet".equals(s.getStar().getTypeId())) return false;
        if (s.getMemoryWithoutUpdate().getBoolean("$nex_do_not_colonize")) return false;
        return Misc.getMarketsInLocation(s).isEmpty();
    }

    /** Stage 3: the Gate Authority tender station, in a dead system 6-18 LY from the gate. */
    static boolean placeTender() {
        if (alive(getTender())) return true;
        SectorEntityToken gate = getGate();
        Vector2f from = gate != null && gate.getStarSystem() != null ? gate.getStarSystem().getLocation()
            : Global.getSector().getPlayerFleet().getLocationInHyperspace();
        float[][] ranges = {{6f, 18f}, {3f, 30f}, {0f, 99999f}};
        StarSystemAPI sys = null;
        for (float[] r : ranges) {
            WeightedRandomPicker<StarSystemAPI> picker = new WeightedRandomPicker<StarSystemAPI>(random);
            for (StarSystemAPI s : Global.getSector().getStarSystems()) {
                if (!isOpenSystem(s)) continue;
                if (gate != null && s == gate.getStarSystem()) continue;
                float d = Misc.getDistanceLY(from, s.getLocation());
                if (d < r[0] || d > r[1]) continue;
                picker.add(s, 1f);
            }
            if (!picker.isEmpty()) { sys = picker.pick(); break; }
        }
        if (sys == null) return false;
        SectorEntityToken t = sys.addCustomEntity(null, "Gate Authority Tender", TYPE_TENDER, Factions.NEUTRAL);
        PlanetAPI host = null;
        for (PlanetAPI p : sys.getPlanets()) if (!p.isStar()) { host = p; if (random.nextBoolean()) break; }
        if (host != null) {
            t.setCircularOrbitPointingDown(host, random.nextFloat() * 360f, host.getRadius() + 240f, 60f);
        } else {
            t.setCircularOrbitPointingDown(sys.getCenter(), random.nextFloat() * 360f, 2500f + random.nextFloat() * 2500f, 140f);
        }
        t.getMemoryWithoutUpdate().set(E_ENTITY, true);
        t.getMemoryWithoutUpdate().set(E_KIND, "tender");
        t.setDiscoverable(false);
        mem().set(K_TENDER, t);
        log("the tender station is in " + sys.getBaseName());
        return true;
    }

    // ---------------------------------------------------------------- the letter

    /** Where Wenna's family lives now: a real port, preferably in the core worlds, size 4 or more. */
    /** 10 Dec, author: Wenna's family is at one of these (Ancyra, Chicomoztoc, New Maxios). */
    static final String[] LETTER_PORTS = {"ancyra_market", "chicomoztoc", "new_maxios"};

    private static boolean usablePort(MarketAPI m) {
        return m != null && !m.isHidden() && !m.isPlayerOwned() && !m.isPlanetConditionMarketOnly() && m.getSize() > 0
            && m.getPrimaryEntity() != null;
    }

    static MarketAPI letterMarket() {
        String id = str(K_LETTER_MARKET);
        boolean listed = java.util.Arrays.asList(LETTER_PORTS).contains(id);
        if (id.length() > 0) {
            MarketAPI m = Global.getSector().getEconomy().getMarket(id);
            // a port picked before this change is kept only if the player has already found the family there
            if (usablePort(m) && (listed || flag(K_LETTER_FOUND))) return m;
        }
        WeightedRandomPicker<MarketAPI> ports = new WeightedRandomPicker<MarketAPI>(random);
        for (String pid : LETTER_PORTS) {
            MarketAPI m = Global.getSector().getEconomy().getMarket(pid);
            if (usablePort(m)) ports.add(m, 1f);
        }
        if (!ports.isEmpty()) {
            MarketAPI pick = ports.pick();
            setStr(K_LETTER_MARKET, pick.getId());
            return pick;
        }
        // none of the three exists (a random sector, or all three gone): any big port, as before
        WeightedRandomPicker<MarketAPI> core = new WeightedRandomPicker<MarketAPI>(random);
        WeightedRandomPicker<MarketAPI> any = new WeightedRandomPicker<MarketAPI>(random);
        for (MarketAPI m : Global.getSector().getEconomy().getMarketsCopy()) {
            if (m.isHidden() || m.isPlayerOwned() || m.getSize() < 4 || m.getPrimaryEntity() == null) continue;
            String f = m.getFactionId();
            if (Factions.PIRATES.equals(f) || Factions.LUDDIC_PATH.equals(f)) continue;
            StarSystemAPI s = m.getStarSystem();
            any.add(m, 1f);
            if (s != null && (s.hasTag(Tags.THEME_CORE_POPULATED) || s.hasTag(Tags.THEME_CORE))) core.add(m, 1f);
        }
        MarketAPI pick = !core.isEmpty() ? core.pick() : any.pick();
        if (pick != null) setStr(K_LETTER_MARKET, pick.getId());
        return pick;
    }
}
