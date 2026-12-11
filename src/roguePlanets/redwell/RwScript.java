package roguePlanets.redwell;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.NascentGravityWellAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.util.IntervalUtil;
import com.fs.starfarer.api.util.Misc;

/**
 * Drives "The Red Well". Registered as a transient script in onGameLoad, separately from the other storylines. The
 * first frame after loading makes sure the well exists; a talking fleet's approach is checked every frame; everything
 * else about twice a second.
 */
public class RwScript implements EveryFrameScript {

    static final String K_LESSON_WON = "$rw_lessonWon";
    static final String K_DRIFT_STAMP = "$rw_driftStamp";
    static final String K_ECHO_STAMP = "$rw_echoStamp";

    /** Days after the first meeting before the courier finds the player. */
    /** Days after the player leaves the Fold before each courier finds them. */
    public static final float FIRST_COURIER_DAYS = 72f;   // 30 drugs and a gamma core
    public static final float BETA_COURIER_DAYS = 36f;    // a beta core and 45 drugs
    /** Days after the confrontation before the Directive's scout shows itself. */
    public static final float SCOUT_DAYS = 5f;
    /** Days after the scout before the Directive is ready to follow the player in. */
    /** The Directive comes through the well a moment after the player undocks from the dampener scene. */
    public static final float SIEGE_DAYS = 0.1f;
    /** Stage 0 hints: at least this many days between drifters, then this chance per day, within this range. */
    public static final float DRIFT_COOLDOWN = 40f;
    public static final float DRIFT_CHANCE = 0.10f;
    public static final float DRIFT_RANGE_LY = 14f;
    /** Echoes: at least this many days apart, then this chance per day (author's call 6 Dec: much rarer than the old 30 days / 8%,
     *  now about one every 5-6 months on average). */
    public static final float ECHO_COOLDOWN = 120f;
    public static final float ECHO_CHANCE = 0.02f;
    /** "sold": Tri-Tachyon's standing with the player rises by this much (on the game's -100..100 scale) every month. */
    public static final int SOLD_REP_PER_MONTH = 1;
    static final String K_SOLD_MONTH = "$rw_soldRepMonth";

    /** Days the herd in "release" and "sever" stays dazed before it wakes up wild. */
    public static final float WILD_DELAY = 2f;

    private final IntervalUtil tick = new IntervalUtil(0.5f, 0.5f);
    private transient boolean loaded;
    private transient float sinceCheck;

    @Override
    public void advance(float amount) {
        if (!loaded) {
            loaded = true;
            try {
                RwStory.ensureWorld();
                if (RwStory.getStage() == RwStory.S_VETERAN) RwVeteranBarEvent.arm();
            } catch (Throwable t) {
                Global.getLogger(RwScript.class).warn("The Red Well: could not set up the well", t);
            }
        }
        foldSensors();
        try { RwGentledGuard.ensure(); } catch (Throwable t) { }
        try { RwFleets.keepPicketCalm(); } catch (Throwable t) { }
        if (Global.getSector().isPaused()) return;

        try {
            CampaignFleetAPI talker = RwFleets.getTalker();
            // a story fleet only makes contact when nothing hostile is close (it never drags the player into a fight)
            if (talker != null && RwFleets.talkerInRange() && RwStory.isQuietMoment(1500f)) RwScenes.showTalker(talker);
        } catch (Throwable t) {
            Global.getLogger(RwScript.class).warn("The Red Well: talk check failed: " + t);
        }

        sinceCheck += amount;
        tick.advance(amount);
        if (!tick.intervalElapsed()) return;
        int stage = RwStory.getStage();
        try {
            tickStage(stage);
        } catch (Throwable t) {
            Global.getLogger(RwScript.class).warn("The Red Well: stage " + stage + " check failed", t);
        }
    }

    static final String FOLD_SENSORS = "rw_fold_sensors";
    /** Sensor range added inside the Fold: far more than the system is wide, so every fleet there is fully seen. */
    static final float FOLD_SENSOR_BONUS = 100000f;

