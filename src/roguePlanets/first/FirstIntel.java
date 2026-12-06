package roguePlanets.first;

import java.awt.Color;
import java.util.Set;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * One intel entry that follows "The First" from the marker to the end. Its text and map location follow the stage.
 * It is removed by FirstStoryScript a few days after the story ends (intel needs something to take it away).
 */
public class FirstIntel extends BaseIntelPlugin {

    public static final float DAYS_KEPT_AFTER_END = 10f;
    /** The "truth" ending lists the charted worlds, so that entry stays longer. */
    public static final float DAYS_KEPT_AFTER_TRUTH = 90f;

    public static float daysKept() {
        return "truth".equals(FirstStory.getEnding()) ? DAYS_KEPT_AFTER_TRUTH : DAYS_KEPT_AFTER_END;
    }

    public static FirstIntel get() {
        return (FirstIntel) FirstStory.mem().get(FirstStory.K_INTEL);
    }

    /** Called on every stage change: creates the entry on the first one that needs it, or sends an update. */
    public static void refresh() {
        int stage = FirstStory.getStage();
        if (stage < FirstStory.S_MARKER) return;
        FirstIntel intel = get();
        if (intel == null) {
            intel = new FirstIntel();
            FirstStory.mem().set(FirstStory.K_INTEL, intel);
            Global.getSector().getIntelManager().addIntel(intel, false);
            return;
        }
        intel.sendUpdateIfPlayerHasIntel(null, false);
    }

    /** Takes the entry out of the intel screen for good. */
    public static void removeNow() {
        FirstIntel intel = get();
        if (intel == null) return;
        intel.endImmediately();
        Global.getSector().getIntelManager().removeIntel(intel);
        FirstStory.mem().unset(FirstStory.K_INTEL);
    }

    private static String nameOf(SectorEntityToken e, String fallback) {
        return e == null ? fallback : e.getName();
    }

    @Override
    public String getName() {
        switch (FirstStory.getStage()) {
            case FirstStory.S_MARKER: return "Primacy Contested";
            case FirstStory.S_RELAY: return "The Pathfinder Relay";
            case FirstStory.S_CHALLENGE: return "The Pathfinders";
            case FirstStory.S_RACE:
                if (FirstStory.getRaceResult().length() == 0) return "Race to " + nameOf(FirstStory.getRaceTarget(), "an uncharted world");
                return "The Pathfinder Envoy";
            case FirstStory.S_OTHER:
            case FirstStory.S_FINAL: return "Primacy: Not Held";
            default: return "The First";
        }
    }

    @Override
    public void createIntelInfo(TooltipMakerAPI info, ListInfoMode mode) {
        Color tc = getTitleColor(mode);
        info.addPara(getName(), tc, 0f);
        String line = shortLine();
        if (line != null) info.addPara(BULLET + line, Misc.getGrayColor(), 3f);
    }

    private String shortLine() {
        switch (FirstStory.getStage()) {
            case FirstStory.S_MARKER: return "A beacon at " + nameOf(FirstStory.getFirstPlanet(), "a world you surveyed");
            case FirstStory.S_RELAY: return "Coordinates in the " + FirstStory.systemName(FirstStory.getRelay()) + " system";
            case FirstStory.S_RACE:
                if (FirstStory.getRaceResult().length() == 0) return FirstStory.systemName(FirstStory.getRaceTarget()) + " system";
                return null;
            case FirstStory.S_OTHER:
            case FirstStory.S_FINAL: return FirstStory.systemName(FirstStory.getOtherPlanet()) + " system";
            default: return null;
        }
    }

