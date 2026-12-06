package roguePlanets.redwell;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FleetAssignment;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.fleet.FleetMemberType;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.util.Misc;

/**
 * The "listen" ending's reward: what the quiet ones taught the player. Opening a comm link with an ordinary Remnant
 * fleet (not a station) offers to reach for the quiet under its noise. Any such fleet, however strong, goes quiet and
 * escorts the player, as an allied player-side fleet, for escortDays(); then it slips the leash and leaves. Only one at
 * a time, and cooldownDays() must pass after one leaves before the next.
 *
 * The tamed fleet is a fresh copy of the Remnant fleet (same ships, same AI cores), so nothing that managed the old
 * one (Remnant seeding, patrol scripts) keeps pulling at it.
 */
public class RwTaming {

    public static final float ESCORT_DAYS = 30f;
    public static final float COOLDOWN_DAYS = 120f;

    /** What the player did while holding the cable, at the Listen ending. */
    public static final String K_GIFT = "$rw_listenGift";
    public static final String GIFT_PATIENT = "patient"; // stayed still: escorts last longer
    public static final String GIFT_REACH = "reach";     // reached back: recovers sooner
    public static final float PATIENT_ESCORT_DAYS = 60f;
    public static final float REACH_COOLDOWN_DAYS = 60f;

    /** How long an escort stays. */
    public static float escortDays() {
        return GIFT_PATIENT.equals(RwStory.str(K_GIFT)) ? PATIENT_ESCORT_DAYS : ESCORT_DAYS;
    }

    /** How long the player needs to recover after an escort leaves. */
    public static float cooldownDays() {
        return GIFT_REACH.equals(RwStory.str(K_GIFT)) ? REACH_COOLDOWN_DAYS : COOLDOWN_DAYS;
    }
    /** Days an escort can be left behind in another place before it finds the player again. */
    static final float CATCH_UP_DAYS = 0.5f;
    /** The escort always keeps up with the player. */
    static final float ESCORT_BURN = 20f;

    static final String K_PENDING = "$rw_tamePending";      // the Remnant fleet just tamed, swapped once the dialog closes
    static final String K_ESCORT = "$rw_tamedEscort";
    static final String K_ESCORT_STAMP = "$rw_tamedStamp";
    static final String K_END_STAMP = "$rw_tameEndStamp";
    static final String K_APART_SINCE = "$rw_tameApartSince";

    // ---------------------------------------------------------------- can the player tame right now?

    /** The player knows how (the "listen" ending). */
    public static boolean known() {
        return RwStory.isOver() && RwStory.END_LISTEN.equals(RwStory.getEnding());
    }

    public static CampaignFleetAPI getEscort() { return (CampaignFleetAPI) RwStory.mem().get(K_ESCORT); }

    public static boolean hasEscort() {
        CampaignFleetAPI f = getEscort();
        return (f != null && f.isAlive()) || RwStory.mem().contains(K_PENDING);
    }

    public static float cooldownLeft() {
        if (!RwStory.mem().contains(K_END_STAMP)) return 0f;
        return cooldownDays() - Global.getSector().getClock().getElapsedDaysSince(RwStory.mem().getLong(K_END_STAMP));
    }

    public static float escortDaysLeft() {
        if (!RwStory.mem().contains(K_ESCORT_STAMP)) return 0f;
        return escortDays() - Global.getSector().getClock().getElapsedDaysSince(RwStory.mem().getLong(K_ESCORT_STAMP));
    }

    /** A Remnant fleet the technique can work on at all: not a station, not somebody else's story. */
    public static boolean isTameable(CampaignFleetAPI f) {
        if (f == null || f.isStationMode() || f.isPlayerFleet()) return false;
        if (!Factions.REMNANTS.equals(f.getFaction().getId())) return false;
        if (f.getMemoryWithoutUpdate().getBoolean("$isStation")) return false;
        if (f.getMemoryWithoutUpdate().getBoolean("$fwt_wantsThing")) return false;
        return f.getFleetData().getNumMembers() > 0;
    }