    /** Inside the Fold the player sees everything in it (no sensor ghosts); the bonus goes away on leaving. */
    private static void foldSensors() {
        CampaignFleetAPI p = Global.getSector().getPlayerFleet();
        if (p == null) return;
        if (RwStory.playerInFold()) {
            p.getStats().getSensorRangeMod().modifyFlat(FOLD_SENSORS, FOLD_SENSOR_BONUS, "The Fold");
        } else {
            p.getStats().getSensorRangeMod().unmodifyFlat(FOLD_SENSORS);
        }
    }

    private static boolean inStarSystem(CampaignFleetAPI player) {
        return player != null && !player.isInHyperspace() && player.getContainingLocation() instanceof StarSystemAPI;
    }

    private static boolean roll(float chancePerDay, float days) {
        return RwStory.random.nextFloat() < chancePerDay * days;
    }

    private void tickStage(int stage) {
        float days = Global.getSector().getClock().convertToDays(sinceCheck);
        sinceCheck = 0f;
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        if (player == null || RwStory.getWell() == null) return;
        boolean inFold = RwStory.playerInFold();
        RwDrugs.trackVisits(inFold, days);
        RwDrugs.tickCallback(inFold, days);
        if (!inFold && RwStory.flag(RwStory.K_AFTERMATH) && !RwStory.flag(RwStory.K_AFTERMATH_LEFT))
            RwStory.setFlag(RwStory.K_AFTERMATH_LEFT);
        if (!inFold && !RwStory.flag(RwStory.K_LEFT_FOLD)) RwStory.setFlag(RwStory.K_LEFT_FOLD);
        if (!inFold && !RwStory.mem().contains(RwStory.K_LEFT_FOLD_AT)) RwStory.stamp(RwStory.K_LEFT_FOLD_AT);

        dropLostTalker(player);
        if (stage < RwStory.S_SIEGE || stage == RwStory.S_LANTERN) RwFleets.tendHerd();
        if (stage >= RwStory.S_BETA && stage <= RwStory.S_LANTERN) tickEchoes(player, days, inFold);

        switch (stage) {
            case RwStory.S_NONE:
                if (inFold) { RwStory.setStage(RwStory.S_ARRIVED); return; }
                tickHints(player, days);
                return;
            case RwStory.S_ARRIVED: {
                if (!inFold || !RwStory.isQuietMoment(0f)) return;
                SectorEntityToken t = RwStory.getTether();
                boolean close = t != null && Misc.getDistance(player, t) < 3500f;
                if (close || RwStory.daysInStage() > 0.3f) RwScenes.showTetherHail("meet");
                return;
            }
            case RwStory.S_AWAY:
                if (RwFleets.getTalker() != null || inFold) return;
                if (RwStory.daysOutOfFold() < FIRST_COURIER_DAYS || !RwStory.isQuietMoment(2000f)) return;
                RwFleets.spawnCourier();
                return;
            case RwStory.S_LESSON:
                tickLesson(inFold);
                return;
            case RwStory.S_BETA:
                // her second courier, like the first: some time after the lesson, out in the sector
                if (RwStory.flag(RwStory.K_BETA_ASKED) || RwFleets.getTalker() != null || inFold) return;
                if (RwStory.daysOutOfFold() < BETA_COURIER_DAYS || !RwStory.isQuietMoment(2000f)) return;
                RwFleets.spawnCourier("betaCourier");
                return;
            case RwStory.S_BLACKBOX:
                if (!RwStory.alive(RwStory.getDerelict())) RwStory.placeDerelict();
                return;
            case RwStory.S_VETERAN:
                RwVeteranBarEvent.arm();
                return;
            case RwStory.S_RADIANT:
                tickBellwether();
                return;
            case RwStory.S_DAMPENER:
                if (RwStory.flag("$rw_betterWayHeard") && !RwStory.alive(RwStory.getStation())) RwStory.placeStation();
                return;
            case RwStory.S_FOLLOWED:
                if (RwFleets.getTalker() != null) return;
                if (RwStory.daysInStage() < SCOUT_DAYS || inFold || !inStarSystem(player)) return;
                if (!scoutSystem(player.getStarSystem())) return;   // the core worlds, or a Tri-Tachyon system
                if (!RwStory.isQuietMoment(4000f)) return;          // nothing hostile anywhere near
                RwFleets.spawnScout();
                return;
            case RwStory.S_SIEGE:
                tickSiege(player, inFold);
                return;
            case RwStory.S_DONE:
                tickDone(inFold);
                return;
            default:
        }
    }

