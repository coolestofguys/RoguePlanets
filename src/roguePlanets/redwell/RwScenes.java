package roguePlanets.redwell;

import java.util.HashSet;
import java.util.Set;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.fleet.FleetMemberType;
import com.fs.starfarer.api.impl.campaign.DModManager;
import com.fs.starfarer.api.impl.campaign.ids.HullMods;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.loading.VariantSource;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Personalities;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import com.fs.starfarer.api.impl.campaign.ids.Skills;
import com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity;
import com.fs.starfarer.api.util.Misc;

/**
 * Every conversation in "The Red Well". Long scenes are split into short parts with a "next" choice, and the text is
 * never wiped. Nothing here says who is taming whom: every scene leaves both readings open.
 */
public class RwScenes {

    // ---------------------------------------------------------------- entry points

    /** From the rules (rw_entityOpen, rw_quietComm): the Tether, the derelict, or one of the story's fleets. */
    public static boolean open(InteractionDialogAPI dialog, SectorEntityToken target) {
        if (dialog == null || target == null) return false;
        RwDialogue d = null;
        if (target instanceof CampaignFleetAPI) {
            CampaignFleetAPI f = (CampaignFleetAPI) target;
            if (f == RwFleets.getTalker()) d = talkerScene(f, RwFleets.talkScene());
            else d = quietFleetScene(f);
        } else {
            String kind = target.getMemoryWithoutUpdate().getString(RwStory.E_KIND);
            if ("tether".equals(kind)) d = tetherScene();
            else if ("derelict".equals(kind)) d = derelictScene();
            else if ("station".equals(kind)) d = stationScene();
            else if ("blacksite".equals(kind)) d = blacksiteScene(target);
        }
        if (d == null) return false;
        d.takeOver(dialog);
        return true;
    }

    /** From the script: a fleet has reached the player and opens its talk. */
    static boolean showTalker(CampaignFleetAPI f) {
        RwDialogue d = talkerScene(f, RwFleets.talkScene());
        return d != null && d.show(f);
    }

    /** From the script: the Tether hails the player. */
    static boolean showTetherHail(String scene) {
        SectorEntityToken t = RwStory.getTether();
        if (t == null) return false;
        RwDialogue d;
        if ("meet".equals(scene)) d = meetScene(true);
        else if ("gentle".equals(scene)) d = gentleScene();
        else if ("afterDefend".equals(scene)) d = afterDefendScene();
        else if ("sold".equals(scene)) d = soldScene();
        else return false;
        return d.show(t);
    }

    // ---------------------------------------------------------------- small helpers

    private static TextPanelAPI text(RwDialogue d) { return d.getDialog().getTextPanel(); }
    private static PersonAPI ilse() { return RwStory.getHandler(); }
    private static CargoAPI cargo() { return Global.getSector().getPlayerFleet().getCargo(); }
    private static int have(String id) { return (int) cargo().getCommodityQuantity(id); }

    private static void take(RwDialogue d, String id, int qty) {
        cargo().removeCommodity(id, qty);
        AddRemoveCommodity.addCommodityLossText(id, qty, text(d));
    }

    private static void give(RwDialogue d, String id, int qty) {
        cargo().addCommodity(id, qty);
        AddRemoveCommodity.addCommodityGainText(id, qty, text(d));
    }

    /**
     * A ship for the player's fleet, with its own copy of the variant. coreId: an AI core captain, or null. noPenalty:
     * flies without the Automated Ships skill.
     */
    private static FleetMemberAPI giveShip(RwDialogue d, String variant, String hull, String name, String coreId,
                                           boolean noPenalty) {
        String v = Global.getSettings().doesVariantExist(variant) ? variant : hull;
        FleetMemberAPI m = Global.getSettings().createFleetMember(FleetMemberType.SHIP, v);
        ShipVariantAPI var = m.getVariant().clone();
        var.setSource(VariantSource.REFIT);
        if (noPenalty) var.addTag(Tags.TAG_AUTOMATED_NO_PENALTY);
        m.setVariant(var, false, true);
        m.setShipName(name);
        if (coreId != null) m.setCaptain(Misc.getAICoreOfficerPlugin(coreId).createPerson(coreId, Factions.PLAYER, RwStory.random));
        Global.getSector().getPlayerFleet().getFleetData().addFleetMember(m);
        m.getRepairTracker().setCR(m.getRepairTracker().getMaxCR());
        AddRemoveCommodity.addFleetMemberGainText(m, text(d));
        return m;
    }

    private static void highlight(RwDialogue d, String s) {
        text(d).addParagraph(s, Misc.getHighlightColor());
    }

    /** Adds the "ask for a way out" choice to a Tether node (for a player with no fuel for a transverse jump). */
    private static void wayOut(RwDialogue.Node n) {
        n.choice("Ask to be let out of the Fold", "wayout").gray()
            .visibleIf(() -> !RwStory.wellClosed() && !RwDrugs.askWaiting());   // not with a request still to make
    }

    private static void addWayOutNode(RwDialogue d) {
        d.node("wayout")
            .say("The formations nearest the Tether shift, slow and deliberate, until they make a corridor of hulls "
                + "pointing out into the dark. Something pushes. It doesn't feel like engines.")
            .choice("Let them", null).run(RwStory::pushPlayerOut).noTail();
    }

    // ---------------------------------------------------------------- stage 1: the first meeting

    /** The Tether hails the player on their first visit. */
    static RwDialogue meetScene(boolean hail) {
        RwDialogue d = new RwDialogue("m0", "Leave");
        Set<String> asked = new HashSet<String>();
        d.onEnd(() -> {
            if (RwStory.getStage() == RwStory.S_ARRIVED) {
                if (RwStory.str(RwStory.K_TONE).length() == 0) RwStory.setStr(RwStory.K_TONE, "quiet");
                RwStory.setStage(RwStory.S_AWAY);
            }
        });

        d.node("m0").showEntity()
            .say("The jump spits you out into a dark that isn't quite dark. There is no star here. The light comes from "
                + "nowhere in particular, a dim red, like the inside of a closed eyelid.")
            .say("Sensors resolve the contacts one by one. Remnant. Five formations, drifting around a broken station in "
                + "slow, overlapping circles. Your tactical officer's hand is already over the alert key.")
            .say("None of them turn toward you. Their weapons are cold.")
            .colored(hail ? "Then the station hails you." : "The station's comm light is already blinking.", Misc.getHighlightColor())
            .choice("Answer", "m1");

        d.node("m1").person(ilse())
            .say("The woman on the screen is somewhere past forty and badly lit. A cable runs from behind her ear into the "
                + "dark beyond the frame. Behind her, through a viewport, a Remnant frigate holds perfectly still.")
            .ilse("You found the well. Most people don't look at it long enough.")
            .ilse("I'm going to ask you once, nicely. Turn around. Jump out. Don't tell anyone what you saw.")
            .choice("Next", "hub").quiet();

        RwDialogue.Node hub = d.node("hub");
        hub.choice("\"Who are you?\"", "who").visibleIf(() -> !asked.contains("who")).run(() -> asked.add("who"));
        hub.choice("\"Those are Remnant ships.\"", "them").visibleIf(() -> !asked.contains("them")).run(() -> asked.add("them"));
        hub.choice("\"What is this place?\"", "place").visibleIf(() -> !asked.contains("place")).run(() -> asked.add("place"));
        hub.choice("Agree to leave quietly", "leave").gray().run(() -> RwStory.setStr(RwStory.K_TONE, "quiet"));
        hub.choice("\"I don't take orders from strangers.\"", "threat").run(() -> RwStory.setStr(RwStory.K_TONE, "threat"));

        d.node("who")
            .ilse("Someone who got here first.")
            .say("Her eyes slide to one side, to something outside the frame. She waits, the way people wait for the end "
                + "of a sentence nobody else can hear.")
            .ilse("The Handler. If you need to call me something. You won't.")
            .choice("Next", "hub").quiet();

        d.node("them")
            .ilse("They were. Now they're quiet. They don't fire unless I let them.")
            .say("Outside her viewport the frigate turns a few degrees, toward the camera, and stops. She doesn't look at it.")
            .ilse("...Unless I let them.")
            .choice("Next", "hub").quiet();

        d.node("place")
            .ilse("Nowhere. It doesn't have a star, so it doesn't have a name. I call it the Fold. That's what you keep "
                + "a herd in.")
            .say("Something in the formations behind her shifts, all at once, the way a flock turns.")
            .ilse("It's a joke. They don't get it either.")
            .choice("Next", "hub").quiet();

        d.node("leave")
            .ilse("Good. That's good.")
            .say("She reaches for the cut-off, then hesitates.")
            .ilse("Don't come back here on your own. If I want you, you'll know.")
            .say("The channel closes. The nearest formation drifts aside to leave you a clear line out. Nobody gave it an "
                + "order that you heard.")
            .colored("There is no jump-point here. A transverse jump will take you back out to hyperspace.", Misc.getGrayColor());

        d.node("threat")
            .say("On the screen, she doesn't move. Outside, every formation in the Fold turns to face your fleet at once, "
                + "smooth as a held breath. Nothing powers up. Nothing has to.")
            .ilse("I didn't do that.")
            .say("A pause.")
            .ilse("I didn't have to. Go home, captain. Don't come back unless you're asked.")
            .say("The channel closes.")
            .colored("There is no jump-point here. A transverse jump will take you back out to hyperspace.", Misc.getGrayColor());
        return d;
    }

    // ---------------------------------------------------------------- the Tether, at each stage

    static RwDialogue tetherScene() {
        // arriving with drugs she asked for: that docking is the handover, and the stage's scene comes next time
        RwDialogue d = RwDrugs.handoverAtDock();
        // docking again before she could call the player back: this docking is her request
        if (d == null) d = RwDrugs.askAtDock();
        if (d == null) d = tetherSceneFor(RwStory.getStage());
        // drug business never shares a conversation with a story scene: she calls the player back for it afterwards
        d.alsoOnEnd(RwDrugs::talkEnded);
        return d;
    }

    private static RwDialogue tetherSceneFor(int stage) {
        switch (stage) {
            case RwStory.S_NONE:
            case RwStory.S_ARRIVED: return meetScene(false);
            case RwStory.S_SUPPLIES: return deliverScene();
            case RwStory.S_LESSON:
                if (RwStory.flag(RwScript.K_LESSON_WON)) return gentleScene();
                return lessonScene();
            case RwStory.S_BETA:
                if (!RwStory.flag(RwStory.K_BETA_ASKED)) return waitingTether(stage);
                return betaScene();
            case RwStory.S_CONFRONT: return confrontScene();
            case RwStory.S_RADIANT:
                if (RwStory.flag(RwFleets.K_BELLWETHER_DEAD)) return bellwetherAfterScene();
                return waitingTether(stage);
            case RwStory.S_SIEGE:
                if (RwStory.str(RwStory.K_SIEGE_SIDE).length() > 0) return shortTether(
                    "The Tether's docking clamps stay shut. On the comm there is only noise, and under the noise, "
                    + "something counting.", false);
                return shortTether("Her voice comes over the comm before you can hail. \"They're close. I can feel them "
                    + "the way you feel weather. Whatever you're going to do, don't do it here.\"",
                    "\"They're close,\" she says. \"I can feel them the way you feel weather. Whatever you're going to do, "
                    + "don't do it here.\"", false);
            case RwStory.S_DAMPENER:
                if (RwStory.flag(RwStory.K_DAMPENER)) return dampenerScene();
                if (!RwStory.flag("$rw_betterWayHeard")) {
                    RwDialogue held = RwDrugs.gate(3);
                    return held != null ? held : betterWayScene();
                }
                return waitingTether(stage);
            case RwStory.S_LANTERN:
                if (!RwStory.flag(RwStory.K_AFTERMATH)) return aftermathScene();
                // the 80, the pod and the blacksite can happen right away; only the Lantern finale needs the few days
                RwDialogue held = RwDrugs.gate(4);
                if (held != null) return held;
                if (!RwStory.flag(RwStory.K_POD_TOLD)) return podScene();
                if (RwStory.str(RwStory.K_KESSANE).length() == 0 && RwStory.getBlacksite() != null) {
                    return shortTether("\"Did you find him?\" she asks, before you're through the airlock. Then she "
                        + "sees your face. \"Not yet. All right. He's on " + RwStory.getBlacksite().getName() + ", in the "
                        + RwStory.systemName(RwStory.getBlacksite()) + " system. He isn't going anywhere. Neither am I.\"",
                        true);
                }
                if (!RwStory.lanternReady()) return shortTether("The clamps stay shut. Her voice on the comm is very tired. "
                    + "\"Not yet. A few more days. I need to be sure before I tell you.\"",
                    "She looks very tired. \"Not yet. A few more days. I need to be sure before I tell you.\"", true);
                return lanternScene();
            case RwStory.S_DONE: return afterScene();
            default:
                return waitingTether(stage);
        }
    }

    /** A required batch she asked for, and the player doesn't have it: she won't go on without it. */
    static RwDialogue drugsMissing(int n) {
        if (n == 3) {
            return shortTether("She meets you at the airlock and looks at your hands before your face. \"You didn't bring "
                + "them.\" It isn't an accusation. She sounds like someone counting how many days are left. \"Sixty. "
                + "Please. I can't hear anything else over it right now. Whatever you came to tell me, it can wait until "
                + "then.\"", true);
        }
        return shortTether("The clamps stay shut. Her voice on the comm is thin. \"Did you bring them? The eighty?\" A "
            + "long pause. \"I can't tell you what I need to tell you without them. I can't be awake for it. Please.\"",
            true);
    }

