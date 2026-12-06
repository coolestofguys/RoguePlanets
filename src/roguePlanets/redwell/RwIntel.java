package roguePlanets.redwell;

import java.awt.Color;
import java.util.Set;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.intel.BaseIntelPlugin;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

/**
 * One intel entry that follows "The Red Well" from the first visit to the end. Its text and map location follow the
 * stage. RwScript removes it a while after the story ends (intel needs something to take it away).
 */
public class RwIntel extends BaseIntelPlugin {

    public static final float DAYS_KEPT_AFTER_END = 10f;

    /** The "shelter" and "listen" endings keep their entry while what they give is still useful. */
    public static float daysKept() {
        String e = RwStory.getEnding();
        if (RwStory.END_SHELTER.equals(e)) return 99999f;
        if (RwStory.END_LISTEN.equals(e)) return 99999f;
        return DAYS_KEPT_AFTER_END;
    }

    public static RwIntel get() { return (RwIntel) RwStory.mem().get(RwStory.K_INTEL); }

    /** Called on every stage change: creates the entry on the first one that needs it, or sends an update. */
    public static void refresh() {
        int stage = RwStory.getStage();
        if (stage < RwStory.S_AWAY) return;
        RwIntel intel = get();
        if (intel == null) {
            intel = new RwIntel();
            RwStory.mem().set(RwStory.K_INTEL, intel);
            Global.getSector().getIntelManager().addIntel(intel, false);
            return;
        }
        intel.sendUpdateIfPlayerHasIntel(null, false);
    }

    /** The taming status changed: show the update. */
    public static void refreshTaming() {
        RwIntel intel = get();
        if (intel != null) intel.sendUpdateIfPlayerHasIntel(null, false);
    }

    public static void removeNow() {
        RwIntel intel = get();
        if (intel == null) return;
        intel.endImmediately();
        Global.getSector().getIntelManager().removeIntel(intel);
        RwStory.mem().unset(RwStory.K_INTEL);
    }

    @Override
    public String getName() {
        switch (RwStory.getStage()) {
            case RwStory.S_AWAY:
            case RwStory.S_SUPPLIES:
            case RwStory.S_LESSON:
            case RwStory.S_BETA: return "The Handler";
            case RwStory.S_BLACKBOX: return "The Implant";
            case RwStory.S_VETERAN: return "Project BRIDLE";
            case RwStory.S_CONFRONT: return "Subject 0-11";
            case RwStory.S_RADIANT: return "The Bellwether";
            case RwStory.S_DAMPENER: return "A Better Way";
            case RwStory.S_FOLLOWED: return "Recovery in Progress";
            case RwStory.S_SIEGE: return "The Recovery Directive";
            case RwStory.S_LANTERN: return "Lantern";
            default: return "The Red Well";
        }
    }

    @Override
    public void createIntelInfo(TooltipMakerAPI info, ListInfoMode mode) {
        Color tc = getTitleColor(mode);
        info.addPara(getName(), tc, 0f);
        if (RwStory.getStage() == RwStory.S_BLACKBOX) {
            info.addPara(BULLET + RwStory.systemName(RwStory.getDerelict()) + " system", Misc.getGrayColor(), 3f);
        }
    }