    /** A talking fleet the player has left behind in another place goes home; it will try again later. */
    private static void dropLostTalker(CampaignFleetAPI player) {
        CampaignFleetAPI f = RwFleets.getTalker();
        if (f == null || f.getContainingLocation() == player.getContainingLocation()) return;
        if ("siege".equals(RwFleets.talkScene())) return; // handled by the siege itself
        RwFleets.clearTalker();
        f.despawn();
    }

    // ---------------------------------------------------------------- stage 9: the Bellwether

    private static void tickBellwether() {
        if (RwStory.flag(RwFleets.K_BELLWETHER_DEAD)) return;
        CampaignFleetAPI f = RwFleets.get(RwFleets.K_BELLWETHER);
        if (f == null) {
            RwFleets.spawnBellwether();
            RwIntel.refreshTaming();
            return;
        }
        if (!RwFleets.alive(f)) {
            RwStory.setFlag(RwFleets.K_BELLWETHER_DEAD);
            RwStory.mem().unset(RwFleets.K_BELLWETHER);
            Global.getSector().getCampaignUI().addMessage("The Bellwether goes dark. For a moment every comm channel you have "
                + "is full of a sound like a held breath let out. Go back to the Tether.", RwStory.LANTERN_COLOR);
            RwIntel.refreshTaming();
        }
    }

    // ---------------------------------------------------------------- stage 0: hints

    private static void tickHints(CampaignFleetAPI player, float days) {
        NascentGravityWellAPI well = RwStory.getWell();
        if (well == null || well.getContainingLocation() == null) return;

        if (player.isInHyperspace() && !RwStory.flag(RwStory.K_WELL_SEEN) && Misc.getDistance(player, well) < 900f) {
            RwStory.setFlag(RwStory.K_WELL_SEEN);
            Global.getSector().getCampaignUI().addMessage("Sensors: a nascent gravity well, red-shifted far past "
                + "anything natural. There is no star behind it. A transverse jump this close would take you through.",
                RwStory.WELL_COLOR);
        }

        CampaignFleetAPI drifter = RwFleets.get(RwFleets.K_DRIFTER);
        if (drifter != null) {
            boolean arrived = drifter.getContainingLocation() == well.getContainingLocation()
                && Misc.getDistance(drifter, well) < 250f;
            boolean lost = !drifter.isAlive() || drifter.getContainingLocation() != player.getContainingLocation()
                || Misc.getDistance(drifter, player) > 40000f;
            if (arrived || lost) RwFleets.despawn(RwFleets.K_DRIFTER);
            return;
        }
        if (!player.isInHyperspace() || !RwStory.waited(K_DRIFT_STAMP, DRIFT_COOLDOWN)) return;
        if (Misc.getDistanceLY(player.getLocationInHyperspace(), well.getLocation()) > DRIFT_RANGE_LY) return;
        if (!RwStory.mem().contains(RwStory.K_SKIP) && !roll(DRIFT_CHANCE, days)) return;
        if (!RwStory.isQuietMoment(1500f)) return;
        if (RwFleets.spawnDrifter() == null) return;
        RwStory.stamp(K_DRIFT_STAMP);
        Global.getSector().getCampaignUI().addMessage("Sensors: a lone Remnant contact. Its weapons are cold. It is "
            + "ignoring you.", RwStory.WELL_COLOR);
    }

    // ---------------------------------------------------------------- echoes (after the lesson)

