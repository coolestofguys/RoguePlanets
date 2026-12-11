package roguePlanets;

import java.util.List;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BattleAPI;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.combat.BaseEveryFrameCombatPlugin;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.MutableShipStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import com.fs.starfarer.api.input.InputEventAPI;

import roguePlanets.econ.conditions.ProtoplanetaryDiskCondition;

/**
 * Protoplanetary Disk, "shrouded in dust" (author, 10 Dec). Registered in data/config/settings.json.
 * When an Orbital Station, Battle Station or Star Fortress belonging to a Protoplanetary Disk world fights, every ship
 * on the other side (fighters included) has its ballistic and energy weapon range and its sight range cut for the rest
 * of the battle. The station is found by its fleet's $stationMarket memory, which the game's OrbitalStation sets.
 * Missions and the simulator are left alone.
 */
public class DustShroudPlugin extends BaseEveryFrameCombatPlugin {

    private static final String MOD_ID = "rp_dust_shroud";

    private CombatEngineAPI engine;
    private boolean campaign;
    /** The side the shrouded station fights on (0 or 1), or -1 until one is found. */
    private int stationSide = -1;
    private float lookTimer = 0f;
    private final Object statusKey = new Object();
    private final Object statusKey2 = new Object();

    @Override
    public void init(CombatEngineAPI engine) {
        this.engine = engine;
        campaign = engine != null && engine.isInCampaign() && !engine.isSimulation() && Global.getSector() != null;
    }

    /** The colony a station ship belongs to, or null if this isn't a colony's station. */
    private static MarketAPI stationMarket(ShipAPI ship) {
        FleetMemberAPI member = ship.getFleetMember();
        if (member == null || member.getFleetData() == null) return null;
        return fleetMarket(member.getFleetData().getFleet());
    }

    /**
     * The colony a station fleet belongs to. 11 Dec, after play-testing: the game's $stationMarket marker isn't always
     * there (the game clears it when it removes a station fleet, and a second fight with a station that had just been
     * beaten had none), so the planet or station entity the fleet orbits is asked too.
     */
    private static MarketAPI fleetMarket(CampaignFleetAPI fleet) {
        if (fleet == null) return null;
        Object m = fleet.getMemoryWithoutUpdate().get(MemFlags.STATION_MARKET);
        if (m instanceof MarketAPI) return (MarketAPI) m;
        SectorEntityToken focus = fleet.getOrbitFocus();
        if (focus != null && focus.getMarket() != null && !focus.getMarket().isPlanetConditionMarketOnly()) return focus.getMarket();
        return null;
    }

    /** Last resort: a disk colony with a station in the system where the player is fighting, close to the player. */
    private static MarketAPI nearbyDiskColony() {
        CampaignFleetAPI pf = Global.getSector().getPlayerFleet();
        if (pf == null || pf.getContainingLocation() == null) return null;
        for (MarketAPI m : Misc.getMarketsInLocation(pf.getContainingLocation())) {
            if (m.isPlanetConditionMarketOnly() || !m.hasCondition(ProtoplanetaryDiskCondition.CONDITION_ID)) continue;
            if (m.getPrimaryEntity() == null || Misc.getDistance(pf, m.getPrimaryEntity()) > 3000f) continue;
            for (Industry ind : m.getIndustries()) if (ind.getSpec().hasTag(Industries.TAG_STATION)) return m;
        }
        return null;
    }

    private static boolean shrouded(CampaignFleetAPI fleet) {
        MarketAPI m = fleetMarket(fleet);
        return m != null && m.hasCondition(ProtoplanetaryDiskCondition.CONDITION_ID);
    }

    private void lookForStation() {
        for (ShipAPI ship : engine.getShips()) {
            if (!ship.isStation() || ship.isHulk()) continue;
            MarketAPI market = stationMarket(ship);
            if (market != null && market.hasCondition(ProtoplanetaryDiskCondition.CONDITION_ID)) {
                stationSide = ship.getOwner();
                found("station ship " + ship.getHullSpec().getHullName());
                return;
            }
        }
        // 11 Dec, second way (author couldn't tell whether it was working): the station fleet in the player's
        // campaign battle. In combat the player's side is always owner 0.
        CampaignFleetAPI pf = Global.getSector().getPlayerFleet();
        BattleAPI battle = pf != null ? pf.getBattle() : null;
        if (battle != null) {
            for (CampaignFleetAPI f : battle.getBothSides()) {
                if (!shrouded(f)) continue;
                boolean withPlayer = battle.getPlayerSide() != null && battle.getPlayerSide().contains(f);
                stationSide = withPlayer ? 0 : 1;
                found("station fleet " + f.getName());
                return;
            }
        }
        // third way: a station ship is fighting, and there's a disk colony with a station right where the player is
        MarketAPI near = nearbyDiskColony();
        if (near == null) return;
        for (ShipAPI ship : engine.getShips()) {
            if (!ship.isStation() || ship.isHulk() || ship.getOwner() > 1) continue;
            stationSide = ship.getOwner();
            found("station ship " + ship.getHullSpec().getHullName() + " near " + near.getName());
            return;
        }
    }

