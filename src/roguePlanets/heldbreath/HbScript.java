package roguePlanets.heldbreath;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.util.IntervalUtil;
import com.fs.starfarer.api.util.Misc;

/**
 * Drives "The Held Breath". Registered as a transient script in onGameLoad, separately from the other storylines.
 * The first frame after loading makes sure the gate is chosen and glowing; a talking fleet's approach is checked every
 * frame; everything else about twice a second.
 */
public class HbScript implements EveryFrameScript {

    /** Within this distance of the gate, the one-time sensor line appears. */
    static final float HINT_RANGE = 3000f;
    static final String K_REPLY_TOLD = "$hb_replyTold";
    static final String K_LUSK_TOLD = "$hb_luskTold";
    static final String K_CUSTODY_MONTH = "$hb_custodyMonth";

    private final IntervalUtil tick = new IntervalUtil(0.5f, 0.5f);
    private transient boolean loaded;

    @Override
    public void advance(float amount) {
        if (!loaded) {
            loaded = true;
            try {
                HbStory.ensureWorld();
                if (HbStory.getStage() == HbStory.S_LETTER) HbLetterBarEvent.arm();
            } catch (Throwable t) {
                Global.getLogger(HbScript.class).warn("The Held Breath: could not set up the gate", t);
            }
        }
        if (Global.getSector().isPaused()) return;

        try {
            CampaignFleetAPI talker = HbFleets.getTalker();
            if (talker != null && HbFleets.talkerInRange() && HbStory.isQuietMoment(1500f)) HbScenes.showTalker(talker);
        } catch (Throwable t) {
            Global.getLogger(HbScript.class).warn("The Held Breath: talk check failed: " + t);
        }

        tick.advance(amount);
        if (!tick.intervalElapsed()) return;
        int stage = HbStory.getStage();
        try {
            tickStage(stage);
        } catch (Throwable t) {
            Global.getLogger(HbScript.class).warn("The Held Breath: stage " + stage + " check failed", t);
        }
    }

    private static void message(String text) {
        Global.getSector().getCampaignUI().addMessage(text, HbStory.GLOW_COLOR);
    }

    private void tickStage(int stage) {
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        SectorEntityToken gate = HbStory.getGate();
        if (player == null || gate == null) return;
        dropLostTalker(player);
        HbColony.watchLusk();

        switch (stage) {
            case HbStory.S_NONE:
                tickHint(player, gate);
                return;
            case HbStory.S_REPLY:
                if (!HbStory.flag(K_REPLY_TOLD) && HbStory.daysInStage() >= HbStory.REPLY_DAYS) {
                    HbStory.setFlag(K_REPLY_TOLD);
                    message("Relay buoy, " + HbStory.systemName(gate) + " gate: the Halcyon Approach's reply has finished arriving.");
                    HbIntel.refresh();
                }
                return;
            case HbStory.S_LUSK:
                if (!HbStory.flag(K_LUSK_TOLD) && HbStory.daysInStage() >= HbStory.LUSK_DAYS) {
                    HbStory.setFlag(K_LUSK_TOLD);
                    message("Relay buoy, " + HbStory.systemName(gate) + " gate: a new message from the Halcyon Approach has "
                        + "finished arriving.");
                    HbIntel.refresh();
                }
                return;
            case HbStory.S_TENDER:
                if (!HbStory.alive(HbStory.getTender())) HbStory.placeTender();
                return;
            case HbStory.S_LETTER:
                if (!HbStory.flag(HbStory.K_LETTER_FOUND)) HbLetterBarEvent.arm();
                return;
            case HbStory.S_RHEE:
                tickRhee(player);
                return;
            case HbStory.S_PATH:
                tickPath(player);
                return;
            case HbStory.S_DONE:
                tickDone();
                return;
            default:
        }
    }

    /** A talking fleet the player has left behind in another place goes home; it will come again later. */
    private static void dropLostTalker(CampaignFleetAPI player) {
        CampaignFleetAPI f = HbFleets.getTalker();
        if (f == null || f.getContainingLocation() == player.getContainingLocation()) return;
        HbFleets.clearTalker();
        f.despawn();
    }

    // ---------------------------------------------------------------- stage 0: the hint

    private static void tickHint(CampaignFleetAPI player, SectorEntityToken gate) {
        if (HbStory.flag(HbStory.K_HINTED) || player.getContainingLocation() != gate.getContainingLocation()) return;
        if (Misc.getDistance(player, gate) > HINT_RANGE) return;
        HbStory.setFlag(HbStory.K_HINTED);
        message("Sensors: the gate is emitting. Spectrum matches no record. The light is coming from inside the throat.");
    }

    // ---------------------------------------------------------------- stage 6: Rhee