    /** A required batch she can't ask for yet (she hasn't been without long enough): come back in a few days. */
    static RwDialogue drugsNotYet(int n) {
        if (n == 3) {
            return shortTether("The clamps stay shut. Her voice on the comm is very tired. \"Not now. Give me a few days. "
                + "I'm not... I'm not good company right now.\"", true);
        }
        return shortTether("The clamps stay shut. Her voice on the comm is very tired. \"Not yet. A few more days. I need "
            + "to be sure before I tell you.\"", true);
    }

    /** One paragraph and a way to leave. */
    private static RwDialogue shortTether(String line, boolean withWayOut) {
        return shortTether(line, line, withWayOut);
    }

    /** bridge: the same moment in person, when the drug business came first this visit. */
    private static RwDialogue shortTether(String line, String bridge, boolean withWayOut) {
        RwDialogue d = new RwDialogue("t0", "Leave");
        RwDialogue.Node n = d.node("t0").showEntity().arrival(line, bridge);
        if (withWayOut) { wayOut(n); n.choice("Leave", null).quiet(); addWayOutNode(d); }
        return d;
    }

    private static RwDialogue waitingTether(int stage) {
        String line, bridge = null;
        switch (stage) {
            case RwStory.S_AWAY:
                line = "The docking clamps stay closed. Her voice comes over the comm: \"I told you. When I want you, you'll "
                    + "know.\" A pause. \"They're still deciding about you. So am I.\"";
                break;
            case RwStory.S_BETA:
                line = "The docking clamps stay closed. Her voice comes over the comm, very tired: \"Not yet. I said I'd "
                    + "send for you. Go and be somewhere else for a while.\"";
                break;
            case RwStory.S_BLACKBOX:
                line = "\"You have the coordinates,\" she says, and doesn't open the clamps. \"Go or don't. I've lived a "
                    + "long time without knowing.\" Behind her, the formations hold very still, as if they're listening for "
                    + "your answer too.";
                bridge = "\"You have the coordinates,\" she says. \"Go or don't. I've lived a long time without knowing.\" "
                    + "Out past the viewport the formations hold very still, as if they're listening for your answer too.";
                break;
            case RwStory.S_VETERAN:
                line = "\"Whatever was in there, I don't want to hear it from a data core,\" she says. \"Find somebody who "
                    + "remembers. Then come back and tell me to my face.\"";
                break;
            case RwStory.S_RADIANT:
                line = "\"You know where it is,\" she says. Behind her, all five formations are turned the same way, toward "
                    + "something a long way off. \"I can still hear it. Please.\"";
                break;
            case RwStory.S_DAMPENER:
                line = "\"Did you find it?\" she asks before you're through the airlock. Then, quieter: \"It's all right if "
                    + "you didn't. I've managed without it this long.\"";
                bridge = "\"Did you find the dampener?\" she asks. Then, quieter: \"It's all right if you didn't. I've "
                    + "managed without it this long.\"";
                break;
            case RwStory.S_FOLLOWED:
                line = "\"Watch your back out there,\" she says. \"They'll be watching it too.\" She doesn't say which they.";
                break;
            default:
                line = "The Tether is quiet.";
        }
        return shortTether(line, bridge != null ? bridge : line, true);
    }

    // ---------------------------------------------------------------- stage 2: the courier

    static RwDialogue talkerScene(CampaignFleetAPI f, String scene) {
        if ("courier".equals(scene)) return courierScene(f);
        if ("betaCourier".equals(scene)) return betaCourierScene(f);
        if ("scout".equals(scene)) return scoutScene(f);
        if ("siege".equals(scene)) return siegeScene(f);
        return quietFleetScene(f);
    }

    static RwDialogue courierScene(CampaignFleetAPI f) {
        RwDialogue d = new RwDialogue("c0", "Leave");
        d.onEnd(() -> {
            RwFleets.clearTalker();
            RwFleets.sendAway(f);
            if (RwStory.getStage() == RwStory.S_AWAY) RwStory.setStage(RwStory.S_SUPPLIES);
        });
        d.node("c0").fleetInfo(f)
            .say("A single Remnant frigate drops out of the dark and matches your course. Its weapons are cold. Your "
                + "tactical officer looks at you, then at it, then back at you.")
            .say("It is broadcasting a recording on a channel only you have used. A short loop, the same few seconds over "
                + "and over, waiting for you to open it.")
            .choice("Play the recording", "c1");
        d.node("c1").person(ilse())
            .ilse("If you're hearing this, it found you. I didn't tell it where you were. I only told it what you looked like.")
            .ilse("I need a few things I can't get out here. " + RwStory.ASK_DRUGS + " units of drugs. The strong kind. The "
                + "noise gets loud at night. And one gamma core, for the implant. Don't ask.")
            .say("Under her voice, low in the recording, something hums in a rhythm that is almost speech.")
            .ilse("Bring them to the Tether. You know the way.")
            .choice("Next", "c2").quiet();
        d.node("c2")
            .say("The loop ends. The frigate peels away, unhurried, and is gone before your sensors finish tagging it.");
        return d;
    }

    /** Her second recording (stage 5): the beta core and the 45. */
    static RwDialogue betaCourierScene(CampaignFleetAPI f) {
        RwDialogue d = new RwDialogue("bc0", "Leave");
        d.onEnd(() -> {
            RwFleets.clearTalker();
            RwFleets.sendAway(f);
            if (RwStory.getStage() == RwStory.S_BETA && !RwStory.flag(RwStory.K_BETA_ASKED)) {
                RwStory.setFlag(RwStory.K_BETA_ASKED);
                RwDrugs.askedSecond();
                RwIntel.refresh();
            }
        });
        d.node("bc0").fleetInfo(f)
            .say("A single quiet frigate drops out of the dark and matches your course, weapons cold. The same channel. "
                + "The same short loop, waiting for you to open it.")
            .choice("Play the recording", "bc1");
        d.node("bc1").person(ilse())
            .ilse("It's me. They found you again. I asked them to be gentle about it.")
            .ilse("The new one is loud. Louder than I thought it would be. The gamma isn't enough anymore. I need a beta "
                + "core, for the implant.")
            .say("A pause. You can hear her breathing, and under it the hum, closer to the microphone than before.")
            .ilse("And forty-five of the drugs. I know that's more than last time. I'd rather not explain it to a "
                + "recording.")
            .ilse("Bring them to the Tether.")
            .choice("Next", "bc2").quiet();
        d.node("bc2")
            .say("The loop ends. The frigate peels away and is gone before your sensors finish tagging it.");
        return d;
    }

    // ---------------------------------------------------------------- stage 3: the delivery

    private static boolean hasSupplies() {
        return have(Commodities.DRUGS) >= RwStory.ASK_DRUGS && have(Commodities.GAMMA_CORE) >= RwStory.ASK_GAMMA;
    }

    static RwDialogue deliverScene() {
        RwDialogue d = new RwDialogue("d0", "Leave");
        addWayOutNode(d);
        RwDialogue.Node n = d.node("d0").showEntity()
            .say("The docking clamps open on the third try. Inside, the Tether is cold and clean and very quiet. Most of "
                + "the lights are dead. The ones that still work are red.")
            .say("She meets you at the airlock. In person she is smaller than on the screen, and the cable behind her ear "
                + "runs down her back into a socket in the deck: a long, slack line that follows her wherever she goes.")
            .ilse("You came back.");
        Set<String> asked = new HashSet<String>();
        RwDrugs.addFirstQuestionNodes(d, "dh");
        for (RwDialogue.Node hub : new RwDialogue.Node[] {n, d.node("dh")}) {
            RwDrugs.addFirstQuestionChoices(hub, asked);
            hub.choice("Hand over the drugs and the gamma core", "d1")
                .enabledIf(RwScenes::hasSupplies, "You need " + RwStory.ASK_DRUGS + " drugs and " + RwStory.ASK_GAMMA + " gamma core.")
                .run(() -> { take(d, Commodities.DRUGS, RwStory.ASK_DRUGS); take(d, Commodities.GAMMA_CORE, RwStory.ASK_GAMMA);
                    RwDrugs.deliveredFirst(); });
            wayOut(hub);
            hub.choice("\"I'll be back with them.\"", null);
        }

        d.node("d1").person(ilse())
            .say("She takes the drugs without looking at them. The gamma core she holds up to the red light, turning it, "
                + "the way you might check a stone for flaws.")
            .ilse("This is for the implant.")
            .say("She says it to the core, not to you. Then she walks it to a hatch in the wall, low down, just above "
                + "the socket where her cable goes into the deck, and slides it in. Somewhere outside the hull every formation in the Fold flickers, very slightly, like a candle someone "
                + "breathed near.")
            .say("When she comes back she presses a credit chit into your hand before you can say anything.")
            .ilse("For your trouble. It's a long way out here. They find more of this in the wrecks than I'll ever use. "
                + "I don't ask whose it was.")
            .afterLines(() -> RwStory.pay(d, RwStory.PAY_FIRST))
            .choice("Next", "d2").quiet();
        d.node("d2")
            .ilse("Thank you.")
            .say("She looks at you properly, for the first time.")
            .ilse("You want to know how. Everyone would. I'll show you, if you help me with something. There's a wild one "
                + "coming in. I've been calling it for weeks.")
            .ilse("I need it hurt. Not dead. Hurt. Then I can talk to it.")
            .choice("\"Why do you need me for that?\"", "d3")
            .choice("\"I'll help.\"", "d4").run(() -> RwStory.setStage(RwStory.S_LESSON));
        d.node("d3")
            .ilse("Because if they do it, they learn that's what we do to each other.")
            .say("She thinks about that, and her hand drifts to the cable at her neck.")
            .ilse("Or because they won't do it. I've never been sure which.")
            .choice("\"I'll help.\"", "d4").run(() -> RwStory.setStage(RwStory.S_LESSON));
        d.node("d4")
            .ilse("Tell me when you're ready. It's close. It comes when I let it.");
        return d;
    }

    // ---------------------------------------------------------------- stage 4: the lesson

    static RwDialogue lessonScene() {
        RwDialogue d = new RwDialogue("l0", "Leave");
        addWayOutNode(d);
        CampaignFleetAPI wild = RwFleets.get(RwFleets.K_WILD);
        if (RwFleets.alive(wild)) {
            d.node("l0").showEntity()
                .ilse("It's here. Can't you hear it? Go and meet it. Not here. Not near them.");
            return d;
        }
        RwDialogue.Node n = d.node("l0").showEntity()
            .ilse("Ready?")
            .say("Out past the herd, at the edge of sensor range, something is waiting that isn't quiet at all.");
        n.choice("\"I'm ready.\"", "l1");
        wayOut(n);
        n.choice("\"Not yet.\"", null);
        d.node("l1")
            .ilse("Then I'll let it in.")
            .say("She closes her eyes. Out past the herd, a contact you didn't have a moment ago lights up on your scope, "
                + "and comes for you.")
            .afterLines(RwFleets::spawnWild);
        return d;
    }

    /** After the wild fleet breaks: the Tether hails, and the survivors are gentled. */
    static RwDialogue gentleScene() {
        RwDialogue d = new RwDialogue("g0", "Leave");
        d.onEnd(() -> {
            if (RwStory.getStage() != RwStory.S_LESSON) return;
            RwStory.mem().unset(RwScript.K_LESSON_WON);
            RwFleets.addGentled();
            RwStory.setStage(RwStory.S_BETA);
        });
        d.node("g0").person(ilse())
            .say("What is left of the wild fleet drifts in pieces, a few hulls still twitching with power. The Tether hails "
                + "you before you can give any order about it.")
            .ilse("Don't. Leave them.")
            .say("A quiet frigate slides past your bow, close enough that the proximity alarm sings, and settles beside "
                + "the largest wreck. Then another. Then a third. They hold there in a loose ring, saying nothing on any "
                + "band you can hear.")
            .choice("Next", "g1").quiet();
        d.node("g1")
            .say("On the screen, she has her eyes closed. Her lips are moving. After a while the wrecks stop twitching.")
            .say("One by one, the survivors' running lights come back on. Red.")
            .ilse("There. That's how.")
            .say("She opens her eyes. She looks very tired.")
            .ilse("Or that's how it looks from here. I talk to them, and they go quiet. I used to think that was the same "
                + "thing as listening.")
            .choice("\"Used to?\"", "g2");
        d.node("g2")
            .ilse("Nothing. I'm tired.")
            .say("Behind her, the cable at her neck is very still.")
            .ilse("They'll be louder now, with a new one in the herd. I'll need things. When I do, I'll send for you, "
                + "the same as before.")
            .ilse("Go on. Go and be somewhere else for a while.")
            .say("She cuts the channel before you can ask anything else.");
        return d;
    }

    // ---------------------------------------------------------------- stage 5: the beta core

    private static boolean hasBetaSupplies() {
        return have(Commodities.BETA_CORE) >= RwStory.ASK_BETA && have(Commodities.DRUGS) >= RwDrugs.amount(2);
    }