    @Override
    public void createSmallDescription(TooltipMakerAPI info, float width, float height) {
        Color h = Misc.getHighlightColor();
        float pad = 10f;
        switch (RwStory.getStage()) {
            case RwStory.S_AWAY:
                info.addPara("Behind a red gravity well in open hyperspace lies a starless system the Handler calls the "
                    + "Fold, and a herd of Remnant ships with their weapons cold. She sent you away, and told you not to "
                    + "come back unless you were asked.", pad);
                break;
            case RwStory.S_SUPPLIES:
                info.addPara("The Handler asked for %s units of drugs and %s gamma core. Bring them to the Tether, in "
                    + "the Fold.", pad, h, "" + RwStory.ASK_DRUGS, "" + RwStory.ASK_GAMMA);
                break;
            case RwStory.S_LESSON:
                info.addPara("The Handler is calling in a wild Remnant fleet. She wants your help to break it, not "
                    + "destroy it. Tell her at the Tether when you are ready.", pad);
                break;
            case RwStory.S_BETA:
                if (!RwStory.flag(RwStory.K_BETA_ASKED)) {
                    info.addPara("The Handler sent you away again. She said she would send for you when she needs you.",
                        pad);
                } else {
                    info.addPara("The herd is louder with the new ones in it. The Handler asked for %s beta core, for the "
                        + "implant, and %s units of drugs. Bring them to the Tether.", pad, h, "" + RwStory.ASK_BETA,
                        "" + RwDrugs.amount(2));
                }
                break;
            case RwStory.S_RADIANT: {
                CampaignFleetAPI bw = RwFleets.get(RwFleets.K_BELLWETHER);
                if (RwStory.flag(RwFleets.K_BELLWETHER_DEAD)) {
                    info.addPara("The Bellwether is dark. Go back to the Tether.", pad);
                } else {
                    info.addPara("Ilse asked you to find the Bellwether, Project BRIDLE's old flagship: a Radiant that "
                        + "never went quiet. It is somewhere in the %s system, and it will fight.", pad, h,
                        bw != null && bw.getStarSystem() != null ? bw.getStarSystem().getBaseName() : "unknown");
                }
                break;
            }
            case RwStory.S_DAMPENER:
                if (!RwStory.flag("$rw_betterWayHeard")) {
                    info.addPara("A Tri-Tachyon director named Kessane is coming for Ilse, and he means to follow you to "
                        + "her. Go back to the Tether. Whether you tell her is up to you.", pad);
                } else if (RwStory.flag(RwStory.K_DAMPENER)) {
                    info.addPara("You have the dampener. Bring it to Ilse at the Tether.", pad);
                } else {
                    info.addPara("Ilse remembers a neural dampener at BRIDLE's old medical field station, in the %s system. "
                        + "She hopes it might do what the drugs do.", pad, h, RwStory.systemName(RwStory.getStation()));
                }
                break;
            case RwStory.S_BLACKBOX:
                info.addPara("The serial on the Handler's implant leads to a Tri-Tachyon derelict in the %s system. "
                    + "Cutting into its data core will take %s supplies and %s heavy machinery.", pad, h,
                    RwStory.systemName(RwStory.getDerelict()), "" + RwStory.DERELICT_SUPPLIES, "" + RwStory.DERELICT_MACHINERY);
                break;
            case RwStory.S_VETERAN:
                info.addPara("Project BRIDLE was a Tri-Tachyon program from the AI Wars. Someone who served on it might "
                    + "still be drinking in a Tri-Tachyon port.", pad);
                if (RwStory.str(RwVeteranBarEvent.K_MISS).length() > 0) {
                    info.addPara("Nobody at the first port would talk. Try another.", 5f);
                }
                break;
            case RwStory.S_CONFRONT:
                info.addPara("You know what the Handler was. Go back to the Tether and tell her.", pad);
                break;
            case RwStory.S_FOLLOWED:
                info.addPara("The derelict's beacon called someone. Watch for company.", pad);
                break;
            case RwStory.S_SIEGE: {
                String side = RwStory.str(RwStory.K_SIEGE_SIDE);
                if ("defend".equals(side)) info.addPara("You chose to defend the Fold. Break the Recovery Directive.", pad);
                else if ("help".equals(side)) info.addPara("You chose to side with Tri-Tachyon. Break the herd.", pad);
                else if ("aside".equals(side)) info.addPara("You chose to stand aside. Leave the Fold, and let it play out.", pad);
                else info.addPara("The Recovery Directive followed you back from the field station. They are coming "
                    + "through the well behind you.", pad);
                break;
            }
            case RwStory.S_LANTERN:
                if (!RwStory.flag(RwStory.K_AFTERMATH)) info.addPara("The siege is over. She is waiting for you at the Tether.", pad);
                else if (RwDrugs.required(4)) info.addPara("She can't go on without the drugs she asked for.", pad);
                else if (!RwStory.flag(RwStory.K_POD_TOLD)) info.addPara("She has something to tell you. Go to the Tether.", pad);
                else if (RwStory.str(RwStory.K_KESSANE).length() == 0 && RwStory.getBlacksite() != null) {
                    info.addPara("Kessane got away from the siege. He is hiding at a Tri-Tachyon blacksite on %s, in the %s "
                        + "system.", pad, h, RwStory.getBlacksite().getName(), RwStory.systemName(RwStory.getBlacksite()));
                    info.addPara("An operation like this should take no less than %s marines.", 5f, h,
                        "" + RwStory.BLACKSITE_SUGGESTED_MARINES);
                }
                else if (!RwStory.lanternReady()) info.addPara("She asked for a few days. Leave the Fold, and come back.", pad);
                else info.addPara("She is ready to tell you. Go to the Tether.", pad);
                break;
            default: {
                String e = RwStory.getEnding();
                if (RwStory.END_SHELTER.equals(e)) {
                    info.addPara("The Fold endures. Nobody knows who is holding the leash, and for now, nobody is asking.", pad);
                    info.addPara("At the Tether, Ilse sells Remnant hulls at a fair price, and buys AI cores for half again the "
                        + "best turn-in rate. The hulls change every %s days.", 5f, h, "" + (int) RwShop.RESTOCK_DAYS);
                } else if (RwStory.END_RELEASE.equals(e)) {
                    info.addPara("Ilse Varro left the Fold with you. The herd does not know her anymore.", pad);
                    info.addPara("She serves as one of your administrators, with Hypercognition, a skill normally only AI "
                        + "cores have. She asked never to be put on a ship again.", 5f, Misc.getHighlightColor(),
                        "Hypercognition");
                } else if (RwStory.END_LISTEN.equals(e)) {
                    info.addPara("You held the cable. The quiet ones taught you what they know of being tamed, or of "
                        + "taming. You still can't say which.", pad);
                    info.addPara("Open a comm link with any Remnant fleet, and you can reach for the quiet under it. It will "
                        + "escort you for %s, then go back into the dark. You need %s to recover before the next.", 5f, h,
                        (int) RwTaming.escortDays() + " days", (int) RwTaming.cooldownDays() + " days");
                    if (RwTaming.hasEscort() && RwTaming.escortDaysLeft() > 0f) {
                        info.addPara("Your tamed formation will stay for about %s more.", 5f, h,
                            Misc.getStringForDays(Math.max(1, Math.round(RwTaming.escortDaysLeft()))));
                    } else if (RwTaming.cooldownLeft() > 0f) {
                        info.addPara("You can try again in about %s.", 5f, h,
                            Misc.getStringForDays(Math.max(1, Math.round(RwTaming.cooldownLeft()))));
                    } else {
                        info.addPara("You are ready to try again.", 5f, h);
                    }
                } else if (RwStory.END_SEVER.equals(e)) {
                    info.addPara("You tore the cores out of the Tether. The quiet ones are not quiet anymore. "
                        + (RwStory.flag(RwPortEpilogue.K_ABOARD)
                            ? "Ilse is riding with you as far as the next port you dock at. Nothing hurts."
                            : "Ilse walked away at the first port you came to, free, and nothing hurt."), pad);
                    if ("blackmail".equals(RwStory.str(RwStory.K_SEVER_PLATE))) {
                        info.addPara("Tri-Tachyon pays you %s every month to keep the BRIDLE plate quiet.", 5f, h,
                            Misc.getDGSCredits(RwStory.SEVER_BLACKMAIL_MONTHLY));
                    } else if ("expose".equals(RwStory.str(RwStory.K_SEVER_PLATE))) {
                        info.addPara("You made the BRIDLE plate public. Your relationship with the Hegemony and the Luddic "
                            + "Church rises by %s every month.", 5f, h, "" + RwStory.SEVER_EXPOSE_REP_PER_MONTH);
                    }
                } else if (RwStory.END_SOLD.equals(e)) {
                    info.addPara("Tri-Tachyon recovered its property. The red well has gone dark.", pad);
                    info.addPara("Your relationship with Tri-Tachyon rises by %s every month.", 5f, h,
                        "" + RwScript.SOLD_REP_PER_MONTH);
                } else {
                    info.addPara("There is a red gravity well somewhere in hyperspace.", pad);
                }
            }
        }
        int req = RwDrugs.askedOpenRequest();
        if (req > 0 && RwStory.getStage() != RwStory.S_BETA) {
            info.addPara((RwStory.nameKnown() ? "Ilse" : "The Handler") + " asked you for %s units of drugs. Bring "
                + "them to the Tether. She won't go on without them.", pad,
                h, "" + RwDrugs.amount(req));
        }
        if (RwStory.getStage() >= RwStory.S_AWAY && RwStory.getStage() <= RwStory.S_LANTERN) {
            info.addPara("There is no jump-point in the Fold. Use a transverse jump to leave, or ask at the Tether.",
                Misc.getGrayColor(), pad);
        }
    }

