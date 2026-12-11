package roguePlanets.heldbreath;

import java.util.ArrayList;
import java.util.List;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketConditionAPI;
import com.fs.starfarer.api.campaign.econ.SubmarketAPI;
import com.fs.starfarer.api.campaign.listeners.ListenerUtil;
import com.fs.starfarer.api.characters.AdminData;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Conditions;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import com.fs.starfarer.api.impl.campaign.ids.Submarkets;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.population.PopulationComposition;
import com.fs.starfarer.api.impl.campaign.submarkets.StoragePlugin;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;

/**
 * The Arrival endings: the Halcyon's people found a colony.
 *
 *   "Build it with me" (honest): a colony for the player on a world the player picks, one size larger than a normal new
 *   colony, with Teodor Lusk in the administrator's chair as a stand-in.
 *   "Join [faction]" (honest): a colony for a faction the player is above 0 with, on a world the player picks.
 *   After the lie: their own independent colony, on a world they pick themselves.
 *
 * The colony-founding mirrors vanilla's own (commented-out) Misc.createColonyStatic and Nexerelin's colony fleets
 * (ColonyExpeditionIntel.createColonyStatic), written out here so the story works without Nexerelin.
 *
 * Lusk as stand-in administrator (author's design, 7 Dec), following the Trash King (TrashKingCondition):
 *   - he is set with market.setAdmin() only, never CharacterData.addAdmin(), so he isn't on the hired list and doesn't
 *     count toward the administrator limit;
 *   - a colony with a non-player admin isn't governed personally, so it adds nothing to the mismanagement penalty
 *     (PopulationAndInfrastructure.getMismanagementPenalty counts only colonies whose admin isPlayer());
 *   - he has no skills, so there is no bonus;
 *   - the player can replace him in the colony screen; he is remembered on the market, and landing there offers to ask
 *     him back (rules hb_luskOffer / hb_luskRestore). No time limit and no penalty, unlike the Trash King.
 */
public class HbColony {

    /** On the colony's market: Lusk, kept so he can be asked back after stepping aside. */
    static final String M_LUSK = "$hb_luskPerson";
    /** On the colony's planet entity while Lusk is out of the chair: the rule offers to ask him back. */
    public static final String E_LUSK_AWAY = "$hb_luskAway";

    public static MarketAPI getColony() {
        String id = HbStory.str(HbStory.K_COLONY);
        return id.length() == 0 ? null : Global.getSector().getEconomy().getMarket(id);
    }

    // ---------------------------------------------------------------- which worlds

    /** A world the player can bring the Halcyon's people to: uncolonised, fully surveyed, and free to settle. */
    public static boolean eligible(SectorEntityToken target) {
        if (!(target instanceof PlanetAPI)) return false;
        PlanetAPI p = (PlanetAPI) target;
        if (p.isStar() || p.getMarket() == null) return false;
        MarketAPI m = p.getMarket();
        if (!m.isPlanetConditionMarketOnly()) return false;
        if (m.getSurveyLevel() != MarketAPI.SurveyLevel.FULL) return false;
        if (p.hasTag(Tags.PLANET_NO_COLONIZATION) || Misc.hasUnexploredRuins(m)) return false;
        if (m.getMemoryWithoutUpdate().getBoolean("$nex_do_not_colonize")) return false;
        StarSystemAPI s = p.getStarSystem();
        if (s == null || s.hasTag(Tags.THEME_HIDDEN) || s.hasTag(Tags.SYSTEM_ABYSSAL)) return false;
        if (s.getMemoryWithoutUpdate().getBoolean("$nex_do_not_colonize")) return false;
        return true;
    }

    /**
     * The factions the player can ask them to join (author's rule, 7 Dec): any faction the player is above 0 with.
     * Never the player's own, and only factions that own at least one visible market and show in the intel list, so
     * things like Remnants or Derelicts never appear. Best relationship first.
     */
    public static List<FactionAPI> joinableFactions() {
        List<FactionAPI> out = new ArrayList<FactionAPI>();
        FactionAPI player = Global.getSector().getPlayerFaction();
        for (FactionAPI f : Global.getSector().getAllFactions()) {
            if (f == player || f.isPlayerFaction() || Factions.PLAYER.equals(f.getId())) continue;
            if (!f.isShowInIntelTab()) continue;
            if (f.getRelToPlayer().getRel() <= 0f) continue;
            boolean hasMarket = false;
            for (MarketAPI m : Global.getSector().getEconomy().getMarketsCopy()) {
                if (f.getId().equals(m.getFactionId()) && !m.isHidden()) { hasMarket = true; break; }
            }
            if (hasMarket) out.add(f);
        }
        java.util.Collections.sort(out, (a, b) -> Float.compare(b.getRelToPlayer().getRel(), a.getRelToPlayer().getRel()));
        return out;
    }