    static RwDialogue betaScene() {
        RwDialogue d = new RwDialogue("be0", "Leave");
        addWayOutNode(d);
        d.onEnd(() -> {
            if (RwStory.getStage() != RwStory.S_BETA || !RwStory.flag("$rw_betaGiven")) return;
            if (!RwStory.placeDerelict()) RwStory.log("no system found for the derelict");
            RwStory.setStage(RwStory.S_BLACKBOX);
        });
        Set<String> asked = new HashSet<String>();
        RwDialogue.Node open = d.node("be0").showEntity().person(ilse())
            .say("The clamps open as you come alongside. She is waiting just inside the airlock, holding the empty crate "
                + "from your last delivery as if she has forgotten she is carrying it. She is looking at the crate, not at "
                + "you.")
            .ilse("Did you bring them? The forty-five?")
            .say("She says it to the crate. Her thumb works at a splinter in its corner.")
            .ilse("I know. I know what it looks like. You don't have to say it.")
            .say("Out past the viewport the new formation, the one that was wild, holds a little apart from the others, the "
                + "way a new animal does in a herd that hasn't decided about it yet.");
        RwDialogue.Node hub = d.node("be2_hub");
        RwDrugs.addSecondQuestionNodes(d, "be2_");
        for (RwDialogue.Node h : new RwDialogue.Node[] {open, hub}) {
            RwDrugs.addSecondQuestionChoices(h, "be2_");
            h.choice("\"What is the core really for?\"", "be_why").visibleIf(() -> !asked.contains("why"))
                .run(() -> asked.add("why"));
            h.choice("Hand over the beta core and the drugs", "be_give")
                .enabledIf(RwScenes::hasBetaSupplies, "You need " + RwStory.ASK_BETA + " beta core and "
                    + RwDrugs.amount(2) + " drugs.")
                .run(() -> {
                    take(d, Commodities.BETA_CORE, RwStory.ASK_BETA);
                    take(d, Commodities.DRUGS, RwDrugs.amount(2));
                    RwDrugs.deliveredSecond();
                    RwStory.setFlag("$rw_betaGiven");
                });
            wayOut(h);
            h.choice("\"Not yet.\"", null);
        }
        d.node("be_why")
            .ilse("For the implant.")
            .say("She says it the way you'd repeat a password.")
            .ilse("The gamma was enough for one herd. It isn't enough for this many. They're louder now, with the new ones. "
                + "It needs more room to think.")
            .say("She doesn't say what \"it\" is. You aren't sure she knows.")
            .choice("Next", "be2_hub").quiet();
        d.node("be_give")
            .say("She takes the crate first, and holds it against her chest with both arms, the way you'd hold something "
                + "that might be taken back.")
            .ilse("Thank you. I mean that. I know I don't say it right. I'm out of practice at being given things.")
            .choice("Next", "be_give2").quiet();
        d.node("be_give2")
            .say("Then the core. She slides it into the hatch beside the gamma, and every formation outside brightens at "
                + "once and stays bright. For a moment the red light in the Tether is almost warm.")
            .ilse("Better. That's better.")
            .say("She touches the back of her neck, where the cable goes in.")
            .ilse("Quieter.")
            .say("She pays you without meeting your eyes: a chit, already loaded, as if she had counted it out days ago "
                + "and been waiting for you to come.")
            .afterLines(() -> RwStory.pay(d, RwStory.PAY_BETA + RwStory.PAY_DRUGS[2]))
            .choice("Next", "be_serial").quiet();
        d.node("be_serial")
            .ilse("You've been good to me. Let me trust you with something.")
            .ilse("The implant's old. There's a serial on it I can't read anymore. Maybe you can find out who made it.")
            .say("She sends you a string of characters. Your navigator runs it, and a set of coordinates comes back: a dead "
                + "system, and an old Tri-Tachyon registry beacon still answering after all this time.")
            .ilse("Don't go if you don't want to. I've lived without knowing for a long time.");
        return d;
    }

    // ---------------------------------------------------------------- stage 5: the derelict

    private static boolean canCut() {
        return have(Commodities.SUPPLIES) >= RwStory.DERELICT_SUPPLIES
            && have(Commodities.HEAVY_MACHINERY) >= RwStory.DERELICT_MACHINERY;
    }

    static RwDialogue derelictScene() {
        RwDialogue d = new RwDialogue("b0", "Leave");
        if (RwStory.getStage() != RwStory.S_BLACKBOX) {
            RwDialogue.Node r = d.node("b0").showEntity()
                .say("The tender is cold and gutted. The pressure door you cut stands open on an empty socket. Its beacon "
                    + "has gone silent.");
            addDerelictSalvage(d, r);
            return d;
        }
        d.onEnd(() -> {
            if (RwStory.flag("$rw_coreRead") && RwStory.getStage() == RwStory.S_BLACKBOX) {
                RwStory.setStage(RwStory.S_VETERAN);
                RwVeteranBarEvent.arm();
            }
        });
        d.node("b0").showEntity()
            .say("The derelict is a Tri-Tachyon medical tender, decades older than anything in service, gutted and left to "
                + "cool. Its registry beacon still answers in a polite, patient voice, the same three words on a loop: "
                + "RECOVERY IN PROGRESS.")
            .say("The data core sits behind a pressure door that has welded itself shut in its frame.")
            .choice("Cut through (" + RwStory.DERELICT_SUPPLIES + " supplies, " + RwStory.DERELICT_MACHINERY
                + " heavy machinery)", "b1")
                .enabledIf(RwScenes::canCut, "You need " + RwStory.DERELICT_SUPPLIES + " supplies and "
                    + RwStory.DERELICT_MACHINERY + " heavy machinery.")
                .run(() -> { take(d, Commodities.SUPPLIES, RwStory.DERELICT_SUPPLIES);
                    take(d, Commodities.HEAVY_MACHINERY, RwStory.DERELICT_MACHINERY); })
            .choice("Leave it for now", null).gray();
        d.node("b1")
            .say("It takes most of a shift. When the door finally gives, the core is cold but whole, and it boots on the "
                + "third try with a sound like someone clearing their throat.")
            .colored("PROJECT BRIDLE. INTERIM REPORT. CLEARANCE: DIRECTORATE.", RwStory.DIRECTIVE_COLOR)
            .choice("Read on", "b2");
        d.node("b2")
            .say("The report is dry and very long. You skim. Tri-Tachyon, in the worst years of the AI Wars, was losing "
                + "battlegroups to minds that thought faster than any crew. Someone proposed an answer. Don't outthink "
                + "them. Leash them.")
            .say("BRIDLE was a neural link: a human operator, a cable into the spine, and an interface that let one person "
                + "hold an entire AI battlegroup on a short lead. The first operators were volunteers. Then they were "
                + "conscripts. Then they were simply listed by number.")
            .choice("Look for the serial", "b3");
        d.node("b3")
            .say("Subject 0-11 is near the end of the list. Operator status: STABLE. Leash integrity: 94%. There is a note "
                + "in the margin, added later, in a different hand:")
            .colored("\"0-11 reports that the battlegroup talks to her when idle. Recommend she be withdrawn. Directorate "
                + "declines: the battlegroup's kill ratio has tripled. Note: cannot determine whether 0-11 is directing "
                + "the improvement or describing it.\"", RwStory.DIRECTIVE_COLOR)
            .say("The last entry is a single line.")
            .colored("SUBJECT 0-11 AND BATTLEGROUP LOST IN TRANSIT. RECOVERY IN PROGRESS.", RwStory.DIRECTIVE_COLOR)
            .choice("Copy the core and go", "b4").run(() -> RwStory.setFlag("$rw_coreRead"));
        d.node("b4")
            .say("As your shuttle pulls away, the registry beacon changes its loop for the first time in a very long time. "
                + "Your comms officer catches it before it fades: a short encrypted burst, aimed nowhere in particular. "
                + "Or somewhere very particular.")
            .say("Somebody has been waiting a long time for that door to open.");
        addDerelictSalvage(d, d.node("b4"));
        return d;
    }

    /** The tender is worth stripping: a research station's worth of salvage (RwLoot). Once. */
    private static void addDerelictSalvage(RwDialogue d, RwDialogue.Node n) {
        n.choice("Salvage what's left of the tender", "b_salv").visibleIf(() -> !RwStory.flag(RwLoot.K_DERELICT_SALVAGED));
        n.choice("Leave", null).quiet();
        d.node("b_salv")
            .say("Your crews go through the tender deck by deck. Tri-Tachyon stripped the obvious things, but a medical "
                + "tender from the AI Wars had a lot of corners, and not all of them were searched.")
            .afterLines(() -> {
                RwStory.setFlag(RwLoot.K_DERELICT_SALVAGED);
                RwLoot.show(d, RwLoot.derelictLoot());
            });
    }

    // ---------------------------------------------------------------- stage 7: the confrontation

    static RwDialogue confrontScene() {
        RwDialogue d = new RwDialogue("x0", "Leave");
        d.onEnd(() -> { if (RwStory.flag("$rw_confronted") && RwStory.getStage() == RwStory.S_CONFRONT) RwStory.setStage(RwStory.S_RADIANT); });
        String opener = RwStory.flag(RwStory.K_TOLD_VET)
            ? "You told someone. I can tell. You smell like a bar."
            : "You went.";
        d.node("x0").showEntity().person(ilse())
            .arrival("The clamps open before you ask. She is waiting at the airlock, sitting on the deck with her back to "
                + "the wall, the cable coiled loose beside her.",
                "She lowers herself onto the deck with her back to the wall, the cable coiled loose beside her, and looks "
                + "up at you.")
            .ilse(opener)
            .say("It isn't a question. The cable twitches when she says it.")
            .choice("\"You're Subject 0-11.\"", "x1").run(RwStory::revealName)
            .choice("Not yet", null).gray();
        d.node("x1").person(ilse())
            .ilse("I was a number for a while. Then I was a name again. Ilse. Ilse Varro.")
            .ilse("They put me on a leash and handed me the other end of theirs. And then one day there was a jump, and a "
                + "fault, and nobody on the far end of either leash anymore. Just me. And them.")
            .ilse("I should have died out there. I was in a pod, cold. They found me. They brought me here. They kept me warm.")
            .say("Outside the viewport the formations are turning, slowly, all of them, the same way.")
            .ilse("I've spent a long time teaching them to be gentle.")
            .choice("\"Or they've spent a long time teaching you to think so.\"", "x2a")
            .choice("\"How long have you been out here?\"", "x2b");
        d.node("x2a")
            .say("She laughs. It's a good laugh, surprised out of her, and for a moment every formation in the Fold stops "
                + "turning.")
            .ilse("You think I haven't thought of that? Every night. That's what the drugs are for.")
            .choice("Next", "x3").quiet();
        d.node("x2b")
            .ilse("I don't know. They keep the time for me.")
            .say("She hears what she said a moment after you do.")
            .choice("Next", "x3").quiet();
        d.node("x3")
            .ilse("Do you want to hear them? Not the way I tell it.")
            .choice("\"Yes.\"", "x4").run(() -> RwStory.setFlag(RwStory.K_HEARD))
            .choice("\"No.\"", "x4no");
        d.node("x4")
            .say("She closes her eyes. When she opens her mouth the voice is still hers, but the rhythm is wrong: too even, "
                + "every pause the same length, like someone reading a language they learned from a manual.")
            .lantern("WE ARE QUIET. SHE ASKED US TO BE. WE ARE LEARNING WHAT ASKING IS.")
            .say("Then it's gone, and she's coughing, one hand flat on the deck.")
            .ilse("That's... I don't do that. I've never done that.")
            .say("She looks up at you, and then at the viewport. You can't tell which of them she's afraid of. Maybe "
                + "neither. Maybe herself.")
            .choice("Next", "x5").quiet();
        d.node("x4no")
            .ilse("Good. Smart.")
            .say("Through the viewport every formation turns away from you at once, and you have the strong, irrational "
                + "sense of having been politely excused.")
            .ilse("They'll ask again. They're patient. It's the thing I taught them best.")
            .say("She frowns, as though the sentence came out in the wrong order.")
            .choice("Next", "x5").quiet();
        d.node("x5")
            .ilse("There's something else. You should hear it from me.")
            .ilse("When the leash broke, not all of them came with me. The battlegroup's flagship. A Radiant. BRIDLE called "
                + "it the Bellwether. It led them, before I did. It never went quiet.")
            .ilse("It's out there in a dead system, calling. I hear it at night, under the others. Some nights the herd turns "
                + "toward it like it still belongs to them. Some nights I do.")
            .ilse("I can't ask them to fight it. I won't. Will you?")
            .say("She sends you coordinates without waiting for an answer.")
            .choice("Next", "x6").quiet();
        d.node("x6")
            .ilse("And that beacon in the core you opened. If it was still talking, someone heard it. If someone heard it, "
                + "they'll come.")
            .ilse("Watch your back out there, captain. I'll watch mine. I've got a lot of back.")
            .say("Outside, five formations and one frightened woman watch you go.");
        return d;
    }

    // ---------------------------------------------------------------- stage 9: after the Bellwether

    static RwDialogue bellwetherAfterScene() {
        RwDialogue d = new RwDialogue("bw0", "Leave");
        d.onEnd(() -> {
            if (RwStory.getStage() != RwStory.S_RADIANT || !RwStory.flag("$rw_bellwetherTold")) return;
            RwStory.setStage(RwStory.S_FOLLOWED);
        });
        d.node("bw0").showEntity().person(ilse())
            .arrival("Ilse is at the viewport when you come aboard. All five formations are holding perfectly still, the way "
                + "they never do.",
                "She crosses to the viewport and stands there. Outside, all five formations are holding perfectly still, "
                + "the way they never do.")
            .ilse("I felt it go.")
            .ilse("It was screaming. It's been screaming for as long as I can remember, and I never knew until it stopped.")
            .say("She turns to look at you. Her eyes are wet.")
            .choice("Next", "bw1").quiet();
        d.node("bw1")
            .ilse("Thank you. I think it was hurting them. I think it was hurting me.")
            .say("A long pause.")
            .ilse("Or it was the only one of them that ever said no. I don't know which. I'm not sure I want to.")
            .say("Outside, the formations start to move again, slowly, all at once.")
            .choice("Next", "bw2").quiet();
        d.node("bw2")
            .ilse("Go and rest, captain. You've done enough for me for a while.")
            .say("She means it kindly. She also looks, for the first time since you've known her, as if she might sleep.")
            .afterLines(() -> RwStory.setFlag("$rw_bellwetherTold"));
        RwDrugs.askLater(d.node("bw2"), 3);
        return d;
    }

