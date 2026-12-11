package roguePlanets.heldbreath;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketConditionAPI;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * "The Held Breath", Closed ending (author's reward, 8 Dec): the Path's blessing of Ludd, and with it the knowledge of
 * the pilgrim roads. Every world in the Sector with this mod's Pilgrim World condition is fully surveyed, and this
 * entry lists them. It stays in the intel screen as a reference.
 */
public class HbPilgrimIntel extends BaseIntelPlugin {

    public static final String PILGRIM_CONDITION = "pilgrim_world";

    /** Market ids of the Pilgrim Worlds, as they were when the blessing was given. */
    private final List<String> marketIds = new ArrayList<String>();

    /** Every planet in the Sector with the Pilgrim World condition (colonised or not). */
    public static List<MarketAPI> pilgrimWorlds() {
        List<MarketAPI> out = new ArrayList<MarketAPI>();
        for (StarSystemAPI s : Global.getSector().getStarSystems()) {
            for (PlanetAPI p : s.getPlanets()) {
                MarketAPI m = p.getMarket();
                if (m != null && m.hasCondition(PILGRIM_CONDITION)) out.add(m);
            }
        }
        return out;
    }

    /** Surveys every Pilgrim World fully, adds this entry, and returns the worlds (empty if the Sector has none). */
    public static List<MarketAPI> bestow() {
        List<MarketAPI> worlds = pilgrimWorlds();
        if (worlds.isEmpty()) return worlds;
        HbPilgrimIntel intel = new HbPilgrimIntel();
        for (MarketAPI m : worlds) {
            m.setSurveyLevel(MarketAPI.SurveyLevel.FULL);
            for (MarketConditionAPI c : m.getConditions()) c.setSurveyed(true);
            intel.marketIds.add(m.getId());
        }
        Global.getSector().getIntelManager().addIntel(intel, false);
        return worlds;
    }

    private List<MarketAPI> markets() {
        List<MarketAPI> out = new ArrayList<MarketAPI>();
        for (MarketAPI m : pilgrimWorlds()) if (marketIds.contains(m.getId())) out.add(m);
        return out;
    }

    @Override
    public String getName() { return "The Pilgrim Roads"; }

    @Override
    public void createIntelInfo(TooltipMakerAPI info, ListInfoMode mode) {
        Color tc = getTitleColor(mode);
        info.addPara(getName(), tc, 0f);
        info.addPara(BULLET + markets().size() + " Pilgrim Worlds", Misc.getGrayColor(), 3f);
    }

    @Override
    public void createSmallDescription(TooltipMakerAPI info, float width, float height) {
        float pad = 10f;
        info.addPara("Hold-fast Ferrier gave you the blessing of Ludd at the held gate, after you stood aside and let the Path close "
            + "the throat. With it came what the Path keeps of the old pilgrim roads: every holy world from before the "
            + "Collapse. All of them are fully surveyed.", pad);
        Color h = Misc.getHighlightColor();
        for (MarketAPI m : markets()) {
            String sys = m.getStarSystem() != null ? m.getStarSystem().getBaseName() : "an uncharted system";
            info.addPara(BULLET + "%s, in the %s system", 3f, h, m.getName(), sys);
        }
    }

    @Override
    public String getIcon() { return Global.getSettings().getSpriteName("intel", "discovered_entity"); }

    @Override
    public Set<String> getIntelTags(SectorMapAPI map) {
        Set<String> tags = super.getIntelTags(map);
        tags.add(Tags.INTEL_EXPLORATION);
        return tags;
    }

    @Override
    public SectorEntityToken getMapLocation(SectorMapAPI map) {
        List<MarketAPI> m = markets();
        return m.isEmpty() ? null : m.get(0).getPrimaryEntity();
    }

    @Override
    public boolean shouldRemoveIntel() { return false; }
}