    // ---------------------------------------------------------------- founding

    private static MarketAPI found(PlanetAPI planet, String factionId, int size, boolean player) {
        MarketAPI market = planet.getMarket();
        market.setSize(size);
        market.addCondition("population_" + size);
        market.setFactionId(factionId);
        market.setPlanetConditionMarketOnly(false);
        if (market.hasCondition(Conditions.DECIVILIZED)) {
            market.removeCondition(Conditions.DECIVILIZED);
            market.addCondition(Conditions.DECIVILIZED_SUBPOP);
        }
        market.addIndustry(Industries.POPULATION);
        market.addIndustry(Industries.SPACEPORT);
        if (player) {
            market.addSubmarket(Submarkets.LOCAL_RESOURCES);
        } else {
            market.addSubmarket(Submarkets.SUBMARKET_OPEN);
            market.addSubmarket(Submarkets.SUBMARKET_BLACK);
            FactionAPI f = Global.getSector().getFaction(factionId);
            if (f != null) market.getTariff().modifyFlat("generator", f.getTariffFraction());
        }
        market.addSubmarket(Submarkets.SUBMARKET_STORAGE);
        market.setIncoming(new PopulationComposition());
        market.setSurveyLevel(MarketAPI.SurveyLevel.FULL);
        for (MarketConditionAPI cond : market.getConditions()) cond.setSurveyed(true);

        Global.getSector().getEconomy().addMarket(market, true);
        market.getPrimaryEntity().setFaction(factionId);

        if (player) {
            market.setPlayerOwned(true);
            SubmarketAPI storage = market.getSubmarket(Submarkets.SUBMARKET_STORAGE);
            if (storage != null && storage.getPlugin() instanceof StoragePlugin) {
                ((StoragePlugin) storage.getPlugin()).setPlayerPaidToUnlock(true);
            }
        }
        market.reapplyIndustries();
        HbStory.setStr(HbStory.K_COLONY, market.getId());
        market.getMemoryWithoutUpdate().set("$hb_halcyonColony", true);
        if (player) {
            try { ListenerUtil.reportPlayerColonizedPlanet(planet); } catch (Throwable t) { }
        }
        HbStory.log("the Halcyon's people founded a colony on " + planet.getName() + " for " + factionId);
        return market;
    }

    /** An administrator from the faction itself, as Nexerelin gives a new NPC colony. */
    private static void factionAdmin(MarketAPI market, String factionId) {
        FactionAPI f = Global.getSector().getFaction(factionId);
        if (f == null) return;
        PersonAPI p = f.createRandomPerson(HbStory.random);
        p.setRankId(Ranks.CITIZEN);
        p.setPostId(Ranks.POST_ADMINISTRATOR);
        market.addPerson(p);
        market.getCommDirectory().addPerson(p);
        Global.getSector().getImportantPeople().addPerson(p);
        market.setAdmin(p);
    }

    /** "Build it with me": the player's colony, with Lusk in the chair. */
    public static MarketAPI foundForPlayer(PlanetAPI planet) {
        MarketAPI m = found(planet, Factions.PLAYER, HbStory.PLAYER_COLONY_SIZE, true);
        PersonAPI lusk = HbStory.getLusk();
        lusk.setFaction(Factions.PLAYER);
        lusk.setRankId(Ranks.CITIZEN);
        lusk.setPostId(Ranks.POST_ADMINISTRATOR);
        m.getMemoryWithoutUpdate().set(M_LUSK, lusk);
        seatLusk(m);
        return m;
    }

    /** "Join [faction]": the faction's colony. */
    public static MarketAPI foundForFaction(PlanetAPI planet, String factionId) {
        MarketAPI m = found(planet, factionId, HbStory.NPC_COLONY_SIZE, false);
        factionAdmin(m, factionId);
        return m;
    }

    /** After the lie: their own independent colony, on a world they pick themselves near the gate. */
    /** What the Halcyon's people call the world they settle on their own (lie route). */
    public static final String COLONY_NAME = "Halcyon Approach";