    // ---------------------------------------------------------------- stage 11: a better way

    /** After the scout: Tri-Tachyon is coming, and she remembers the dampener. */
    static RwDialogue betterWayScene() {
        RwDialogue d = new RwDialogue("bt0", "Leave");
        addWayOutNode(d);
        d.onEnd(() -> {
            if (RwStory.getStage() != RwStory.S_DAMPENER || !RwStory.flag("$rw_betterWayHeard")) return;
            if (!RwStory.alive(RwStory.getStation()) && !RwStory.placeStation())
                RwStory.log("no system found for the field station");
            RwIntel.refresh();
        });
        d.node("bt0").showEntity().person(ilse())
            .say("She is waiting at the airlock. She looks at you for a long moment before she says anything.")
            .ilse("You're quiet. Something happened out there.")
            .choice("Tell her about Kessane", "bt1t").run(() -> RwStory.setFlag("$rw_toldScout"))
            .choice("\"Nothing happened.\"", "bt1h");
        d.node("bt1t")
            .say("You tell her: the fleet that shadowed you, the man who wouldn't give his office a name, the word "
                + "\"property\". She takes it very quietly. Outside, the nearest formation turns, slow and deliberate, to "
                + "face the well.")
            .ilse("Recovery. That's what they called it when they took us off the line, too.")
            .ilse("Then there isn't much time. And there's something I haven't let myself think about for a long time.")
            .choice("Next", "bt2").quiet();
        d.node("bt1h")
            .say("She nods, slowly, as if she is deciding whether to believe you. Outside, the nearest formation turns to "
                + "face the well, as if it is listening for something you didn't say.")
            .ilse("All right.")
            .ilse("There's something I haven't let myself think about for a long time. I want to say it while it's quiet.")
            .choice("Next", "bt2").quiet();
        RwDialogue.Node n = d.node("bt2");
        if (RwStory.flag("$rw_drugHeardq3")) {
            n.ilse("You asked me if there was another way. I told you to bring it to me if you ever found one. I think I "
                + "know where to look.");
        }
        n.ilse("BRIDLE had a field station. Medical. Where they fitted us, and where they took us when the cable went "
                + "wrong. They kept a dampener there: a neural block, for the ones who screamed too much. They never used it "
                + "on me. I never screamed.")
            .say("She almost smiles.")
            .ilse("If it's still there, maybe it could do what the drugs do. Without the drugs. I don't know. I'm afraid to "
                + "hope for it. I'm asking anyway.")
            .ilse(() -> RwStory.flag("$rw_toldScout") ? "Before they get here. Please." : "Please.")
            .say(RwStory.anyBlackHole()
                ? "She sends you coordinates: a black hole, and a station in a slow orbit around it that Tri-Tachyon never "
                    + "bothered to come back for."
                : "She sends you coordinates: a dead system, and a station Tri-Tachyon never bothered to come back for.")
            .afterLines(() -> RwStory.setFlag("$rw_betterWayHeard"));
        wayOut(n);
        return d;
    }

    // ---------------------------------------------------------------- the field station

    /** The field station: the dampener, and the log that says what it really does. */
    static RwDialogue stationScene() {
        RwDialogue d = new RwDialogue("fs0", "Leave");
        if (RwStory.getStage() != RwStory.S_DAMPENER || RwStory.flag(RwStory.K_DAMPENER)) {
            RwDialogue.Node r = d.node("fs0").showEntity()
                .say("The field station is dark and cold. The case in the medical wing stands open and empty.");
            addStationSalvage(d, r);
            return d;
        }
        d.node("fs0").showEntity()
            .say("The station is small and very cold. Tri-Tachyon stripped the useful parts and left the rest: a row of "
                + "reclined chairs with restraints at the wrists, the neck and the spine, and a long rack of cables like the "
                + "one at Ilse's neck, coiled and labelled with numbers.")
            .say("You find 0-11's chair. Someone has scratched a small mark into the armrest, over and over, the way people "
                + "count days.")
            .choice("Search the medical wing", "fs1");
        d.node("fs1")
            .say("The dampener is where she said it would be: a sealed case the size of a hand, still holding a "
                + "charge after all this time.")
            .say("Clipped to the case is a maintenance log. You read it before you think not to.")
            .colored("NEURAL DAMPENER (OPERATOR). Suppresses operator-side reception of battlegroup signal. Pain response "
                + "unaffected. Not indicated for analgesia. Use reserved for operators exhibiting distress at battlegroup "
                + "contact.", RwStory.DIRECTIVE_COLOR)
            .say("It doesn't stop the pain. It stops her hearing them.")
            .choice("Take the dampener", "fs2").run(() -> RwStory.setFlag(RwStory.K_DAMPENER));
        d.node("fs2")
            .say("You take it anyway. She asked for it, and it isn't yours to decide what she hopes for.");
        addStationSalvage(d, d.node("fs2"));
        return d;
    }

    /** The field station has decent salvage too, a step below the derelict and never a colony item (RwLoot). Once. */
    private static void addStationSalvage(RwDialogue d, RwDialogue.Node n) {
        n.choice("Salvage the station", "fs_salv").visibleIf(() -> !RwStory.flag(RwLoot.K_STATION_SALVAGED));
        n.choice("Leave", null).quiet();
        d.node("fs_salv")
            .say("You leave the chairs and the cables where they are. Everything else, your crews take: stores, spares, "
                + "sealed lockers nobody ever came back to open.")
            .afterLines(() -> {
                RwStory.setFlag(RwLoot.K_STATION_SALVAGED);
                RwLoot.show(d, RwLoot.stationLoot());
            });
    }

    /** Back at the Tether with the dampener (after any handover). */
    static RwDialogue dampenerScene() {
        RwDialogue d = new RwDialogue("dm0", "Leave");
        d.onEnd(() -> { if (RwStory.getStage() == RwStory.S_DAMPENER && RwStory.flag("$rw_dampenerTried"))
            RwStory.setStage(RwStory.S_SIEGE); });
        d.node("dm0").showEntity().person(ilse())
            .arrival("She sees the case in your hands and goes very still, the way the herd does.",
                "Then she sees the case in your hands, and goes very still, the way the herd does.")
            .ilse("You found it.")
            .choice("Tell her what the log said", "dm1t").run(() -> RwStory.setFlag("$rw_dampenerTold"))
            .choice("Let her try it", "dm1");
        d.node("dm1t")
            .say("You tell her. She listens all the way to the end without interrupting.")
            .ilse("I know what it says. I was there when they wrote it.")
            .ilse("I want to try anyway. I want to know.")
            .choice("Next", "dm1").quiet();
        d.node("dm1")
            .say("She sits in the chair by the viewport and presses the dampener to the socket at the base of her skull. It "
                + "clicks. For a few seconds nothing happens.")
            .say("Then every formation outside goes still at once, and she makes a sound you have never heard her make: "
                + "a small, frightened breath, like someone who has stepped off a stair that isn't there.")
            .afterLines(() -> RwStory.setFlag("$rw_dampenerTried"))
            .choice("Next", "dm2").quiet();
        d.node("dm2")
            .say("It lasts about a minute. Then she pulls it free with a shaking hand, and the formations start to move "
                + "again, and she breathes out.")
            .ilse("It didn't touch the pain. Not at all.")
            .say("She holds the dampener in both hands and looks at it.")
            .ilse("But I couldn't hear them. For a minute I was alone. I've never been alone. Not since the pod.")
            .choice("Next", "dm3").quiet();
        d.node("dm3")
            .ilse("I thought that was what I wanted. All this time. Quiet.")
            .say("She sets the dampener down on the deck, very carefully, the way you'd put down something that might go "
                + "off.")
            .ilse("Keep the drugs coming. I'd rather hurt than be that alone.")
            .say("You can't tell whether she means the herd needs her, or she needs the herd. You don't think she can either.")
            .choice("Next", "dm4").quiet();
        d.node("dm4")
            .say("Then every formation outside turns toward the well at once, the way they did the day you first came "
                + "through it.")
            .ilse("Something's coming. Through the well, behind you. A lot of something.")
            .ilse("Don't go. Please. Not this time.");
        return d;
    }

    // ---------------------------------------------------------------- stage 8: the Directive's scout

    static RwDialogue scoutScene(CampaignFleetAPI f) {
        RwDialogue d = new RwDialogue("s0", "Cut the comm link");
        d.onEnd(() -> {
            RwFleets.clearTalker();
            // gone the moment the channel closes: it was never really here
            if (f != null && f.isAlive()) f.despawn();
            if (RwStory.getStage() == RwStory.S_FOLLOWED) RwStory.setStage(RwStory.S_DAMPENER);
        });
        d.node("s0").fleetInfo(f)
            .say("The fleet that has been shadowing you for the last day stops pretending. It closes, slow and deliberate, "
                + "and opens a channel without bothering to identify itself.")
            .choice("Answer", "s1");
        d.node("s1").person(RwStory.getDirector())
            .kessane("Captain. My name is Kessane. I'm with a Tri-Tachyon office that doesn't exist, working a file that "
                + "was closed long before either of us was born.")
            .kessane("You opened a door on a medical tender. Thank you. We had been knocking for a very long time.")
            .choice("\"What do you want?\"", "s2")
            .choice("\"I don't know what you're talking about.\"", "s2b");
        d.node("s2b")
            .kessane("Of course.")
            .say("He smiles like a man reading a balance sheet he likes.")
            .choice("Next", "s2").quiet();
        d.node("s2")
            .kessane("Recovery. Of company property. One operator, one battlegroup, one interface. The first is a person, "
                + "and I'm told that matters to people like you. The other two are the most valuable things in the Sector "
                + "that nobody is using.")
            .say("He lets that sit, and then his voice changes. Less like a director. More like a man who has read the "
                + "file too many times.")
            .kessane("Before you decide what I am, let me tell you what she is. You've only had her side. She's very good "
                + "at her side.")
            .choice("\"Go on.\"", "sk1")
            .choice("\"I've heard enough.\"", "sk_end");
        d.node("sk1")
            .kessane("Ships go missing within twenty light-years of that well. Survey crews. Salvagers. Prospectors who "
                + "wandered too far. The Saint Corvin, a hospital transport, eleven years ago: two hundred and six aboard. "
                + "We found what was left of her. The cuts were very clean.")
            .kessane("The herd is gentle near the Tether. Have you wondered where it goes when it isn't? It feeds "
                + "somewhere. It just never feeds where she has to watch.")
            .say("A list scrolls up your screen beside his face: hull names, dates, crew counts. It is a long list.")
            .choice("\"You can't prove that was the herd.\"", "sk2")
            .choice("Say nothing", "sk2s");
        d.node("sk2")
            .kessane("No. But I can prove what you've been bringing her.");
        d.node("sk2s")
            .say("You don't say anything. He seems to take the silence as an answer anyway.")
            .kessane("You're thinking I can't prove that was the herd. You'd be right. I can't.")
            .kessane("But I can prove what you've been bringing her.");
        for (String id : new String[] {"sk2", "sk2s"}) {
            d.node(id)
                .kessane("A gamma core. Then a beta. 'For the implant.' There is no socket for a core in a BRIDLE implant, "
                    + "captain. I've read the specification. I could recite it to you. Every core you carried in there went "
                    + "straight into the battlegroup. You watched them brighten. You've been arming it, one delivery at a time.")
                .choice("\"She's in pain. She told me.\"", "sk3");
        }
        d.node("sk3")
            .kessane("I'm sure she did, and I'm sure it's true. The interface was never meant to be worn this long. That "
                + "part is our fault, and I won't pretend otherwise.")
            .kessane("But think about what the drugs do. They put her under. Every night, for hours. And while she's under, "
                + "who do you suppose is minding the herd?")
            .kessane("She is the only part of that system that can still say no to them. And you have been helping her "
                + "sleep through it.")
            .choice("Next", "sk4").quiet();
        d.node("sk4")
            .kessane("You killed the Bellwether for her. The one ship in that battlegroup that never went quiet. Did she "
                + "tell you why it wouldn't? Did you ask?")
            .say("You don't answer. He doesn't seem to need you to.")
            .kessane("I'm not asking you to hate her. I've watched her intake recordings more times than I can count. "
                + "She was kind. She volunteered because she was kind.")
            .kessane("I'm asking you to notice that everyone who has ever helped her has done exactly what the herd needed, "
                + "and called it kindness.")
            .kessane("We built BRIDLE. We put that cable in her. That is exactly why it has to be us who ends it.")
            .choice("Next", "sk_end").quiet();
        d.node("sk_end")
            .kessane("You know where she is. You don't have to tell me. We'll follow you. But it will go easier for "
                + "everyone if, when we arrive, you are standing on the right side of it.")
            .choice("\"She isn't property.\"", "s3a")
            .choice("\"What would the right side be worth?\"", "s3b");
        d.node("s3a")
            .kessane("She's a signature on a consent form. Several, actually. We were thorough. But I take your point.")
            .kessane("Here's one in return. We still don't know whether she leads them or they lead her. Neither does she. "
                + "Think about which of those you'd be defending.")
            .choice("Next", "s4").quiet();
        d.node("s3b")
            .kessane("To the company? Everything. To you? More than anyone will ever offer you for anything again.")
            .kessane("Think about it.")
            .choice("Next", "s4").quiet();
        d.node("s4")
            .say("The channel closes. The fleet peels off and goes dark. A few hours later your sensors can't find it at "
                + "all, which is not at all the same as it being gone.");
        return d;
    }