    private static final String[] ECHOES = {
        "A quiet one drifted past at the edge of sensor range, holding perfectly still relative to your flagship, like "
            + "something on a lead. You can't tell which end.",
        "Your sensor officer swears a Remnant contact matched your burn a moment before you changed it.",
        "For a few seconds the comm board picked up a hum in a rhythm that was almost speech. Then it stopped, politely, "
            + "the way someone stops when they notice you're listening.",
        "A crewman on the night watch reports dreaming of a red room and a woman asleep in it. Two others had the same "
            + "dream. None of them can say who was watching whom.",
        "Navigation logged a heading change nobody remembers ordering. It was a good heading.",
        "Something on long-range sensors turned to look at your fleet, all at once, the way a flock turns. Then it was gone.",
    };

    private static void tickEchoes(CampaignFleetAPI player, float days, boolean inFold) {
        if (inFold || !RwStory.waited(K_ECHO_STAMP, ECHO_COOLDOWN)) return;
        if (!RwStory.mem().contains(K_ECHO_STAMP)) { RwStory.stamp(K_ECHO_STAMP); return; }
        if (!roll(ECHO_CHANCE, days) || !RwStory.isQuietMoment(2000f)) return;
        RwStory.stamp(K_ECHO_STAMP);
        String line = ECHOES[RwStory.random.nextInt(ECHOES.length)];
        Global.getSector().getCampaignUI().addMessage(line, RwStory.LANTERN_COLOR);
        if (RwStory.random.nextFloat() < 0.4f) RwFleets.spawnEcho();
    }

    // ---------------------------------------------------------------- stage 4: the lesson

    private static void tickLesson(boolean inFold) {
        CampaignFleetAPI wild = RwFleets.get(RwFleets.K_WILD);
        if (wild != null) {
            if (!inFold) {
                // the player left: the wild one slips away, and can be called again
                RwFleets.despawn(RwFleets.K_WILD);
                return;
            }
            boolean broken = false;
            if (RwFleets.alive(wild) && wild.getBattle() == null && RwStory.mem().contains(RwFleets.K_WILD_START_FP)) {
                float start = RwStory.mem().getFloat(RwFleets.K_WILD_START_FP);
                broken = start > 0f && wild.getFleetPoints() <= start * 0.3f;
            }
            if (!RwFleets.alive(wild) || broken) {
                // stragglers from a broken fleet slip away into the dark; the herd will find them
                if (broken) wild.despawn();
                RwStory.mem().unset(RwFleets.K_WILD);
                RwStory.setFlag(K_LESSON_WON);
            }
            return;
        }
        if (RwStory.flag(K_LESSON_WON) && inFold && RwStory.isQuietMoment(0f)) RwScenes.showTetherHail("gentle");
    }

    // ---------------------------------------------------------------- stage 9: the siege