    public static MarketAPI foundTheirOwn() {
        PlanetAPI planet = pickOwnWorld();
        if (planet == null) return null;
        String oldName = planet.getName();
        MarketAPI m = found(planet, Factions.INDEPENDENT, HbStory.NPC_COLONY_SIZE, false);
        factionAdmin(m, Factions.INDEPENDENT);
        // 11 Dec, author: they name their new home after the ship. Planet and market both, the way the game's own
        // colony rename does it, so the map label and the colony name agree.
        if (m != null) {
            m.getMemoryWithoutUpdate().set("$hb_originalName", oldName);
            planet.setName(COLONY_NAME);
            m.setName(COLONY_NAME);
        }
        return m;
    }

    /** Uninhabited systems near the gate first (15, then 30 LY, then anywhere); habitable worlds count three times. */
    static PlanetAPI pickOwnWorld() {
        SectorEntityToken gate = HbStory.getGate();
        org.lwjgl.util.vector.Vector2f from = gate != null && gate.getStarSystem() != null
            ? gate.getStarSystem().getLocation() : new org.lwjgl.util.vector.Vector2f();
        float[] ranges = {15f, 30f, 99999f};
        for (float r : ranges) {
            WeightedRandomPicker<PlanetAPI> picker = new WeightedRandomPicker<PlanetAPI>(HbStory.random);
            for (StarSystemAPI s : Global.getSector().getStarSystems()) {
                if (!HbStory.isOpenSystem(s)) continue;
                if (Misc.getDistanceLY(from, s.getLocation()) > r) continue;
                for (PlanetAPI p : s.getPlanets()) {
                    if (p.isStar() || p.isGasGiant() || p.getMarket() == null) continue;
                    MarketAPI m = p.getMarket();
                    if (!m.isPlanetConditionMarketOnly() || p.hasTag(Tags.PLANET_NO_COLONIZATION)) continue;
                    if (Misc.hasRuins(m)) continue;
                    if (m.getMemoryWithoutUpdate().getBoolean("$nex_do_not_colonize")) continue;
                    picker.add(p, m.hasCondition(Conditions.HABITABLE) ? 3f : 1f);
                }
            }
            if (!picker.isEmpty()) return picker.pick();
        }
        return null;
    }

    // ---------------------------------------------------------------- Lusk in the chair

    static PersonAPI luskOf(MarketAPI m) {
        if (m == null) return null;
        Object o = m.getMemoryWithoutUpdate().get(M_LUSK);
        return o instanceof PersonAPI ? (PersonAPI) o : null;
    }

    static boolean luskSeated(MarketAPI m) {
        PersonAPI lusk = luskOf(m);
        return lusk != null && m.getAdmin() != null && lusk.getId().equals(m.getAdmin().getId());
    }

    /** Puts Lusk in the chair and frees anyone of the player's who was holding it (as the Trash King's seat() does). */
    static void seatLusk(MarketAPI m) {
        PersonAPI lusk = luskOf(m);
        if (lusk == null) return;
        try {
            for (AdminData data : Global.getSector().getCharacterData().getAdmins()) {
                if (data.getMarket() == m) data.setMarket(null);
            }
        } catch (Throwable t) {
            // nobody of the player's to free
        }
        m.setAdmin(lusk);
        if (m.getPrimaryEntity() != null) m.getPrimaryEntity().getMemoryWithoutUpdate().unset(E_LUSK_AWAY);
    }

    /** Twice a second from the script: notices when the player has put someone else in Lusk's chair. */
    static void watchLusk() {
        MarketAPI m = getColony();
        if (m == null || luskOf(m) == null || m.getPrimaryEntity() == null) return;
        boolean away = m.isPlayerOwned() && !luskSeated(m);
        if (away) m.getPrimaryEntity().getMemoryWithoutUpdate().set(E_LUSK_AWAY, true);
        else m.getPrimaryEntity().getMemoryWithoutUpdate().unset(E_LUSK_AWAY);
    }

    /** True while Lusk is out of the chair on the colony the player is standing on. */
    public static boolean canAskBack(MarketAPI m) {
        return m != null && m.isPlayerOwned() && luskOf(m) != null && !luskSeated(m);
    }

    /** "Ask Teodor Lusk to take the chair again." */
    public static boolean reinstate(MarketAPI m) {
        if (!canAskBack(m)) return false;
        seatLusk(m);
        return true;
    }

    /** For the faction-colony grant text: "the Hegemony", "Tri-Tachyon", and so on. */
    static String factionName(String id) {
        FactionAPI f = Global.getSector().getFaction(id);
        return f == null ? id : f.getDisplayNameWithArticle();
    }
}