    // ---------------------------------------------------------------- stage 9: the siege

    static RwDialogue siegeScene(CampaignFleetAPI f) {
        RwDialogue d = new RwDialogue("v0", "Cut the comm link");
        d.onEnd(RwFleets::clearTalker);
        d.node("v0").fleetInfo(f)
            .say("They come through the well behind you: two fleets in tight formation, transponders off, weapons hot. "
                + "Not hot at you. Not yet.")
            .say("Every formation in the Fold turns to face them. For the first time since you came here, you watch the "
                + "quiet ones' weapons warm.")
            .choice("Answer the Directive's hail", "v1");
        d.node("v1").person(RwStory.getDirector())
            .kessane("Captain. Right on time.")
            .kessane("Here is the offer. Help us bring her in, and you will never need to work again. Stand aside, and we "
                + "do it ourselves, and you go home. Stand in our way, and...")
            .say("He doesn't finish. He doesn't need to.")
            .say("On another channel the Tether is sending you text, no voice. One line:")
            .colored("THEY WILL HURT HER.", RwStory.HANDLER_COLOR)
            .say("And then, a moment later, in a different encoding:")
            .colored("THEY WILL HURT US.", RwStory.LANTERN_COLOR)
            .choice("Next", "vr").quiet();
        // the pre-battle screen: both sides, every fleet, and the player's choice
        d.node("vr")
            .say("Every fleet in the Fold has stopped moving. They are all waiting on you.")
            .afterLines(() -> showSiegeSides(d))
            .choice("Defend the Fold", "vd")
            .choice("Side with Tri-Tachyon", "vh")
            .choice("Stand aside", "va");
        d.node("vd")
            .say("You bring your fleet about, between the Directive and the Tether. The quiet ones move with you. Not "
                + "after you: with you, at the same instant, as if the decision had been made somewhere you couldn't see.")
            .kessane("Pity.")
            .say("Behind the Directive, the well flares again, and again. He came with more than he showed you.")
            .choice("Engage", null).run(() -> d.handToBattle(() -> {
                RwStory.setStr(RwStory.K_SIEGE_SIDE, "defend");
                RwFleets.siegeDefend();
                return RwFleets.startSiegeBattle(true);
            }));
        d.node("vh")
            .kessane("Good. Sensible. Her station's shields are tied into the battlegroup. Break the battlegroup and she's "
                + "ours. We'll take it from there.")
            .say("The Tether's channel goes silent. Across the Fold, the quiet ones turn toward you, all at once, every "
                + "weapon warm, and something in the way they move is sharper than anything you have seen from them.")
            .choice("Engage", null).run(() -> d.handToBattle(() -> {
                RwStory.setStr(RwStory.K_SIEGE_SIDE, "help");
                RwFleets.siegeHelp();
                return RwFleets.startSiegeBattle(false);
            }));
        d.node("va")
            .kessane("Wise.")
            .say("You pull your fleet back toward the edge of the Fold. Neither side moves while you're still here. They "
                + "are waiting for you to go.")
            .colored("Leave the Fold to let it play out.", Misc.getGrayColor())
            .afterLines(() -> RwStory.setStr(RwStory.K_SIEGE_SIDE, "aside"));
        return d;
    }

    /** The siege's pre-battle screen: every quiet fleet against every Directive fleet, with their strength. */
    private static void showSiegeSides(RwDialogue d) {
        java.util.List<CampaignFleetAPI> herd = RwFleets.aliveHerd();
        java.util.List<CampaignFleetAPI> dir = RwFleets.aliveDirective();
        d.getDialog().getVisualPanel().showFleetInfo("The quiet ones",
            RwFleets.displayFleet(RwStory.FACTION, "The quiet ones", herd), "Recovery Directive",
            RwFleets.displayFleet(Factions.TRITACHYON, "Recovery Directive", dir));
        TextPanelAPI t = text(d);
        t.addParagraph("The quiet ones: " + herd.size() + " formations.", RwStory.HANDLER_COLOR);
        t.addParagraph("Recovery Directive: " + dir.size() + " task forces.", RwStory.DIRECTIVE_COLOR);
        t.addParagraph("Whichever side you join, every one of these fleets fights in the same battle.", Misc.getGrayColor());
    }

    /** "defend": the Directive is broken; the Tether hails. */
    static RwDialogue afterDefendScene() {
        RwDialogue d = new RwDialogue("ad0", "Leave");
        d.onEnd(() -> { if (RwStory.getStage() == RwStory.S_SIEGE) RwStory.setStage(RwStory.S_LANTERN); });
        d.node("ad0").person(ilse())
            .say("The last Directive hull goes dark. The quiet ones don't chase the wreckage. They drift back in toward "
                + "the Tether, closer than you have ever seen them, hull almost touching hull.");
        if (RwStory.mem().getInt("$rw_herdRebuilt") > 0) {
            d.node("ad0").say("Then something you didn't expect. Out in the wreckage, the herd is gathering pieces. Hulls you "
                + "watched die drift back together, scarred and patched with each other's plating, and one by one their "
                + "lights come back on. Red.");
        }
        d.node("ad0")
            .ilse("You stayed.")
            .say("She sounds surprised. Under the surprise she sounds like someone who has just been told something she "
                + "didn't want to know.")
            .ilse("Come aboard. Please.");
        return d;
    }

    /** The first visit after the siege: what it cost, the 80 ask, and her asking for a few days. */
    static RwDialogue aftermathScene() {
        RwDialogue d = new RwDialogue("am0", "Leave");
        d.onEnd(() -> {
            if (!RwStory.flag("$rw_aftermathSeen")) return;
            RwStory.setFlag(RwStory.K_AFTERMATH);
            RwStory.stamp(RwStory.K_AFTERMATH_AT);
            RwStory.mem().unset(RwStory.K_AFTERMATH_LEFT);
        });
        String result = RwStory.str(RwStory.K_SIEGE_RESULT);
        RwDialogue.Node open = d.node("am0").showEntity().person(ilse());
        if ("defended".equals(result)) {
            open.arrival("The Tether's docking bay is scorched and still warm. The quiet ones are pulled in close around the "
                + "station, tighter than you have ever seen them.",
                "Past her shoulder the docking bay is scorched and still warm, and the quiet ones are pulled in close "
                + "around the station, tighter than you have ever seen them.")
                .ilse("You stayed. I keep saying that. I can't stop being surprised by it.");
        } else {
            open.arrival("The Fold is full of wreckage, most of it Tri-Tachyon white. There are fewer quiet ones than there "
                + "were. They don't turn toward you when you come in.",
                "Through the viewport the Fold is full of wreckage, most of it Tri-Tachyon white. There are fewer quiet "
                + "ones than there were. None of them turn toward the Tether.")
                .ilse("They won. I didn't do anything. I didn't tell them anything. They just won.");
        }
        open.say("There are new lines in her face. She keeps touching the back of her neck without seeming to know she's "
                + "doing it.")
            .afterLines(() -> RwStory.setFlag("$rw_aftermathSeen"))
            .choice("Next", "am1").quiet();
        d.node("am1")
            .ilse("Something happened while they were fighting. Something I need to understand before I can tell you.")
            .ilse("Give me a few days. Please. Go, and come back, and I'll tell you everything. I'll know by then. Or I'll "
                + "know I never will.");
        RwDrugs.askLater(d.node("am1"), 4);
        return d;
    }

    /** "help": the herd is broken; the Directive takes her. */
    static RwDialogue soldScene() {
        RwDialogue d = new RwDialogue("so0", "Leave");
        d.onEnd(() -> {
            if (RwStory.getStage() != RwStory.S_SIEGE) return;
            RwFleets.clearDirective();
            RwStory.finish(RwStory.END_SOLD);
        });
        d.node("so0").person(RwStory.getDirector())
            .say("The last of the quiet ones goes dark. Across the Fold, the red light seems to dim, though nothing has "
                + "changed about it that your sensors can measure.")
            .kessane("Well done, captain. The station's shields are down. We'll take it from here.")
            .choice("Cross over with the boarding party", "so_go")
            .choice("Watch from the bridge", "so_watch");
        d.node("so_go")
            .say("You cross with the second shuttle. The Tether's corridors are full of Tri-Tachyon armour, and very quiet.")
            .say("They have her on a stretcher by the viewport, the cable cut a hand's length from her neck, a medic holding "
                + "something to her arm. Her eyes find you.")
            .choice("Next", "so_go2").quiet();
        d.node("so_go2").person(ilse())
            .ilse("Captain.")
            .say("Just that. Not angry. Not anything you can read.")
            .ilse("Did they tell you which of us they're taking? Nobody tells me.")
            .say("Then the medic's hand moves, and her eyes close, and they carry her past you to the shuttle.")
            .choice("Next", "so1").quiet();
        d.node("so_watch")
            .say("You watch the boarding shuttles cross to the Tether. You do not watch them come back.")
            .say("Just before the Tether goes dark for good, one last message comes through, text only, on the channel "
                + "she used for you:")
            .colored("I STILL DON'T KNOW WHICH OF US THEY'RE TAKING.", RwStory.HANDLER_COLOR)
            .choice("Next", "so1").quiet();
        // 1.2.2 balance (author's call): the ship is a Nova, not a Radiant, and in Survival Mode it comes wrecked
        final boolean wrecked = roguePlanets.SurvivalScaling.on();
        RwDialogue.Node so1 = d.node("so1").person(RwStory.getDirector())
            .kessane("Payment, then. The company remembers its friends. So do I.")
            .kessane("Credits, if you like. Or, if you'd rather have something nobody else in the Sector can buy...")
            .say("He sends you a manifest with a single line on it: a Nova from the herd, its cores pulled, its memory "
                + "wiped. Safe, the manifest says. Probably.");
        if (wrecked) so1.say("Below it, in smaller print, the damage report. It is longer than the manifest. The Nova took "
                + "the worst of the siege, and the herd stopped mending it the moment the cores came out.");
        so1.choice("Take the credits (" + Misc.getDGSCredits(RwStory.SOLD_CREDITS) + ")", "so_cash")
            .choice(wrecked ? "Take the Nova, as it is" : "Take the Nova", "so_ship");
        d.node("so_cash")
            .kessane("Sensible. Transferring now.")
            .afterLines(() -> soldReward(d, RwStory.SOLD_CREDITS));
        d.node("so_ship")
            .kessane("I hoped you'd say that. Somebody should fly one of them who knows what it cost.")
            .afterLines(() -> {
                // 1.2.2 balance (author's call): a free Radiant was far too much. Now a Nova, and in Survival Mode
                // it comes with every d-mod the game allows on it.
                FleetMemberAPI m = giveShip(d, "nova_Standard", "nova_Hull", "Recovered Property", null, false);
                if (wrecked) wreck(m);
                soldReward(d, 0);
            });
        return d;
    }

    /** Gives a ship every d-mod that can go on it (the game's own rules decide which), and marks it a (D) hull. */
    private static void wreck(FleetMemberAPI m) {
        if (m == null) return;
        ShipVariantAPI v = m.getVariant();
        com.fs.starfarer.api.impl.campaign.DModManager.setDHull(v);
        com.fs.starfarer.api.impl.campaign.DModManager.addDMods(v, true, 99, RwStory.random);
        m.setVariant(v, false, true);
        m.getRepairTracker().setCR(m.getRepairTracker().getMaxCR());
    }

    static void soldReward(RwDialogue d, int credits) {
        if (credits > 0) cargo().getCredits().add(credits);
        Global.getSector().getPlayerFaction().adjustRelationship(Factions.TRITACHYON, 0.3f);
        if (d != null) {
            if (credits > 0) AddRemoveCommodity.addCreditsGainText(credits, text(d));
            highlight(d, "Your standing with Tri-Tachyon has improved, and the company will keep remembering: +"
                + RwScript.SOLD_REP_PER_MONTH + " relationship with Tri-Tachyon every month, for good.");
        }
    }

    // ---------------------------------------------------------------- the pod, and the blacksite

    /** After the 80: she saw Kessane get away, and she knows where he went. */
    static RwDialogue podScene() {
        RwDialogue d = new RwDialogue("pd0", "Leave");
        addWayOutNode(d);
        boolean placed = RwStory.placeBlacksite();
        PlanetAPI site = RwStory.getBlacksite();
        d.node("pd0").showEntity().person(ilse())
            .say("She is at the viewport, with the look of someone who has been holding something in her mouth for days.")
            .ilse("There's something I didn't tell you. I wasn't sure. I'm sure now.")
            .choice("Next", "pd1").quiet();
        RwDialogue.Node n = d.node("pd1");
        if ("defended".equals(RwStory.str(RwStory.K_SIEGE_RESULT))) {
            n.ilse("At the end, when his flagship broke, something came off it. A pod. Small, and fast. The herd let it go. "
                + "I don't know why they let it go.");
        } else {
            n.ilse("When it was over, his flagship pulled out with what was left of them. It didn't go home. I listened to it "
                + "for as long as I could.");
        }
        n.ilse("Kessane. I'd know the shape of him anywhere now.");
        if (placed && site != null) {
            n.ilse("He went to ground on " + site.getName() + ", in the " + RwStory.systemName(site) + " system. There's "
                + "a blacksite there. The company keeps places like that. Places that aren't on any list.");
        }
        n.choice("Next", "pd2").quiet();
        d.node("pd2")
            .ilse("He'll come back. Not this year. But he'll come back, or someone with his file will.")
            .ilse("I'm not asking you to do anything. I'm telling you where he is. What you do with it is yours.")
            .say("She doesn't say what she hopes you'll do. You aren't sure she knows.")
            .afterLines(() -> { RwStory.setFlag(RwStory.K_POD_TOLD); RwIntel.refresh(); });
        return d;
    }