    /** Why the technique won't work on this fleet now, or null if it will. */
    public static String reasonNot(CampaignFleetAPI f) {
        if (hasEscort()) return "One of them is already following you. You can't hold two.";
        float cd = cooldownLeft();
        if (cd > 0f) return "You're still worn thin from the last one. Try again in "
            + Misc.getStringForDays(Math.max(1, Math.round(cd))) + ".";
        return null;
    }

    public static boolean ready(CampaignFleetAPI f) {
        return known() && isTameable(f) && reasonNot(f) == null;
    }

    // ---------------------------------------------------------------- taming

    /** Called from the comm link: the fleet goes quiet now, and is swapped for the escort once the dialog closes. */
    public static void tame(CampaignFleetAPI f) {
        com.fs.starfarer.api.campaign.rules.MemoryAPI fm = f.getMemoryWithoutUpdate();
        Misc.makeNonHostileToFaction(f, Factions.PLAYER, 0.5f);
        fm.set(com.fs.starfarer.api.impl.campaign.ids.MemFlags.MEMORY_KEY_MAKE_NON_HOSTILE, true);
        fm.set(com.fs.starfarer.api.impl.campaign.ids.MemFlags.NON_HOSTILE_OVERRIDES_MAKE_HOSTILE, true);
        fm.unset(com.fs.starfarer.api.impl.campaign.ids.MemFlags.MEMORY_KEY_MAKE_AGGRESSIVE);
        fm.set("$rw_tamedSource", true);
        RwStory.mem().set(K_PENDING, f);
    }

    /** Builds the escort: the same ships and cores, now on the player's side. */
    private static CampaignFleetAPI makeEscort(CampaignFleetAPI from) {
        String old = from.getName() == null ? "Ordo" : from.getName();
        String name = "Tamed " + (old.contains("Remnant") ? old : "Remnant " + old);
        CampaignFleetAPI f = Global.getFactory().createEmptyFleet(Factions.PLAYER, name, true);
        f.setNoFactionInName(true);
        for (FleetMemberAPI m : from.getFleetData().getMembersListCopy()) {
            try {
                FleetMemberAPI n = Global.getFactory().createFleetMember(FleetMemberType.SHIP, m.getVariant().clone());
                if (m.getShipName() != null) n.setShipName(m.getShipName());
                if (m.getCaptain() != null && !m.getCaptain().isDefault()) n.setCaptain(m.getCaptain());
                f.getFleetData().addFleetMember(n);
                n.getRepairTracker().setCR(n.getRepairTracker().getMaxCR());
            } catch (Throwable t) {
                Global.getLogger(RwTaming.class).warn("The Red Well: could not copy " + m + " into the tamed escort: " + t);
            }
        }
        if (f.getFleetData().getNumMembers() == 0) return null;
        if (from.getCommander() != null) f.setCommander(from.getCommander());
        f.getFleetData().sort();
        f.getFleetData().setSyncNeeded();
        f.getFleetData().syncIfNeeded();
        f.getMemoryWithoutUpdate().set(RwFleets.F_TALK, true);
        f.getMemoryWithoutUpdate().set(RwFleets.F_KIND, "tamed");
        f.getMemoryWithoutUpdate().set(com.fs.starfarer.api.impl.campaign.ids.MemFlags.MEMORY_KEY_NO_SHIP_RECOVERY, true);
        f.setTransponderOn(true);
        setBurn(f);
        return f;
    }

    private static void setBurn(CampaignFleetAPI f) {
        float slowest = 999f;
        for (FleetMemberAPI m : f.getFleetData().getMembersListCopy()) {
            slowest = Math.min(slowest, m.getStats().getMaxBurnLevel().getModifiedValue());
        }
        if (slowest > 100f) return;
        f.getStats().getFleetwideMaxBurnMod().modifyFlat("rw_tamed", Math.max(0f, ESCORT_BURN - slowest), "Tamed");
    }

    private static void escortPlayer(CampaignFleetAPI f) {
        f.clearAssignments();
        f.addAssignment(FleetAssignment.ORBIT_PASSIVE, Global.getSector().getPlayerFleet(), 1000f, "escorting you");
    }