    /** For play-testing: which stations and station fleets were in the battle, and why none counted. */
    private void logNotFound() {
        StringBuilder sb = new StringBuilder("Dust shroud: not active in this battle.");
        for (ShipAPI ship : engine.getShips()) {
            if (!ship.isStation()) continue;
            MarketAPI m = stationMarket(ship);
            sb.append(" Station ship ").append(ship.getHullSpec().getHullName()).append(" (side ").append(ship.getOwner())
              .append("): market ").append(m == null ? "none found" : m.getName() + ", disk condition "
                  + m.hasCondition(ProtoplanetaryDiskCondition.CONDITION_ID)).append(".");
        }
        CampaignFleetAPI pf = Global.getSector().getPlayerFleet();
        BattleAPI battle = pf != null ? pf.getBattle() : null;
        if (battle != null) {
            for (CampaignFleetAPI f : battle.getBothSides()) {
                Object m = f.getMemoryWithoutUpdate().get(MemFlags.STATION_MARKET);
                if (m instanceof MarketAPI) sb.append(" Station fleet ").append(f.getName()).append(": market ")
                    .append(((MarketAPI) m).getName()).append(", disk condition ")
                    .append(((MarketAPI) m).hasCondition(ProtoplanetaryDiskCondition.CONDITION_ID)).append(".");
            }
        } else {
            sb.append(" No campaign battle found.");
        }
        Global.getLogger(DustShroudPlugin.class).info(sb.toString());
    }

    private void found(String what) {
        Global.getLogger(DustShroudPlugin.class).info("Dust shroud: active (" + what + "); side "
            + (stationSide == 0 ? "player" : "enemy") + " is shrouded, the other side gets "
            + ProtoplanetaryDiskCondition.ATTACKER_RANGE_MULT + "x ballistic/energy range and "
            + ProtoplanetaryDiskCondition.ATTACKER_SIGHT_MULT + "x sight");
    }

    @Override
    public void advance(float amount, List<InputEventAPI> events) {
        if (!campaign || engine == null) return;
        try {
            if (stationSide < 0) {
                // stations deploy at the start, so a few looks early on are enough
                if (engine.getTotalElapsedTime(false) > 10f) {
                    campaign = false;
                    logNotFound();
                    return;
                }
                lookTimer -= amount;
                if (lookTimer > 0f) return;
                lookTimer = 0.5f;
                lookForStation();
                if (stationSide < 0) return;
            }

            for (ShipAPI ship : engine.getShips()) {
                if (ship.isHulk() || ship.getOwner() == stationSide || ship.getOwner() > 1) continue;
                MutableShipStatsAPI stats = ship.getMutableStats();
                stats.getBallisticWeaponRangeBonus().modifyMult(MOD_ID, ProtoplanetaryDiskCondition.ATTACKER_RANGE_MULT);
                stats.getEnergyWeaponRangeBonus().modifyMult(MOD_ID, ProtoplanetaryDiskCondition.ATTACKER_RANGE_MULT);
                stats.getSightRadiusMod().modifyMult(MOD_ID, ProtoplanetaryDiskCondition.ATTACKER_SIGHT_MULT);
            }

            ShipAPI player = engine.getPlayerShip();
            if (player != null) {
                String range = Math.round((ProtoplanetaryDiskCondition.ATTACKER_RANGE_MULT - 1f) * 100f) + "%";
                String sight = Math.round((ProtoplanetaryDiskCondition.ATTACKER_SIGHT_MULT - 1f) * 100f) + "%";
                String icon = "graphics/icons/hullsys/damper_field.png";
                // 11 Dec, after play-testing: one long line overlapped other combat text, so two short ones
                if (player.getOwner() != stationSide) {
                    engine.maintainStatusForPlayerShip(statusKey, icon, "Protoplanetary dust", range + " weapon range", true);
                    engine.maintainStatusForPlayerShip(statusKey2, icon, "Protoplanetary dust", sight + " sight range", true);
                } else {
                    engine.maintainStatusForPlayerShip(statusKey, icon, "Shrouded in dust", "enemy weapon range " + range, false);
                    engine.maintainStatusForPlayerShip(statusKey2, icon, "Shrouded in dust", "enemy sight range " + sight, false);
                }
            }
        } catch (Throwable t) {
            campaign = false;
            Global.getLogger(DustShroudPlugin.class).warn("Dust shroud: " + t);
        }
    }
}