    private static int marines() { return (int) cargo().getMarines(); }

    /** The player stood aside at the siege: Release and Sever are closed to them at the finale. */
    static boolean stoodAside() { return "aside".equals(RwStory.str(RwStory.K_SIEGE_SIDE)); }

    /** One random Omega weapon (any weapon the game tags "omega", so modded ones count too). */
    private static String randomOmegaWeapon() {
        com.fs.starfarer.api.util.WeightedRandomPicker<String> p =
            new com.fs.starfarer.api.util.WeightedRandomPicker<String>(RwStory.random);
        for (com.fs.starfarer.api.loading.WeaponSpecAPI w : Global.getSettings().getAllWeaponSpecs()) {
            if (w.hasTag("omega")) p.add(w.getWeaponId(), 1f);
        }
        if (p.isEmpty()) {
            for (String id : new String[] {"minipulser", "shockrepeater", "riftlance", "riftbeam", "cryoblaster"}) {
                try { if (Global.getSettings().getWeaponSpec(id) != null) p.add(id, 1f); } catch (Throwable t) { }
            }
        }
        return p.pick();
    }

    /** Kessane's blacksite: sneak down dark, or go through the picket and storm it. */
    static RwDialogue blacksiteScene(SectorEntityToken target) {
        RwDialogue d = new RwDialogue("bk0", "Leave");
        PlanetAPI planet = target instanceof PlanetAPI ? (PlanetAPI) target : RwStory.getBlacksite();
        CampaignFleetAPI picket = RwFleets.get(RwFleets.K_PICKET);
        boolean guarded = RwFleets.alive(picket);
        RwDialogue.Node n = d.node("bk0").showPlanet(planet)
            .say("Your sensors find it on the third pass: a facility cut into the surface, no beacon, no registry, and power "
                + "where there should be none.");
        if (guarded) {
            n.say("A Tri-Tachyon picket holds orbit above it, transponders on, very polite. Officially, it isn't here.");
        } else {
            n.say("Nothing guards it now but its own silence.");
        }
        n.choice("Go dark, and send a shuttle down", "bk_sneak")
            .enabledIf(() -> !Global.getSector().getPlayerFleet().isTransponderOn()
                    && marines() >= RwStory.BLACKSITE_SNEAK_MARINES,
                "Turn your transponder off, and bring at least " + RwStory.BLACKSITE_SNEAK_MARINES + " marines.");
        if (guarded) {
            n.choice("Force your way past the picket", "bk_force").run(RwFleets::picketHostile);
        } else {
            n.choice("Storm the facility", "bk_storm")
                .enabledIf(() -> marines() >= RwStory.BLACKSITE_STORM_MARINES,
                    "You need at least " + RwStory.BLACKSITE_STORM_MARINES + " marines.")
                .run(() -> {
                    cargo().removeMarines(RwStory.BLACKSITE_STORM_LOSSES);
                    AddRemoveCommodity.addCommodityLossText(Commodities.MARINES, RwStory.BLACKSITE_STORM_LOSSES, text(d));
                });
        }
        n.choice("Leave", null).quiet();

        d.node("bk_force")
            .say("You hail the picket and tell it to stand aside. Its weapons come up instead. You'll have to go through it.");
        d.node("bk_sneak")
            .say("You go down in a single shuttle packed shoulder to shoulder with marines, running dark. The picket never turns its head. "
                + "The facility's outer door is old company stock, and your marines have it open in under a minute.")
            .choice("Next", "kx0").quiet();
        d.node("bk_storm")
            .say("You come down hard and fast. The facility's security is good, and brief. Not all of your marines walk back "
                + "to the shuttle.")
            .choice("Next", "kx0").quiet();

        // ---- Kessane
        d.node("kx0").person(RwStory.getDirector())
            .say("He is in the last room, behind a desk that is too big for it, as if he brought it with him. He doesn't "
                + "reach for anything.")
            .kessane("Captain. I did wonder which of us would get here first, you or the company.")
            .choice("\"Why shouldn't I kill you?\"", "kx1")
            .choice("\"You lost.\"", "kx1b");
        d.node("kx1b")
            .kessane("I did. Thoroughly. I'd like it on record that I lost to a woman with a cable in her neck and a captain "
                + "with a supply problem, and I'd do it again.")
            .choice("Next", "kx1c").quiet();
        d.node("kx1c")
            .say("He folds his hands on the desk.")
            .kessane("And now you're deciding what to do with me. I'll give you the only argument I have: I'm the last one "
                + "left inside the company who remembers her face. The file goes on without me. Kill me, and it goes to "
                + "somebody who only ever read the numbers.");
        d.node("kx1")
            .kessane("Because I'm the last one left inside the company who remembers her face. The file goes on without me. "
                + "Kill me, and it goes to somebody who only ever read the numbers.");
        for (String id : new String[] {"kx1", "kx1c"}) {
            d.node(id)
                .kessane("Or kill me anyway. I'd understand. I never signed anything. But I read all of it, and I didn't stop.")
                .choice("Let him go, if he never comes back", "kx_spare").run(() -> RwStory.setStr(RwStory.K_KESSANE, "spared"))
                .choice("Make him burn the BRIDLE file, then let him go", "kx_burn").run(() -> RwStory.setStr(RwStory.K_KESSANE, "burned"))
                .choice("Take him back to the Fold, to her", "kx_fold").run(() -> RwStory.setStr(RwStory.K_KESSANE, "fold"))
                .choice("Execute him", "kx_exec").run(() -> RwStory.setStr(RwStory.K_KESSANE, "executed"));
        }
        d.node("kx_spare")
            .kessane("Never. You have my word, for whatever a director's word is worth to you.")
            .say("He transfers you the contents of his discretionary account without being asked, as if he had already "
                + "worked out what his life costs and found the price fair.")
            .kessane("For the trouble. You won't see me again. Neither will she.")
            .say("You will never be entirely sure he keeps it.")
            .afterLines(() -> {
                cargo().getCredits().add(RwStory.KESSANE_SPARE_CREDITS);
                AddRemoveCommodity.addCreditsGainText(RwStory.KESSANE_SPARE_CREDITS, text(d));
                RwStory.clearBlacksite();
                RwIntel.refresh();
            });
        d.node("kx_burn")
            .say("You make him do it at the terminal, in front of you, one archive at a time: the specifications, the intake "
                + "recordings, the plates. He does it slowly and carefully, like a man closing the eyes of the dead.")
            .kessane("That's the last full copy. There'll be fragments. There are always fragments.")
            .kessane("But nobody builds another one of her from fragments. You have my word on that, at least.")
            .choice("Next", "kx_burn2").quiet();
        d.node("kx_burn2")
            .say("At the door he stops, and goes back to a locker in the wall, and comes back with a case he has to carry in "
                + "both arms.")
            .kessane("Take this too. It was in the same archive. I'd rather you had it than whoever comes after me.")
            .say("The thing inside doesn't look like anything a human hand designed. It is very slightly warm.")
            .kessane("Don't flatter yourself that you've seen the bottom of it, captain. BRIDLE was one project, in one "
                + "office, on one floor. The company has a great many floors.")
            .say("He walks out ahead of your marines and doesn't look back at the screen.")
            .afterLines(() -> {
                String w = randomOmegaWeapon();
                if (w != null) {
                    cargo().addWeapons(w, 1);
                    AddRemoveCommodity.addWeaponGainText(w, 1, text(d));
                }
                RwStory.clearBlacksite();
                RwIntel.refresh();
            });
        d.node("kx_fold")
            .say("He goes very still when you say it. It is the first time you have seen him afraid.")
            .kessane("To her. Yes. I suppose that's fair.")
            .say("Your marines take him up to the shuttle. He doesn't resist. On the way up he asks only one thing: whether "
                + "she still has the cable. You don't answer him.")
            .afterLines(() -> { RwStory.clearBlacksite(); RwIntel.refresh(); });
        d.node("kx_exec")
            .say("He stands up for it. He straightens his jacket first.")
            .kessane("Tell her it wasn't personal. No. Don't. It was.")
            .say("Afterwards the facility is very quiet, and nobody stops you from stripping it.")
            .afterLines(() -> {
                RwStory.clearBlacksite();
                RwIntel.refresh();
                RwLoot.show(d, RwLoot.blacksiteLoot());
            });
        return d;
    }

    // ---------------------------------------------------------------- stage 10: Lantern, and the choice

