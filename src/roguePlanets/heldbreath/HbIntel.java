package roguePlanets.heldbreath;

import java.awt.Color;
import java.util.Set;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * One intel entry that follows "The Held Breath" from the first answer to the end. Its text and map location follow
 * the stage. HbScript removes it a while after the story ends.
 */
public class HbIntel extends BaseIntelPlugin {

    public static final float DAYS_KEPT_AFTER_END = 10f;

    public static HbIntel get() { return (HbIntel) HbStory.mem().get(HbStory.K_INTEL); }

    /** Called on every stage change: creates the entry on the first stage that needs it, or sends an update. */
    public static void refresh() {
        if (HbStory.getStage() < HbStory.S_REPLY) return;
        HbIntel intel = get();
        if (intel == null) {
            intel = new HbIntel();
            HbStory.mem().set(HbStory.K_INTEL, intel);
            Global.getSector().getIntelManager().addIntel(intel, false);
            return;
        }
        intel.sendUpdateIfPlayerHasIntel(null, false);
    }

    public static void removeNow() {
        HbIntel intel = get();
        if (intel == null) return;
        intel.endImmediately();
        Global.getSector().getIntelManager().removeIntel(intel);
        HbStory.mem().unset(HbStory.K_INTEL);
    }

    @Override
    public String getName() {
        switch (HbStory.getStage()) {
            case HbStory.S_REPLY:
            case HbStory.S_LUSK: return "The Held Breath";
            case HbStory.S_TENDER: return "The Throat Tuner";
            case HbStory.S_TUNE: return "The Throat Tuner";
            case HbStory.S_LETTER: return HbStory.luskErrand() ? "Lusk's Question" : "Wenna Daley's Letter";
            case HbStory.S_RHEE: return "The Halcyon Approach";
            case HbStory.S_TRUTH: return "Captain Vey";
            case HbStory.S_PATH: return "The Throat-Closers";
            case HbStory.S_FINALE: return "The Held Breath";
            case HbStory.S_SETTLE: return "A Home for the Halcyon";
            default: return "The Held Breath";
        }
    }

    @Override
    public void createIntelInfo(TooltipMakerAPI info, ListInfoMode mode) {
        Color tc = getTitleColor(mode);
        info.addPara(getName(), tc, 0f);
        SectorEntityToken t = getMapLocation(null);
        if (t != null && t.getStarSystem() != null) {
            info.addPara(BULLET + t.getStarSystem().getBaseName() + " system", Misc.getGrayColor(), 3f);
        }
    }