    private static void tickRhee(CampaignFleetAPI player) {
        boolean atGate = HbStory.playerAtGateSystem();
        if (!atGate && !HbStory.mem().contains(HbStory.K_LEFT_GATE)) HbStory.stamp(HbStory.K_LEFT_GATE);
        if (HbFleets.getTalker() != null) return;
        // at least a week after leaving the gate's system, and never in it (author's change, 7 Dec)
        if (atGate || HbStory.daysAwayFromGate() < HbStory.RHEE_DAYS_AWAY) return;
        if (player.isInHyperspace() || !(player.getContainingLocation() instanceof StarSystemAPI)) return;
        // 10 Dec, author: only in an inhabited system (his return visit stays at the gate, right after the Path fight)
        if (!HbStory.isInhabited((StarSystemAPI) player.getContainingLocation())) return;
        if (!HbStory.isQuietMoment(4000f)) return;
        HbFleets.spawnRhee("rhee");
    }

    // ---------------------------------------------------------------- stage 8: the Path

    private static void tickPath(CampaignFleetAPI player) {
        boolean here = HbStory.playerAtGateSystem();
        CampaignFleetAPI path = HbFleets.get(HbFleets.K_PATH_FLEET);

        if (!HbStory.flag(HbStory.K_PATH_PAID)) {
            if (path == null) {
                if (here && HbStory.isQuietMoment(0f)) {
                    if (HbFleets.spawnPath() != null) {
                        Global.getSector().getCampaignUI().addMessage("Luddic Path contacts, closing on the gate: \"LUDD SHUT THE "
                            + "DOORS. LET THE DEAD STAY DEAD.\"", HbStory.PATH_COLOR);
                    }
                }
                return;
            }
            if (!here) {
                // the player left before it was settled: they'll be back when the player is
                HbFleets.despawn(HbFleets.K_PATH_FLEET);
                return;
            }
            if (HbFleets.alive(path)) HbFleets.enforcePath(path);
            boolean broken = false;
            if (HbFleets.alive(path) && path.getBattle() == null && HbStory.mem().contains(HbFleets.K_PATH_START_FP)) {
                float start = HbStory.mem().getFloat(HbFleets.K_PATH_START_FP);
                broken = start > 0f && path.getFleetPoints() <= start * 0.3f;
            }
            if (HbFleets.alive(path) && !broken) return;
            if (broken) path.despawn();
            HbStory.mem().unset(HbFleets.K_PATH_FLEET);
            HbStory.setFlag(HbStory.K_PATH_PAID);
            int bounty = HbFleets.pathBounty();
            player.getCargo().getCredits().add(bounty);
            Global.getSector().getCampaignUI().addMessage("The Path force is broken. A standing bounty on the cell pays out: "
                + Misc.getDGSCredits(bounty) + ".", Misc.getPositiveHighlightColor());
            return;
        }

        // the Path is dealt with. If the player refused Rhee, he comes back once, at the gate, to ask again.
        if ("refused".equals(HbStory.str(HbStory.K_RHEE)) && !HbStory.flag(HbStory.K_RHEE_RETURNED)) {
            if (HbFleets.getTalker() == null && here && HbStory.isQuietMoment(2000f)) HbFleets.spawnRhee("rheeReturn");
            return;
        }
        HbStory.setStage(HbStory.S_FINALE);
    }

    // ---------------------------------------------------------------- after the ending

    private static void tickDone() {
        if (HbStory.END_CUSTODY.equals(HbStory.getEnding())) tickCustodyRep();
        HbIntel intel = HbIntel.get();
        if (intel != null && HbStory.daysSinceDone() >= HbIntel.DAYS_KEPT_AFTER_END) HbIntel.removeNow();
    }

    /** Custody: +1 with the Hegemony each time the game's month turns over, indefinitely (like the Red Well's Sell her). */
    private static void tickCustodyRep() {
        com.fs.starfarer.api.campaign.CampaignClockAPI clock = Global.getSector().getClock();
        int month = clock.getCycle() * 12 + clock.getMonth();
        if (!HbStory.mem().contains(K_CUSTODY_MONTH)) { HbStory.mem().set(K_CUSTODY_MONTH, month); return; }
        int last = HbStory.mem().getInt(K_CUSTODY_MONTH);
        if (month <= last) return;
        HbStory.mem().set(K_CUSTODY_MONTH, month);
        com.fs.starfarer.api.campaign.FactionAPI player = Global.getSector().getPlayerFaction();
        float rel = player.getRelationship(Factions.HEGEMONY);
        if (rel >= 1f) return;
        float gain = HbStory.CUSTODY_REP_PER_MONTH * 0.01f * (month - last);
        player.setRelationship(Factions.HEGEMONY, Math.min(1f, rel + gain));
        Global.getSector().getCampaignUI().addMessage("The Office of Domain Continuity remembers its friends. Relationship "
            + "with the Hegemony +" + (HbStory.CUSTODY_REP_PER_MONTH * (month - last)) + ".", HbStory.RHEE_COLOR);
    }

    @Override public boolean isDone() { return false; }
    @Override public boolean runWhilePaused() { return false; }
}