    private static void tickSiege(CampaignFleetAPI player, boolean inFold) {
        String side = RwStory.str(RwStory.K_SIEGE_SIDE);
        if (side.length() == 0) {
            if (!RwStory.flag(RwStory.K_SIEGE_STARTED)) {
                if (!inFold || RwStory.daysInStage() < SIEGE_DAYS || !RwStory.isQuietMoment(0f)) return;
                RwFleets.spawnDirective();
                if (RwFleets.directive().isEmpty()) return;
                RwStory.setFlag(RwStory.K_SIEGE_STARTED);
                Global.getSector().getCampaignUI().addMessage("Contacts behind you, through the well. You were followed.",
                    RwStory.DIRECTIVE_COLOR);
            } else if (!inFold) {
                // the player slipped out before answering: they'll be waiting again next time
                for (CampaignFleetAPI f : RwFleets.directive()) if (f != null && f.isAlive()) f.despawn();
                RwFleets.directive().clear();
                RwFleets.clearTalker();
                RwStory.mem().unset(RwStory.K_SIEGE_STARTED);
            } else if (RwFleets.getTalker() == null && !RwFleets.directive().isEmpty()) {
                CampaignFleetAPI lead = RwFleets.directive().get(0);
                if (RwFleets.alive(lead)) RwFleets.setTalker(lead, "siege");
            }
            return;
        }
        if ("defend".equals(side)) {
            if (!inFold) {
                RwStory.setStr(RwStory.K_SIEGE_RESULT, "fled");
                RwFleets.siegeResolveOffscreen();
                RwStory.setStage(RwStory.S_LANTERN);
                Global.getSector().getCampaignUI().addMessage("Behind you, the Fold is full of light, and then it isn't.",
                    RwStory.WELL_COLOR);
                return;
            }
            if (RwFleets.countAlive(RwFleets.K_DIRECTIVE) > 0) return;
            if (!RwStory.isQuietMoment(0f)) return;
            if (RwStory.str(RwStory.K_SIEGE_RESULT).length() == 0) {
                RwStory.setStr(RwStory.K_SIEGE_RESULT, "defended");
                RwFleets.clearDirective();
                RwStory.mem().set("$rw_herdRebuilt", RwFleets.rebuildHerd());   // lost formations come back, scarred
                RwFleets.calmHerd();
            }
            RwScenes.showTetherHail("afterDefend");
            return;
        }
        if ("help".equals(side)) {
            if (!inFold) {
                // the Directive finishes it without the player, and pays less for it
                for (CampaignFleetAPI f : RwFleets.herd()) if (f != null && f.isAlive()) f.despawn();
                RwFleets.clearDirective();
                RwScenes.soldReward(null, RwStory.SOLD_CREDITS / 2);
                RwStory.finish(RwStory.END_SOLD);
                Global.getSector().getCampaignUI().addMessage("A Tri-Tachyon transfer arrives: "
                    + Misc.getDGSCredits(RwStory.SOLD_CREDITS / 2) + ", with a note. \"Recovery complete.\"",
                    RwStory.DIRECTIVE_COLOR);
                return;
            }
            if (RwFleets.countAlive(RwFleets.K_HERD) > 0) return;
            if (RwStory.isQuietMoment(0f)) RwScenes.showTetherHail("sold");
            return;
        }
        // "aside": it plays out once the player is gone
        if (!inFold) {
            RwStory.setStr(RwStory.K_SIEGE_RESULT, "aside");
            RwFleets.siegeResolveOffscreen();
            RwStory.setStage(RwStory.S_LANTERN);
            Global.getSector().getCampaignUI().addMessage("Behind you, the Fold is full of light, and then it isn't.",
                RwStory.WELL_COLOR);
        }
    }