    @Override
    public void createSmallDescription(TooltipMakerAPI info, float width, float height) {
        Color h = Misc.getHighlightColor();
        float pad = 10f;
        String gate = HbStory.systemName(HbStory.getGate());
        switch (HbStory.getStage()) {
            case HbStory.S_REPLY:
                info.addPara("The gate in the %s system is glowing from inside its throat. Under the light, an old Domain "
                    + "transponder is broadcasting a hail from a ship called the Halcyon Approach, so slowly that a few words "
                    + "took days. You answered it. A relay buoy on the gate's rim is listening for a reply.", pad, h, gate);
                if (HbStory.daysInStage() >= HbStory.REPLY_DAYS) info.addPara("The reply has arrived. Go back to the gate.", pad);
                break;
            case HbStory.S_LUSK:
                info.addPara("You answered Captain Vey. Something is coming back through the relay buoy at the gate in the %s "
                    + "system.", pad, h, gate);
                if (HbStory.daysInStage() >= HbStory.LUSK_DAYS) info.addPara("The message has arrived. Go back to the gate.", pad);
                break;
            case HbStory.S_TENDER:
                info.addPara("Teodor Lusk, a Gate Authority engineer aboard the Halcyon, needs a throat tuner to bring the ship "
                    + "out. The nearest Gate Authority tender was stationed in the %s system. Cutting into it will take "
                    + "%s supplies and %s heavy machinery.", pad, h, HbStory.systemName(HbStory.getTender()),
                    "" + HbStory.TENDER_SUPPLIES, "" + HbStory.TENDER_MACHINERY);
                break;
            case HbStory.S_TUNE:
                info.addPara("You have the throat tuner. Fit it at the held gate in the %s system.", pad, h, gate);
                break;
            case HbStory.S_LETTER: {
                MarketAPI m = HbStory.letterMarket();
                if (HbStory.luskErrand()) {
                    if (HbStory.flag(HbStory.K_LETTER_FOUND)) {
                        info.addPara("You found what was left of the Halcyon's memory, and recorded it. Send it to Lusk on his "
                            + "private line at the gate in the %s system.", pad, h, gate);
                    } else {
                        info.addPara("Teodor Lusk, the only one aboard who knows the truth, asked you privately to find out "
                            + "whether anyone ever looked for the Halcyon. They sailed from %s.", pad, h,
                            m != null ? m.getName() : "a world he named");
                    }
                } else if (HbStory.flag(HbStory.K_LETTER_FOUND)) {
                    info.addPara("You found Wenna Daley's family and carry their reply. Take it to her at the gate in the %s "
                        + "system.", pad, h, gate);
                } else {
                    info.addPara("Wenna Daley, a passenger aboard the Halcyon, gave you a message for her son. If her family is "
                        + "still anywhere, it would be on %s.", pad, h, m != null ? m.getName() : "her old world");
                }
                break;
            }
            case HbStory.S_RHEE:
                info.addPara("The live channel to the Halcyon Approach is open at the gate in the %s system. Word of the gate's "
                    + "flare is spreading.", pad, h, gate);
                break;
            case HbStory.S_TRUTH:
                info.addPara("Captain Vey wants to talk to you, at the gate in the %s system.", pad, h, gate);
                break;
            case HbStory.S_PATH:
                info.addPara("The Luddic Path has come to seal the gate for good. Keep them away from the gate in the %s "
                    + "system.", pad, h, gate);
                break;
            case HbStory.S_FINALE:
                info.addPara("The tuner is holding steady. Captain Vey is waiting for you at the gate in the %s system.", pad, h, gate);
                break;
            case HbStory.S_SETTLE: {
                String f = HbStory.str(HbStory.K_SETTLE_FOR);
                boolean mine = "player".equals(f);
                info.addPara("The Halcyon Approach is through. Find her people a world: any uncolonised, fully surveyed planet "
                    + "will offer %s.", pad, h, "\"Bring the Halcyon's people here\"");
                info.addPara(mine ? "It will be your colony, starting at size %s, with Teodor Lusk as a stand-in administrator."
                    : "It will be a colony of %s.", pad, h, mine ? "" + HbStory.PLAYER_COLONY_SIZE : HbColony.factionName(f));
                break;
            }
            default: {
                String e = HbStory.getEnding();
                if (HbStory.END_ARRIVAL.equals(e)) info.addPara("The Halcyon Approach came through.", pad);
                else if (HbStory.END_ONWARD.equals(e)) info.addPara("The Halcyon Approach finished her jump.", pad);
                else if (HbStory.END_HELD.equals(e)) info.addPara("The Halcyon Approach is held again. Four minutes, as long as the gate stands.", pad);
                else if (HbStory.END_CUSTODY.equals(e)) info.addPara("The Hegemony took the Halcyon Approach into custody.", pad);
                else if (HbStory.END_CLOSED.equals(e)) info.addPara("You stood aside, and the Luddic Path closed the throat.", pad);
            }
        }
    }

    @Override
    public String getIcon() { return Global.getSettings().getSpriteName("intel", "discovered_entity"); }

    @Override
    public Set<String> getIntelTags(SectorMapAPI map) {
        Set<String> tags = super.getIntelTags(map);
        tags.add(Tags.INTEL_STORY);
        tags.add(Tags.INTEL_EXPLORATION);
        return tags;
    }

    @Override
    public SectorEntityToken getMapLocation(SectorMapAPI map) {
        switch (HbStory.getStage()) {
            case HbStory.S_TENDER: return HbStory.getTender();
            case HbStory.S_LETTER: {
                if (HbStory.flag(HbStory.K_LETTER_FOUND)) return HbStory.getGate();
                MarketAPI m = HbStory.letterMarket();
                return m != null ? m.getPrimaryEntity() : HbStory.getGate();
            }
            case HbStory.S_SETTLE: return null;
            default: return HbStory.getGate();
        }
    }

    @Override
    public boolean shouldRemoveIntel() { return false; }
}