    private static void placeNearPlayer(CampaignFleetAPI f) {
        CampaignFleetAPI p = Global.getSector().getPlayerFleet();
        LocationAPI loc = p.getContainingLocation();
        if (f.getContainingLocation() != loc) {
            if (f.getContainingLocation() != null) f.getContainingLocation().removeEntity(f);
            loc.addEntity(f);
        }
        Vector2f at = Misc.getPointAtRadius(p.getLocation(), 600f + p.getRadius() + f.getRadius(), RwStory.random);
        f.setLocation(at.x, at.y);
        escortPlayer(f);
    }

    /** "Release it early", or the time is up: it slips the leash and goes back into the dark. */
    public static void release(boolean early) {
        CampaignFleetAPI f = getEscort();
        RwStory.mem().unset(K_ESCORT);
        RwStory.mem().unset(K_ESCORT_STAMP);
        RwStory.mem().unset(K_APART_SINCE);
        RwStory.stamp(K_END_STAMP);
        if (f == null || !f.isAlive()) return;
        f.getMemoryWithoutUpdate().unset(RwFleets.F_TALK);
        f.clearAssignments();
        SectorEntityToken away = f.getContainingLocation().createToken(
            Misc.getPointAtRadius(f.getLocation(), 9000f, RwStory.random));
        f.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN, away, 30f, "going back into the dark");
        if (!early) {
            Global.getSector().getCampaignUI().addMessage("Your tamed Remnant formation has slipped its leash. It turns, "
                + "all at once, and goes back into the dark.", RwStory.LANTERN_COLOR);
        }
    }

    // ---------------------------------------------------------------- every half second (from RwScript, after the story)

    static void tick() {
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        if (player == null) return;

        // a fleet was tamed in the last dialog: swap it for the escort once the dialog has closed
        Object pend = RwStory.mem().get(K_PENDING);
        if (pend instanceof CampaignFleetAPI) {
            if (Global.getSector().getCampaignUI().isShowingDialog() || player.getBattle() != null) return;
            CampaignFleetAPI from = (CampaignFleetAPI) pend;
            RwStory.mem().unset(K_PENDING);
            CampaignFleetAPI escort = from.isAlive() && from.getContainingLocation() != null ? makeEscort(from) : null;
            if (escort == null) { RwStory.stamp(K_END_STAMP); return; }
            LocationAPI loc = from.getContainingLocation();
            Vector2f at = new Vector2f(from.getLocation());
            from.despawn();
            loc.addEntity(escort);
            escort.setLocation(at.x, at.y);
            escortPlayer(escort);
            RwStory.mem().set(K_ESCORT, escort);
            RwStory.stamp(K_ESCORT_STAMP);
            RwIntel.refreshTaming();
            return;
        }

        CampaignFleetAPI f = getEscort();
        if (f == null) return;
        if (!f.isAlive() || f.getFleetData().getNumMembers() == 0) {
            RwStory.mem().unset(K_ESCORT);
            RwStory.mem().unset(K_ESCORT_STAMP);
            RwStory.mem().unset(K_APART_SINCE);
            RwStory.stamp(K_END_STAMP);
            Global.getSector().getCampaignUI().addMessage("Your tamed Remnant formation is gone. Somewhere under the "
                + "static, something goes quiet for good.", RwStory.LANTERN_COLOR);
            return;
        }
        if (escortDaysLeft() <= 0f) { release(false); return; }

        setBurn(f);
        if (f.getContainingLocation() != player.getContainingLocation()) {
            if (player.isInHyperspaceTransition()) return;
            if (!RwStory.mem().contains(K_APART_SINCE)) { RwStory.stamp(K_APART_SINCE); return; }
            if (!RwStory.waited(K_APART_SINCE, CATCH_UP_DAYS)) return;
            RwStory.mem().unset(K_APART_SINCE);
            if (player.getBattle() == null && !Global.getSector().getCampaignUI().isShowingDialog()) placeNearPlayer(f);
            return;
        }
        RwStory.mem().unset(K_APART_SINCE);
        if (f.getBattle() == null && (f.getAI() == null || f.getAI().getCurrentAssignment() == null)) escortPlayer(f);
    }
}