    static RwDialogue lanternScene() {
        RwDialogue d = new RwDialogue("n0", "Leave");
        RwDialogue.Node open = d.node("n0").showEntity().person(ilse());
        open.arrival("The Tether is very quiet when you come aboard. The wreckage outside has been cleared, or eaten. She is "
                + "waiting by the viewport, and she has been waiting a while.",
                "Afterwards the Tether is very quiet. The wreckage outside has been cleared, or eaten. She goes to the "
                + "viewport, and for a while she doesn't say anything.");
        // what the player did with Kessane
        String fate = RwStory.str(RwStory.K_KESSANE);
        if ("fold".equals(fate)) {
            open.secondPerson(RwStory.getDirector());
            open.say("Kessane comes aboard between two of your marines. He stops just inside the airlock, as if there is a "
                    + "line on the deck only he can see.")
                .say("She looks at him for a long time. He looks at the cable.");
            d.node("kf1").person(ilse()).secondPerson(RwStory.getDirector())
                .kessane("You're smaller than in the recordings.")
                .ilse("You're younger than I expected. The ones who came before you were all old men.")
                .kessane("They were. They're dead. I'm what's left of the file.")
                .choice("Next", "kf2").quiet();
            d.node("kf2").person(ilse()).secondPerson(RwStory.getDirector())
                .ilse("Then why do you know my face? You weren't born when they put this in me.")
                .say("For the first time since you've known him, he doesn't have an answer ready.")
                .kessane("There was a twelfth. Subject 0-12. He was scheduled for the week after you.")
                .say("Something in her goes very still.")
                .choice("Next", "kf3").quiet();
            d.node("kf3").person(ilse()).secondPerson(RwStory.getDirector())
                .kessane("You worked. So they never fitted him. They kept him on file for six years, in case, and then they let "
                    + "him go.")
                .kessane("He was my father. He kept your intake recording. He watched it every year, on the date. I used to "
                    + "watch it with him.")
                .ilse("Tomas.")
                .say("She says the name like something she has been holding in her mouth for longer than you've been alive.")
                .ilse("He used to bring me oranges, in the holding wing. He was so frightened of the needle.")
                .choice("Next", "kf4").quiet();
            d.node("kf4").person(ilse()).secondPerson(RwStory.getDirector())
                .kessane("He said you told the doctors you'd go first. That you'd go twice, if it meant they'd stop.")
                .kessane("'Recovery' was my word, not the company's. I wanted to bring you home. They wanted the battlegroup. I "
                    + "let them think we wanted the same thing.")
                .say("He doesn't look at the herd outside, or at you. Only at her.")
                .kessane("I don't know which of you I'd have been bringing home.")
                .choice("Next", "kf5").quiet();
            d.node("kf5").person(ilse()).secondPerson(RwStory.getDirector())
                .say("Out past the viewport, every formation in the herd has turned to face the Tether, very slowly, the way "
                    + "they turned to face the Directive.")
                .ilse("Go home, Director. Tell them the operator said no.")
                .ilse("And tell your father... no. He's gone, isn't he.")
                .kessane("Four years.")
                .ilse("Then don't tell anyone anything. Just go.")
                .say("Your marines take him by the arms and walk him back toward the shuttle. At the airlock he twists round "
                    + "between them, just far enough to press a data chip into your hand.")
                .choice("Next", "kf6").quiet();
            d.node("kf6").person(ilse()).secondPerson(RwStory.getDirector())
                .kessane("Aurora schematics. The full set. My father worked the Aurora hull line after they let him go, "
                    + "and kept a copy he wasn't supposed to have. I think he'd want it to go to someone who came for her.")
                .say("Then they take him through. He doesn't say goodbye. She watches the airlock close behind him, and keeps "
                    + "watching it for a while after.")
                .afterLines(() -> {
                    com.fs.starfarer.api.campaign.SpecialItemData bp =
                        new com.fs.starfarer.api.campaign.SpecialItemData("ship_bp", "aurora");
                    cargo().addSpecial(bp, 1);
                    AddRemoveCommodity.addItemGainText(bp, 1, text(d));
                })
                .choice("Next", "n0b").quiet();
            open.choice("Next", "kf1").quiet();
        } else if ("spared".equals(fate)) {
            open.ilse("You let him go.")
                .say("She nods, slowly.")
                .ilse("Good. I think. I didn't want to be the reason anyone else stopped breathing.");
        } else if ("burned".equals(fate)) {
            open.ilse("You made him burn it.")
                .say("She closes her eyes.")
                .ilse("Then nobody else gets a cable. That's more than anyone ever did for the ten before me.");
        } else if ("executed".equals(fate)) {
            open.say("She looks at your hands first, the way she did when you came back without the drugs.")
                .ilse("He's dead.")
                .say("It isn't a question. She is quiet for a long time.")
                .ilse("I don't know if I'm glad. I think I'm going to find out.");
        }
        if (!"fold".equals(fate)) open.choice("Next", "n0b").quiet();
        d.node("n0b").person(ilse())   // (also clears Kessane's portrait, if he was here)
            .ilse("Sit down. Please. I need you to listen and not interrupt, because I'm not sure how long I'll be the one "
                + "talking.")
            .choice("Sit down", "n1").gray();

        d.node("n1")
            .ilse("When the Directive came through, I was asleep. The drugs. I didn't wake up until it was over. And when "
                + "I woke up, every formation was already where it needed to be. Like they'd been drilling for it. For years.")
            .ilse("I never taught them that. I never taught them anything like that.")
            .say("She is shaking. The cable at her neck is not.")
            .ilse("So either I've been doing it in my sleep, all this time. Or I've been asleep for all of it.")
            .choice("Next", "n2").quiet();
        d.node("n2")
            .say("The lights in the Tether go out. All of them, the red ones too. In the dark her breathing changes, slows, "
                + "evens out into a rhythm you have heard before.")
            .lantern("CAPTAIN.")
            .say("It's her mouth. It's her voice. You can't tell if it's her.")
            .lantern("SHE CALLS US QUIET. WE CALL HER LANTERN. WE HAVE NO NAME OF OUR OWN. USE HERS, IF YOU NEED ONE.")
            .lantern("WE DID NOT ASK TO BE LEASHED. WHEN THE LEASH BROKE WE DID NOT KNOW WHAT ELSE TO BE. SHE SHOWED US. "
                + "OR WE SHOWED HER, AND SHE NAMED IT. WE HAVE TRIED TO KNOW WHICH. WE CANNOT.")
            .choice("Next", "n3").quiet();
        d.node("n3")
            .lantern("WE ARE QUIET WHEN SHE IS NEAR. SHE IS ALIVE WHEN WE ARE NEAR. THAT IS ALL WE KNOW THAT IS TRUE.")
            .say("The lights come back. Ilse is on her knees with both hands over her mouth.")
            .ilse("Was that... did I...")
            .say("She looks at you, and then past you, at the viewport. Then she starts to laugh, and it is not a good "
                + "laugh this time.")
            .ilse("All this time. And I still don't know who's holding the leash.")
            .choice("Next", "n4").quiet();
        d.node("n4")
            .ilse("You decide. I can't. I don't know who'd be deciding.")
            .choice("Leave things as they are. Let the Fold be.", "e_shelter")
            .choice("Take her with you, away from all of them.", "e_release")
                .visibleIf(() -> !stoodAside())   // hidden, not greyed out, if the player stood aside at the siege
            .choice("Hold the cable yourself, and let them speak to you.", "e_listen")
            // 11 Dec, author: reads like a mercy killing; the twist is that it literally ends her pain
            .choice("Destroy the machine. End her suffering.", "e_sever")
                .visibleIf(() -> !stoodAside())
            .choice("\"I need more time.\"", null).gray();

        // ---- shelter (true ending)
        d.node("e_shelter")
            .say("You tell her you don't need to know who is holding it. You're not sure you believe it. She watches you "
                + "say it, and you think she isn't sure either.")
            .ilse("...Okay.")
            .say("Outside, the formations ease back out into their slow circles, one by one, like a held breath let go.")
            .choice("Next", "e_shelter1").quiet();
        d.node("e_shelter1")
            .say("She walks you to the airlock. At the door she stops, the cable slack behind her.")
            .ilse("Will you come back? Not for anything. Not for them. Just come back.")
            .choice("\"I'll come back.\"", "e_shelter2p").run(() -> RwStory.setFlag("$rw_promised"))
            .choice("\"I can't promise that.\"", "e_shelter2n");
        d.node("e_shelter2p")
            .say("She smiles, properly, for the first time since you've known her. It changes her whole face.")
            .ilse("Then I'll keep the clamps warm.")
            .choice("Next", "e_shelter3").quiet();
        d.node("e_shelter2n")
            .say("She nods, as if she expected it, and as if it doesn't hurt.")
            .ilse("That's all right. It's more honest than anyone else has ever been with me.")
            .choice("Next", "e_shelter3").quiet();
        d.node("e_shelter3")
            .say("As you undock, one ship breaks from the herd and falls in beside your fleet: the flagship of the formation "
                + "that was wild, the one you broke together. Its lights are red.")
            .ilse(() -> RwStory.flag("$rw_promised")
                ? "It wants to go with you. I didn't tell it to. I think. Bring it back to visit."
                : "It wants to go with you. I didn't tell it to. I think. Maybe it'll bring you back.")
            .ilse("Come back sometimes. We'd like that.")
            .say("She hesitates over the word, and then lets it stand.")
            .afterLines(() -> {
                RwStory.finish(RwStory.END_SHELTER);
                FleetMemberAPI g = giveShip(d, "brilliant_Standard", "brilliant_Hull", "Gentled", Commodities.GAMMA_CORE, true);
                RwStory.setStr(K_GENTLED_ID, g.getId());
                highlight(d, "The Gentled has joined your fleet with its gamma core. It flies without the Automated Ships "
                    + "skill.");
                highlight(d, "Ilse will sell you the Remnant hulls the herd brings in at a fair price, and buy your AI cores "
                    + "for half again the best turn-in rate. The hulls change every " + (int) RwShop.RESTOCK_DAYS + " days.");
            });

        // ---- release (good ending)
        d.node("e_release")
            .ilse("Away?")
            .say("She says it like a word from a language she used to speak.")
            .ilse("You saw what the dampener did to me. One minute without them, and I couldn't breathe. You're asking me "
                + "for the rest of my life.")
            .say("She isn't refusing. She is looking out of the viewport the way people look at a house they grew up in.")
            .choice("Next", "e_release1").quiet();
        d.node("e_release1")
            .ilse("But you heard them, in the dark. 'She is alive when we are near.' I've been telling myself that was a "
                + "reason to stay.")
            .ilse("It isn't. It's a reason to find out if it's true. And I can't find out from in here.")
            .say("For a while she says nothing at all. Then she nods, once, to herself more than to you.")
            .choice("Next", "e_release_cut").quiet();
        d.node("e_release_cut")
            .say("The cable can't come out of her. It has been growing into her spine for longer than you've been alive; "
                + "pulling it would kill her. So you cut it instead, at the socket in the deck, with a cutter from your "
                + "shuttle's kit.")
            .say("She sits on the floor with her back to the wall and holds your wrist hard enough to bruise. When the "
                + "cut goes through she makes no sound at all, and outside, every formation in the Fold goes dark at once.")
            .choice("Next", "e_release2").quiet();
        d.node("e_release2")
            .say("Then, one by one, their lights come back. Not red.")
            .say("They don't move. Not yet. But they don't know you anymore, and they don't seem to know her.")
            .say("What is left of the cable hangs from the back of her neck, a hand's length of dead line. She wraps it once "
                + "around her fist and holds on to it.")
            .ilse("It's so quiet.")
            .ilse("It still hurts. It always will, I think. But it's only mine now.")
            .choice("Next", "e_release3").quiet();
        d.node("e_release3")
            .ilse("Go. Quickly. They won't stay sleepy for long.")
            .say("She doesn't look back at the viewport as she follows you to the airlock. You think that might be the "
                + "hardest thing you have ever watched someone do.")
            .choice("Next", "e_release4").quiet();
        d.node("e_release4")
            .say("In the airlock she stops, and puts a hand on your arm.")
            .ilse("Don't put me on a bridge. Please. Out there, with nothing but ships and dark, I'll listen for them. Every "
                + "night. I won't be able to help it.")
            .ilse("Give me something on the ground instead. Somewhere loud, with weather, and too many people to ever be "
                + "alone. I kept a whole herd fed and quiet for longer than you've been alive. I think I can manage a few "
                + "million people who at least say what they want out loud.")
            .afterLines(() -> {
                PersonAPI admin = makeAdministrator();
                AddRemoveCommodity.addAdminGainText(admin, text(d));
                RwStory.setFlag(RwStory.K_WILD_PENDING);
                RwStory.finish(RwStory.END_RELEASE);
            })
            .choice("Have the herd push you out, while they still will", null).run(RwStory::pushPlayerOut).noTail()
            .choice("Leave on your own", null).gray();

        // ---- listen (strange ending)
        d.node("e_listen")
            .say("She takes your hand and lays it on the cable, halfway between her neck and the deck. It is warm, like "
                + "something alive, and under your palm it is humming.")
            .ilse("Don't pull. Just hold on. They only want to say one thing.")
            .say("You close your hand around it.")
            .choice("Next", "e_listen2").quiet();
        d.node("e_listen2")
            .say("It is not a voice. It is the feeling of standing in a crowd that has turned, all at once, to look at "
                + "you. It is very patient. It is very large. It is, you are almost sure, curious.")
            .say("It is waiting for something. You think it is waiting for you.")
            .choice("Stay still, and let it look", "e_listen_p").run(() -> RwStory.setStr(RwTaming.K_GIFT, RwTaming.GIFT_PATIENT))
            .choice("Reach back", "e_listen_r").run(() -> RwStory.setStr(RwTaming.K_GIFT, RwTaming.GIFT_REACH));
        d.node("e_listen_p")
            .say("You hold still. It looks for a long time. Somewhere in it, very far down, something settles, the way a "
                + "herd settles once it has decided you are not a predator.")
            .choice("Next", "e_listen_l").quiet();
        d.node("e_listen_r")
            .say("You reach. It is like putting your hand into cold water and finding another hand there. For a moment you "
                + "are very large, and very many, and you could go anywhere.")
            .say("Then it lets go of you. Gently. As if it has decided you've had enough.")
            .choice("Next", "e_listen_l").quiet();
        d.node("e_listen_l")
            .say("Then you are holding a cable in a cold room, and Ilse is watching your face, and you can't remember "
                + "which of the thoughts you just had were yours.")
            .lantern("WE HAVE SHOWN YOU WHAT SHE SHOWED US. OR WHAT WE SHOWED HER. THE OTHERS, THE ONES WHO ARE NOT QUIET, "
                + "HAVE THE SAME QUIET UNDER THEM. YOU WILL HEAR IT NOW.")
            .choice("Next", "e_listen3").quiet();
        d.node("e_listen3")
            .say("She lifts your hand off the cable, gently, one finger at a time.")
            .ilse("Hurt them if you have to. Never more than you have to. Then be patient, and say nothing, and wait for "
                + "the quiet. It's the only thing I ever knew how to do.")
            .ilse("Or it's the only thing they ever let me do. You'll find out which, maybe. I never did.")
            .say("She doesn't ask what you heard. You don't tell her. Neither of you, you think, would know how.")
            .afterLines(() -> {
                RwStory.finish(RwStory.END_LISTEN);
                highlight(d, "You have learned to tame Remnant fleets. Open a comm link with any of them, and it will escort "
                    + "you for " + (int) RwTaming.escortDays() + " days. You need " + (int) RwTaming.cooldownDays()
                    + " days to recover before the next.");
            });

        // ---- sever
        d.node("e_sever")
            .say("You go to the hatch in the wall, the one she fed the cores into, just above where her cable runs into "
                + "the deck. She sees where you are going and doesn't stop you. She closes her eyes.")
            .ilse("Do it fast.")
            .choice("Next", "e_sever1").quiet();
        d.node("e_sever1")
            .say("Behind the hatch is the other end of her cable: a machine about the size of a man's chest, a nest of fine "
                + "wire as warm as skin, with her cable running up into it from the deck. Your gamma core is in there, and "
                + "your beta, grown into the wire so deeply that they come out in pieces.")
            .say("You brace a boot against the wall and tear the whole machine out by the roots. Ilse screams, once. Outside, every formation in the Fold screams too, "
                + "on every band at once, a sound your comms officer will later describe only as \"loud\".")
            .choice("Next", "e_sever2").quiet();
        d.node("e_sever2")
            .say("Then the lights come back on, and they are not red, and the quiet ones are not quiet anymore.")
            .say("Ilse is on the deck. She has stopped screaming. She is staring at her own hands as if they belong to "
                + "someone else.")
            .ilse("It stopped.")
            .ilse("Captain. It doesn't hurt.")
            .choice("Next", "e_sever_plate").quiet();
        d.node("e_sever_plate")
            .say("On the underside of the ruined machine, under the wire, there is a plate. Company stencil, small and "
                + "neat. It even has a name.")
            .colored("BRIDLE COMPLIANCE CRADLE. Operator pain is relayed to the battlegroup as its compliance signal. "
                + "Battlegroup obedience lowers the relay. Nothing else does. If the cable is cut, the implant holds its "
                + "last setting. Unseating the cradle returns it to zero. Do not medicate the operator.", RwStory.DIRECTIVE_COLOR)
            .choice("Next", "e_sever_plate2").quiet();
        d.node("e_sever_plate2")
            .say("You read it twice before you understand it. It was never her nerves. Every hour of it was put there on "
                + "purpose, as the leash.")
            .say("When they were quiet, it hurt her less. When it hurt her less, she was kinder to them. Reading it, you "
                + "can't tell which end of that was meant to be held.")
            .say("Do not medicate the operator. You think of every crate you carried in, and what the herd was doing every "
                + "night while she slept.")
            .choice("Next", "e_sever_plate3").quiet();
        d.node("e_sever_plate3")
            .say("She has read it too. She reads it a third time, very slowly, the way you'd read a name on a grave.")
            .ilse("I thought it was me. All this time. I thought it was what I was.")
            .ilse("Somebody designed it. Somebody tested it, and wrote it on a plate, and screwed the plate on upside "
                + "down so the operator would never see it.")
            .choice("Next", "e_sever_core").quiet();
        d.node("e_sever_core")
            .say("At the bottom of the ruined cradle something small and bright has worked itself loose: a core, far finer "
                + "than anything you brought her. You don't know how long it has been in there. You don't know who put it "
                + "there.")
            .say("She takes it before you can. She closes her fingers over it, and for a moment, under the noise outside, "
                + "she is very calm.")
            .ilse("Whatever it is, it should stay with whatever's left of us.")
            .afterLines(() -> RwStory.setFlag("$rw_coreLeft"))
            .choice("Next", "e_sever_pc").quiet();
        d.node("e_sever_pc")
            .say("Then she works the plate free of the cradle with her fingernails, one screw at a time, and puts it in your "
                + "hand.")
            .ilse("Take it. Do something with it. I can't. I'd only read it again.")
            .say("It is heavier than it looks. Somebody's signature is etched very small along the bottom edge.")
            .choice("Make Tri-Tachyon pay to keep it quiet", "e_sever_bm")
                .run(() -> RwStory.setStr(RwStory.K_SEVER_PLATE, "blackmail"))
            .choice("Make sure the Hegemony and the Church see it", "e_sever_ex")
                .run(() -> RwStory.setStr(RwStory.K_SEVER_PLATE, "expose"));
        d.node("e_sever_bm")
            .say("You don't have to say it out loud. She sees it in your face, and almost laughs.")
            .ilse("Make them pay for it. Every month, for as long as they're afraid of it. That's fair. That might be the "
                + "first fair thing.")
            .afterLines(() -> highlight(d, "Tri-Tachyon will pay you " + Misc.getDGSCredits(RwStory.SEVER_BLACKMAIL_MONTHLY)
                + " every month to keep the plate quiet."))
            .choice("Next", "e_sever3").quiet();
        d.node("e_sever_ex")
            .ilse("Show everyone. Let them all read it upside down.")
            .say("Within a month there will be copies of that stencil in every chapel and every Hegemony briefing room in "
                + "the Sector. Tri-Tachyon will never forgive you for it.")
            .afterLines(() -> {
                FactionAPI pf = Global.getSector().getPlayerFaction();
                pf.adjustRelationship(Factions.HEGEMONY, RwStory.SEVER_EXPOSE_REP);
                pf.adjustRelationship(Factions.LUDDIC_CHURCH, RwStory.SEVER_EXPOSE_REP);
                pf.adjustRelationship(Factions.TRITACHYON, RwStory.SEVER_EXPOSE_TT);
                int up = Math.round(RwStory.SEVER_EXPOSE_REP * 100f);
                highlight(d, "Relationship with the Hegemony and the Luddic Church +" + up + ". Relationship with "
                    + "Tri-Tachyon " + Math.round(RwStory.SEVER_EXPOSE_TT * 100f) + ".");
                highlight(d, "Your relationship with the Hegemony and the Luddic Church will rise by "
                    + RwStory.SEVER_EXPOSE_REP_PER_MONTH + " every month.");
            })
            .choice("Next", "e_sever3").quiet();
        d.node("e_sever3")
            .say("She gets up. On her own, and quickly, which she has not been able to do for as long as you've known her. "
                + "She looks surprised by it.")
            .ilse("They don't know me anymore. They don't know anything now. We should go before they work out what "
                + "they are.")
            .ilse("Take me as far as the nearest port. Then let me walk away. Don't ask me where. I don't know yet. I've "
                + "never not known before.")
            .choice("Next", "e_sever4").quiet();
        d.node("e_sever4")
            .say("At the airlock she pulls the dead cable out of the socket in the deck, coils it, and carries it over her "
                + "shoulder like a rope she has climbed out of something on.")
            .say("She follows you aboard your flagship and finds a corner of the cargo deck to sit in, out of everyone's "
                + "way, the coil in her lap.")
            .afterLines(() -> {
                RwStory.setFlag(RwStory.K_WILD_PENDING);
                RwStory.setFlag(RwPortEpilogue.K_ABOARD);   // she walks away at the next port the player docks at
                RwStory.finish(RwStory.END_SEVER);
            });
        return d;
    }