    @Override
    public void createSmallDescription(TooltipMakerAPI info, float width, float height) {
        Color h = Misc.getHighlightColor();
        float pad = 10f;
        PlanetAPI first = FirstStory.getFirstPlanet();
        switch (FirstStory.getStage()) {
            case FirstStory.S_MARKER:
                info.addPara("A beacon has appeared in orbit around %s, in the %s system, a few days after your fleet "
                    + "surveyed it. It is transmitting on a survey band nobody has used since the Gates went dark.", pad, h,
                    nameOf(first, "a world"), FirstStory.systemName(first));
                break;
            case FirstStory.S_RELAY:
                info.addPara("The Primacy Marker gave the coordinates of a relay in the %s system. Opening its data core "
                    + "will take %s heavy machinery and %s supplies.", pad, h,
                    FirstStory.systemName(FirstStory.getRelay()), "" + FirstScenes.RELAY_MACHINERY, "" + FirstScenes.RELAY_SUPPLIES);
                break;
            case FirstStory.S_CHALLENGE:
                info.addPara("The relay is transmitting. Whoever it was waiting for will know that you came.", pad);
                break;
            case FirstStory.S_RACE: {
                PlanetAPI t = FirstStory.getRaceTarget();
                String r = FirstStory.getRaceResult();
                if (r.length() == 0) {
                    info.addPara("The Pathfinder Envoy has challenged you to a race to %s, in the %s system. Whoever makes "
                        + "orbit first holds primacy.", pad, h, nameOf(t, "an uncharted world"), FirstStory.systemName(t));
                    float left = FirstStory.raceEta() - FirstStory.raceElapsed();
                    if (left > 0f) {
                        info.addPara("The Envoy should make orbit in about %s.", 5f, h, Misc.getStringForDays(Math.max(1, Math.round(left))));
                    }
                } else if ("won".equals(r)) {
                    info.addPara("You reached %s first. The Envoy is close behind you.", pad, h, nameOf(t, "the world"));
                } else {
                    info.addPara("The Envoy reached %s first. It is waiting for you in orbit.", pad, h, nameOf(t, "the world"));
                }
                break;
            }
            case FirstStory.S_OTHER: {
                PlanetAPI o = FirstStory.getOtherPlanet();
                info.addPara("The oldest entry in the Pathfinder Ledger is %s, in the %s system. Its primacy is marked "
                    + "%s. The Pathfinders will not go back. They have asked you to.", pad, h,
                    nameOf(o, "a world"), FirstStory.systemName(o), "NOT HELD");
                break;
            }
            case FirstStory.S_FINAL:
                info.addPara("You have seen what is on %s. The Pathfinder Envoy is waiting for your answer.", pad, h,
                    nameOf(FirstStory.getOtherPlanet(), "that world"));
                break;
            default: {
                String e = FirstStory.getEnding();
                if ("truth".equals(e)) {
                    info.addPara("You told the Pathfinders the truth. The Corps' long survey is over, and their charts "
                        + "are yours. The one they marked by hand:", pad);
                    for (PlanetAPI p : FirstStory.getChartedWorlds()) {
                        info.addPara(BULLET + "%s, " + FirstStory.worldKind(p) + ", " + FirstStory.systemName(p) + " system",
                            3f, h, p.getName());
                    }
                } else if ("faith".equals(e)) {
                    info.addPara("You told the Pathfinders there was nothing there. The Ledger stands, and they keep going.", pad);
                } else if ("witness".equals(e)) {
                    info.addPara("The Pathfinders went down to see it for themselves. Their beacon stands beside the old "
                        + "marker: primacy %s, witnessed.", pad, h, "SECOND");
                } else {
                    info.addPara("The Pathfinders have gone on without you.", pad);
                }
            }
        }
    }

    @Override
    public String getIcon() {
        return Global.getSettings().getSpriteName("intel", "discovered_entity");
    }

    @Override
    public Set<String> getIntelTags(SectorMapAPI map) {
        Set<String> tags = super.getIntelTags(map);
        tags.add(Tags.INTEL_EXPLORATION);
        tags.add(Tags.INTEL_STORY);
        return tags;
    }

    @Override
    public boolean isImportant() {
        return !FirstStory.isOver();
    }

    @Override
    public SectorEntityToken getMapLocation(SectorMapAPI map) {
        SectorEntityToken e;
        switch (FirstStory.getStage()) {
            case FirstStory.S_MARKER: e = FirstStory.getMarker(); break;
            case FirstStory.S_RELAY: e = FirstStory.getRelay(); break;
            case FirstStory.S_RACE: e = FirstStory.getRaceTarget(); break;
            case FirstStory.S_OTHER: e = FirstStory.getOther(); break;
            case FirstStory.S_FINAL:
            case FirstStory.S_DONE: e = FirstStory.getOtherPlanet(); break;
            default: e = null;
        }
        if (e == null || e.getContainingLocation() == null) return null;
        return e;
    }
}