    /** Where Kessane's scout can find the player: a core world system, or any system with a Tri-Tachyon port. */
    private static boolean scoutSystem(com.fs.starfarer.api.campaign.StarSystemAPI s) {
        if (s == null) return false;
        if (s.hasTag(com.fs.starfarer.api.impl.campaign.ids.Tags.THEME_CORE)
            || s.hasTag(com.fs.starfarer.api.impl.campaign.ids.Tags.THEME_CORE_POPULATED)) return true;
        for (com.fs.starfarer.api.campaign.econ.MarketAPI m : Misc.getMarketsInLocation(s)) {
            if (com.fs.starfarer.api.impl.campaign.ids.Factions.TRITACHYON.equals(m.getFactionId())) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- after the ending

    private static void tickDone(boolean inFold) {
        String e = RwStory.getEnding();
        if (RwStory.flag(RwStory.K_WILD_PENDING) && (!inFold || RwStory.daysSinceDone() >= WILD_DELAY)) {
            RwStory.mem().unset(RwStory.K_WILD_PENDING);
            RwFleets.herdGoesWild();
        }
        if (RwStory.END_SOLD.equals(e) && !inFold && !RwStory.wellClosed()) RwStory.closeWell();
        if (RwStory.END_SOLD.equals(e)) tickSoldRep();
        if (RwStory.END_SEVER.equals(e)) tickSeverPlate();
        if (RwStory.END_LISTEN.equals(e)) RwTaming.tick();
        if (RwIntel.get() != null && RwStory.daysSinceDone() >= RwIntel.daysKept()) RwIntel.removeNow();
    }

    /**
     * "sold": +1 with Tri-Tachyon each time the game's month turns over, indefinitely. The first month is counted from
     * the ending, so the first rise comes at the next month change.
     */
    private static void tickSoldRep() {
        com.fs.starfarer.api.campaign.CampaignClockAPI clock = Global.getSector().getClock();
        int month = clock.getCycle() * 12 + clock.getMonth();
        if (!RwStory.mem().contains(K_SOLD_MONTH)) { RwStory.mem().set(K_SOLD_MONTH, month); return; }
        int last = RwStory.mem().getInt(K_SOLD_MONTH);
        if (month <= last) return;
        RwStory.mem().set(K_SOLD_MONTH, month);
        com.fs.starfarer.api.campaign.FactionAPI player = Global.getSector().getPlayerFaction();
        float rel = player.getRelationship(com.fs.starfarer.api.impl.campaign.ids.Factions.TRITACHYON);
        if (rel >= 1f) return;
        float gain = SOLD_REP_PER_MONTH * 0.01f * (month - last);
        player.setRelationship(com.fs.starfarer.api.impl.campaign.ids.Factions.TRITACHYON, Math.min(1f, rel + gain));
        Global.getSector().getCampaignUI().addMessage("The company remembers its friends. Relationship with "
            + "Tri-Tachyon +" + (SOLD_REP_PER_MONTH * (month - last)) + ".", RwStory.DIRECTIVE_COLOR);
    }

    static final String K_SEVER_MONTH = "$rw_severPlateMonth";

    /**
     * "sever": the BRIDLE plate, each time the game's month turns over, indefinitely. Blackmail: Tri-Tachyon pays.
     * Expose: +1 with the Hegemony and the Luddic Church (each up to the maximum). The first comes at the next month.
     */
    private static void tickSeverPlate() {
        String plate = RwStory.str(RwStory.K_SEVER_PLATE);
        if (plate.length() == 0) return;
        com.fs.starfarer.api.campaign.CampaignClockAPI clock = Global.getSector().getClock();
        int month = clock.getCycle() * 12 + clock.getMonth();
        if (!RwStory.mem().contains(K_SEVER_MONTH)) { RwStory.mem().set(K_SEVER_MONTH, month); return; }
        int last = RwStory.mem().getInt(K_SEVER_MONTH);
        if (month <= last) return;
        RwStory.mem().set(K_SEVER_MONTH, month);
        int n = month - last;
        if ("blackmail".equals(plate)) {
            int pay = RwStory.SEVER_BLACKMAIL_MONTHLY * n;
            Global.getSector().getPlayerFleet().getCargo().getCredits().add(pay);
            Global.getSector().getCampaignUI().addMessage("A Tri-Tachyon account you have never heard of pays you "
                + Misc.getDGSCredits(pay) + ". There is no note.", RwStory.DIRECTIVE_COLOR);
        } else {
            com.fs.starfarer.api.campaign.FactionAPI player = Global.getSector().getPlayerFaction();
            float gain = RwStory.SEVER_EXPOSE_REP_PER_MONTH * 0.01f * n;
            for (String f : new String[] {com.fs.starfarer.api.impl.campaign.ids.Factions.HEGEMONY,
                    com.fs.starfarer.api.impl.campaign.ids.Factions.LUDDIC_CHURCH}) {
                float rel = player.getRelationship(f);
                if (rel < 1f) player.setRelationship(f, Math.min(1f, rel + gain));
            }
            Global.getSector().getCampaignUI().addMessage("The plate is still being talked about. Relationship with the "
                + "Hegemony and the Luddic Church +" + (RwStory.SEVER_EXPOSE_REP_PER_MONTH * n) + ".",
                RwStory.HANDLER_COLOR);
        }
    }

    @Override public boolean isDone() { return false; }
    @Override public boolean runWhilePaused() { return false; }
}