    @Override
    public String getIcon() { return Global.getSettings().getSpriteName("intel", "discovered_entity"); }

    @Override
    public Set<String> getIntelTags(SectorMapAPI map) {
        Set<String> tags = super.getIntelTags(map);
        tags.add(Tags.INTEL_EXPLORATION);
        tags.add(Tags.INTEL_STORY);
        return tags;
    }

    @Override
    public boolean isImportant() { return !RwStory.isOver(); }

    @Override
    public SectorEntityToken getMapLocation(SectorMapAPI map) {
        int stage = RwStory.getStage();
        SectorEntityToken e;
        if (stage == RwStory.S_BLACKBOX) e = RwStory.getDerelict();
        else if (stage == RwStory.S_DAMPENER && RwStory.flag("$rw_betterWayHeard") && !RwStory.flag(RwStory.K_DAMPENER))
            e = RwStory.getStation();
        else if (stage == RwStory.S_RADIANT && !RwStory.flag(RwFleets.K_BELLWETHER_DEAD)) {
            CampaignFleetAPI bw = RwFleets.get(RwFleets.K_BELLWETHER);
            e = bw != null && bw.getStarSystem() != null ? bw.getStarSystem().getCenter() : null;
        }
        else if (stage == RwStory.S_LANTERN && RwStory.flag(RwStory.K_POD_TOLD)
            && RwStory.str(RwStory.K_KESSANE).length() == 0 && RwStory.getBlacksite() != null) e = RwStory.getBlacksite();
        else if (stage == RwStory.S_VETERAN || stage == RwStory.S_FOLLOWED) e = null;
        else if (RwStory.wellClosed()) e = null;
        else e = RwStory.getWell();
        if (e == null || e.getContainingLocation() == null) return null;
        return e;
    }
}