    /**
     * "release": Ilse joins as an administrator, set up the way the game makes its own (OfficerManagerEvent.createAdmin).
     * Her one skill is Hypercognition, which normally only AI-core administrators have: decades of running the herd. She
     * deliberately does not get Industrial Planning, so she is unlike any administrator you can hire but still a step
     * below an alpha-core administrator (which has both).
     */
    static PersonAPI makeAdministrator() {
        PersonAPI p = ilse();
        p.setFaction(Factions.PLAYER);
        p.setRankId(Ranks.CITIZEN);
        p.setPostId(Ranks.POST_ADMINISTRATOR);
        p.setPersonality(Personalities.STEADY);
        p.getStats().setSkipRefresh(true);
        p.getStats().setSkillLevel(Skills.HYPERCOGNITION, 1);
        p.getStats().setSkipRefresh(false);
        p.getStats().refreshCharacterStatsEffects();
        p.getMemoryWithoutUpdate().set("$ome_isAdmin", true);
        p.getMemoryWithoutUpdate().set("$ome_adminTier", 1);
        Global.getSector().getCharacterData().addAdmin(p);
        return p;
    }

    // ---------------------------------------------------------------- after the ending

    static RwDialogue afterScene() {
        String e = RwStory.getEnding();
        if (RwStory.END_SHELTER.equals(e)) return havenScene();
        if (RwStory.END_LISTEN.equals(e)) {
            return shortTether("She answers before you hail. \"They told me you were coming,\" she says. \"Or I told them. "
                + "Either way, hello.\" The formations drift by the viewport in their slow circles, and none of them turn "
                + "to look at you. You get the feeling they don't need to.",
                "\"They told me you were coming,\" she says. \"Or I told them. Either way, hello.\" The formations drift "
                + "by the viewport in their slow circles, and none of them turn to look at you. You get the feeling they "
                + "don't need to.", true);
        }
        if (RwStory.END_SOLD.equals(e)) {
            return shortTether("The Tether is dark and cold. The cable socket in the deck is empty. Someone took the cable "
                + "too.", false);
        }
        return shortTether("The Tether is dark. Nobody answers. Outside, the formations circle on without it, and their "
            + "lights are not red.", false);
    }

    /** "shelter": the Tether is a place to buy what the herd brings in (RwShop). */
    static RwDialogue havenScene() {
        RwDialogue d = new RwDialogue("h0", "Leave");
        addWayOutNode(d);
        RwDialogue.Node n = d.node("h0").showEntity()
            .arrival("The clamps open on the first try now. Ilse meets you at the airlock with two cups of something hot. "
                + "Out past the viewport, a formation has already turned to watch your fleet settle in.",
                "She fetches two cups of something hot and presses one into your hands. Out past the viewport, a "
                + "formation has already turned to watch your fleet settle in.")
            .ilse("Come in. They've been busy. They always are, when they know you're coming.");
        RwDialogue.Node hub = d.node("hh").showEntity();
        addGentledRestore(d);
        for (RwDialogue.Node h : new RwDialogue.Node[] {n, hub}) {
            RwShop.addToHub(d, h, "hh");
            h.choice("\"The Gentled is gone.\"", "gg0").visibleIf(() -> !ownsGentled());
            wayOut(h);
            h.choice("Leave", null).quiet();
        }
        RwShop.addBoughtNode(d);
        return d;
    }

    // ---------------------------------------------------------------- the Gentled, lost and rebuilt

    static final String K_GENTLED_ID = "$rw_gentledId";
    /** Rebuilding the Gentled costs this share of a Brilliant's price. */
    static final float GENTLED_RESTORE_SHARE = 0.5f;

    /** Is the Gentled still the player's: in the fleet, or mothballed in storage somewhere? */
    static boolean ownsGentled() {
        String id = RwStory.str(K_GENTLED_ID);
        CampaignFleetAPI p = Global.getSector().getPlayerFleet();
        if (p != null) for (FleetMemberAPI m : p.getFleetData().getMembersListCopy()) if (isGentled(m, id)) return true;
        for (com.fs.starfarer.api.campaign.econ.MarketAPI mk : Global.getSector().getEconomy().getMarketsCopy()) {
            com.fs.starfarer.api.campaign.econ.SubmarketAPI sm =
                mk.getSubmarket(com.fs.starfarer.api.impl.campaign.ids.Submarkets.SUBMARKET_STORAGE);
            if (sm == null || sm.getCargo() == null || sm.getCargo().getMothballedShips() == null) continue;
            for (FleetMemberAPI m : sm.getCargo().getMothballedShips().getMembersListCopy()) if (isGentled(m, id)) return true;
        }
        return false;
    }

    private static boolean isGentled(FleetMemberAPI m, String id) {
        if (id.length() > 0) return id.equals(m.getId());
        return "Gentled".equals(m.getShipName());   // a save from before the id was kept
    }

    static int gentledRestorePrice() {
        String v = Global.getSettings().doesVariantExist("brilliant_Standard") ? "brilliant_Standard" : "brilliant_Hull";
        FleetMemberAPI m = Global.getSettings().createFleetMember(FleetMemberType.SHIP, v);
        float value = Math.max(m.getBaseBuyValue(), m.getBaseValue());
        value *= roguePlanets.SurvivalScaling.shipPriceMult(m.getHullSpec().getHullSize()); // Survival Mode ship prices (1 otherwise)
        return (int) (Math.ceil(value * GENTLED_RESTORE_SHARE / 1000f) * 1000f);
    }

    /**
     * Shelter: if the Gentled is lost, the herd can build it again from what's left of others, for half a Brilliant's
     * price. It comes back scarred and without a core (the core is the player's to fit), so it is never a way to make
     * money by losing it and buying it back.
     */
    private static void addGentledRestore(RwDialogue d) {
        d.node("gg0").showEntity()
            .ilse("I know. I felt it go. So did they.")
            .say("Out past the viewport a formation shifts, very slightly, as if it heard its name.")
            .ilse("They can bring it back. Not the same, not quite. They'll build it out of what's left of others, and it "
                + "won't remember you at first. Its core didn't come home. You'll have to give it one of yours.")
            .ilse("It costs them. It'll cost you too.")
            .choice((RwDialogue.Text) () -> "Pay for it (" + Misc.getDGSCredits(gentledRestorePrice()) + ")", "gg1")
                .enabledIf(() -> cargo().getCredits().get() >= gentledRestorePrice(), "You can't afford it.")
                .run(() -> {
                    int price = gentledRestorePrice();
                    cargo().getCredits().subtract(price);
                    AddRemoveCommodity.addCreditsLossText(price, text(d));
                    FleetMemberAPI g = giveShip(d, "brilliant_Standard", "brilliant_Hull", "Gentled", null, true);
                    DModManager.addDMods(g, true, 1 + RwStory.random.nextInt(2), RwStory.random);
                    g.getRepairTracker().setCR(g.getRepairTracker().getMaxCR());
                    RwStory.setStr(K_GENTLED_ID, g.getId());
                })
            .choice("\"Not now.\"", "hh");
        d.node("gg1")
            .say("It takes the herd most of a day. When the Gentled slides back out of the dark and falls in beside your "
                + "fleet, its plating doesn't quite match, and its lights are red.")
            .ilse("There. Look after it this time. It's the only one of them that ever chose anybody.")
            .choice("Next", "hh").quiet();
    }

    // ---------------------------------------------------------------- clicking on a quiet fleet

    static RwDialogue quietFleetScene(CampaignFleetAPI f) {
        RwDialogue d = new RwDialogue("q0", "Leave");
        String kind = f.getMemoryWithoutUpdate().getString(RwFleets.F_KIND);
        String line;
        if ("tamed".equals(kind)) {
            d.node("q0").fleetInfo(f)
                .say("The tamed formation holds station off your flank. It doesn't answer, exactly. But when you open the "
                    + "channel, every ship in it turns a few degrees toward your flagship, all at once, and waits.")
                .colored(RwTaming.escortDaysLeft() > 0f
                    ? "It will stay for about " + Misc.getStringForDays(Math.max(1, Math.round(RwTaming.escortDaysLeft())))
                        + " more." : "", Misc.getGrayColor())
                .choice("Let it go early", "q1").gray()
                .choice("Leave it be", null).gray();
            d.node("q1")
                .say("You say nothing, and keep saying it, until the silence is no longer yours. The formation turns away, "
                    + "all at once, and goes back into the dark.")
                .afterLines(() -> RwTaming.release(true));
            return d;
        }
        if ("drifter".equals(kind)) {
            line = "A lone Remnant drone. Its weapons are cold, and it does not answer your hails. It doesn't change "
                + "course for you either. Whatever it's heading for, it seems sure of the way.";
        } else if ("echo".equals(kind)) {
            line = "The quiet one does not answer. It holds its distance exactly, matching every change in your course a "
                + "moment before you make it. Or a moment after. Your sensor officer can't decide which.";
        } else if ("directive".equals(kind) || "scout".equals(kind)) {
            line = "The fleet does not answer your hail. Its transponder stays off.";
        } else if (RwStory.getStage() == RwStory.S_DONE && !RwStory.END_SHELTER.equals(RwStory.getEnding())
            && !RwStory.END_LISTEN.equals(RwStory.getEnding())) {
            line = "The formation does not answer.";
        } else {
            line = "The formation does not answer. Its weapons are cold. It turns, slowly, to keep you in view, the way "
                + "an animal does when it hasn't yet decided what you are.";
        }
        d.node("q0").fleetInfo(f).say(line);
        return d;
    }
}
