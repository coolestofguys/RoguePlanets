package roguePlanets.heldbreath;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.CoreInteractionListener;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.impl.campaign.procgen.SalvageEntityGenDataSpec;
import com.fs.starfarer.api.impl.campaign.procgen.SalvageEntityGenDataSpec.DropData;
import com.fs.starfarer.api.impl.campaign.procgen.themes.SalvageEntityGeneratorOld;
import com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.SalvageEntity;
import com.fs.starfarer.api.util.Misc;

/**
 * Every conversation in "The Held Breath". Long scenes are split into short parts with a "next" choice, and the text is
 * never wiped. Who gave the hold order, and what is on the far end now, are never answered.
 */
public class HbScenes {

    // ---------------------------------------------------------------- entry points

    /** From rule hb_gateTalk: the story's business at the held gate. */
    public static boolean openGate(InteractionDialogAPI dialog) {
        HbDialogue d = gateScene();
        if (d == null) return false;
        d.takeOver(dialog);
        return true;
    }

    /** What the gate's story option says right now, or null when there is nothing to do there. */
    public static String gateOptionLabel() {
        int s = HbStory.getStage();
        switch (s) {
            case HbStory.S_NONE: return "Listen to the light in the gate's throat";
            case HbStory.S_REPLY: return replyReady() ? "Hear the captain's reply" : "Check the relay buoy";
            case HbStory.S_LUSK: return luskReady() ? "Hear the new message on the buoy" : "Check the relay buoy";
            case HbStory.S_TENDER: return "Check the relay buoy";
            case HbStory.S_TUNE: return HbStory.flag(HbStory.K_TUNER) ? "Fit the throat tuner" : "Check the relay buoy";
            case HbStory.S_LETTER:
            case HbStory.S_RHEE:
            case HbStory.S_PATH: return "Open the channel to the Halcyon Approach";
            case HbStory.S_TRUTH:
            case HbStory.S_FINALE: return "Open the channel to Captain Vey";
            case HbStory.S_DONE:
                if (HbStory.END_ONWARD.equals(HbStory.getEnding()) && !HbStory.flag(HbStory.K_ONWARD_HEARD)
                    && HbStory.daysSinceDone() >= HbStory.ONWARD_ECHO_DAYS) return "Check the relay buoy";
                if (HbStory.END_HELD.equals(HbStory.getEnding())) return "Watch the light in the throat";
                return null;
            default: return null;
        }
    }

    /** From rule hb_entityOpen / hb_quietComm: the tender station, or one of the story's fleets. */
    public static boolean open(InteractionDialogAPI dialog, SectorEntityToken target) {
        if (dialog == null || target == null) return false;
        HbDialogue d = null;
        if (target instanceof CampaignFleetAPI) {
            CampaignFleetAPI f = (CampaignFleetAPI) target;
            if (f.getMemoryWithoutUpdate().getBoolean(HbFleets.F_PATH)) d = pathScene(f);
            else d = talkerScene(f, f == HbFleets.getTalker() ? HbFleets.talkScene() : "");
        } else {
            String kind = target.getMemoryWithoutUpdate().getString(HbStory.E_KIND);
            if ("tender".equals(kind)) d = tenderScene();
        }
        if (d == null) return false;
        d.takeOver(dialog);
        return true;
    }

    /** From the script: a fleet has reached the player and opens its talk. */
    static boolean showTalker(CampaignFleetAPI f) {
        HbDialogue d = talkerScene(f, HbFleets.talkScene());
        return d != null && d.show(f);
    }

    /** From rule hb_settleSel: bring the Halcyon's people to this world. */
    public static boolean openSettle(InteractionDialogAPI dialog) {
        SectorEntityToken t = dialog.getInteractionTarget();
        if (!(t instanceof PlanetAPI) || !HbColony.eligible(t)) return false;
        settleScene((PlanetAPI) t).takeOver(dialog);
        return true;
    }

    // ---------------------------------------------------------------- small helpers

    private static TextPanelAPI text(HbDialogue d) { return d.getDialog().getTextPanel(); }
    private static CargoAPI cargo() { return Global.getSector().getPlayerFleet().getCargo(); }
    private static int have(String id) { return (int) cargo().getCommodityQuantity(id); }

    private static void take(HbDialogue d, String id, int qty) {
        cargo().removeCommodity(id, qty);
        AddRemoveCommodity.addCommodityLossText(id, qty, text(d));
    }

    private static void highlight(HbDialogue d, String s) { text(d).addParagraph(s, Misc.getHighlightColor()); }

    private static String playerName() {
        try { return Global.getSector().getPlayerPerson().getNameString(); } catch (Throwable t) { return "the fleet"; }
    }

    private static boolean replyReady() { return HbStory.daysInStage() >= HbStory.REPLY_DAYS; }
    private static boolean luskReady() { return HbStory.daysInStage() >= HbStory.LUSK_DAYS; }

    /** The part of a time-dilated message that has arrived so far, cut off mid-word with a dash. */
    private static String partial(String full, float fraction) {
        int n = Math.max(4, Math.min(full.length() - 1, (int) (full.length() * Math.max(0f, Math.min(1f, fraction)))));
        return full.substring(0, n).trim() + "—";
    }

    private static int daysLeft(float total) {
        return Math.max(1, (int) Math.ceil(total - HbStory.daysInStage()));
    }

    private static String tenderSystem() { return HbStory.systemName(HbStory.getTender()); }

    private static int tenderDistance() {
        SectorEntityToken g = HbStory.getGate(), t = HbStory.getTender();
        if (g == null || t == null || g.getStarSystem() == null || t.getStarSystem() == null) return 10;
        return Math.max(1, Math.round(Misc.getDistanceLY(g.getStarSystem().getLocation(), t.getStarSystem().getLocation())));
    }

    // ---------------------------------------------------------------- the gate

    static HbDialogue gateScene() {
        switch (HbStory.getStage()) {
            case HbStory.S_NONE: return firstContactScene();
            case HbStory.S_REPLY: return replyReady() ? replyScene() : buoyScene(REPLY_LINE, HbStory.REPLY_DAYS);
            case HbStory.S_LUSK: return luskReady() ? luskScene() : buoyScene(nextLine(), HbStory.LUSK_DAYS);
            case HbStory.S_TENDER: return tenderReminderScene();
            case HbStory.S_TUNE: return HbStory.flag(HbStory.K_TUNER) ? tuneScene() : tenderReminderScene();
            case HbStory.S_LETTER:
            case HbStory.S_RHEE: return channelScene();
            case HbStory.S_TRUTH: return truthScene();
            case HbStory.S_PATH: return pathWaitScene();
            case HbStory.S_FINALE: return finaleScene();
            case HbStory.S_DONE:
                if (HbStory.END_ONWARD.equals(HbStory.getEnding())) return onwardEchoScene();
                if (HbStory.END_HELD.equals(HbStory.getEnding())) return heldWatchScene();
                return null;
            default: return null;
        }
    }

    // ---- stage 0: first contact

    static HbDialogue firstContactScene() {
        HbDialogue d = new HbDialogue("fc0", "Leave");
        d.node("fc0").illustration("dead_gate")
            .say("Up close, the light isn't coming off the gate's hull. It's coming out of the throat: a pale, even white, "
                + "like a window with the sun behind it. It swells and fades so slowly that your sensor officer has to put "
                + "a timer on it to be sure. Fourteen seconds in. Fourteen seconds out.")
            .say("Under the light there is a signal. A Domain transit transponder, the kind that went out of production two "
                + "centuries ago, broadcasting one long, unbroken note.")
            .choice("Have comms slow the signal down", "fc1")
            .choice("Leave it alone", null).quiet();
        d.node("fc1")
            .say("It takes your comms officer most of an hour to understand that the note isn't a note. It's a word, "
                + "stretched across the whole of the last few days. Compressed, it becomes a man's voice, unhurried, "
                + "halfway through a routine call:")
            .colored("\"Gate control, Halcyon Approach, entering the throat now, requesting our arrival sl—\"", HbStory.VEY_COLOR)
            .say("It ends there. Not because it was cut off. Because that is as far as he has got.")
            .say("Your archivist finds the name in the oldest registry aboard: the Halcyon Approach, a Domain liner, "
                + "fourteen hundred passengers, outbound for the Domain core. She entered this gate on the last day there "
                + "were gates, and she was never logged out of it.")
            .choice("Answer him", "fc2")
            .choice("Leave it alone", null).quiet();
        d.node("fc2")
            .say("Your comms officer warns you how it will go. On his side, your answer will arrive a moment after he "
                + "finishes speaking. On yours, his reply could take days. Whatever is in that throat, time there barely "
                + "moves at all.")
            .choice("\"Halcyon Approach, this is " + playerName() + ". Can you hear me?\"", "fc3")
            .choice("\"Halcyon Approach, please respond.\"", "fc3");
        d.node("fc3")
            .say("You send it. Your crew rigs a relay buoy on the gate's rim, set to listen and to pass on anything that "
                + "comes back, wherever you are. Then there is nothing to do but wait.")
            .onEnter(() -> { if (HbStory.getStage() == HbStory.S_NONE) HbStory.setStage(HbStory.S_REPLY); });
        return d;
    }

    // ---- the buoy, while a message is still arriving

    static final String REPLY_LINE = "Gate control, this is Captain Vey of the Halcyon Approach. We're showing a hold on "
        + "the throat. Why are we holding?";

    private static String nextLine() {
        if (HbStory.truthPath()) return "Gate control, that is not funny. Two hundred— Identify yourself.";
        if (HbStory.lied()) return "Gate control. You aren't gate control. My name is Teodor Lusk.";
        return "Whoever you are, don't do that again. The captain took your silence for a fault.";
    }

    static HbDialogue buoyScene(String line, float total) {
        HbDialogue d = new HbDialogue("b0", "Leave");
        float frac = HbStory.daysInStage() / total;
        int left = daysLeft(total);
        d.node("b0").illustration("dead_gate")
            .say("The relay buoy has caught the start of an answer, a syllable at a time. So far it says:")
            .colored("\"" + partial(line, frac) + "\"", HbStory.VEY_COLOR)
            .say("At this rate the rest will be in within " + left + (left == 1 ? " day" : " days")
                + ". The buoy will pass it on to you wherever you are.");
        return d;
    }

    // ---- stage 1: the captain's reply, and the player's path

    static HbDialogue replyScene() {
        HbDialogue d = new HbDialogue("r0", "Leave");
        d.node("r0").illustration("dead_gate")
            .say("The buoy has all of it now. Played back at speed, it's the same unhurried voice, a little puzzled:")
            .vey("Gate control, this is Captain Vey of the Halcyon Approach. We're showing a hold on the throat, and the "
                + "board's lit with a transit fault I don't recognise. I have fourteen hundred passengers and a dinner "
                + "service in progress. Why are we holding?")
            .say("Behind him, very faintly, someone laughs at a joke you will never hear the end of.")
            .say("He thinks you are gate control. Whatever you send now, he will hear it a moment after he stopped speaking. "
                + "It will be days before anything comes back.")
            .choice("Tell him the truth", "r_truth")
            .choice("Answer as gate control: a routine hold", "r_lie")
            .choice("Say nothing", "r_silence");
        d.node("r_truth")
            .say("\"Captain Vey, there is no gate control. The gates went dark the moment you entered the throat. You have "
                + "been holding for two hundred years.\"")
            .say("You send it. It is out of your hands the instant you do. On his side, it will arrive before he has taken "
                + "his hand off the comm switch.")
            .onEnter(() -> HbStory.setStr(HbStory.K_PATH, "truth"))
            .choice("Continue", "r_end");
        d.node("r_lie")
            .say("\"Halcyon Approach, gate control. Routine hold. Please stand by.\"")
            .say("It's the sort of thing gate control must have said a hundred times a day. It's what he expects to hear, "
                + "and he will hear it in less than a second.")
            .onEnter(() -> HbStory.setStr(HbStory.K_PATH, "lie"))
            .choice("Continue", "r_end");
        d.node("r_silence")
            .say("You don't answer. Maybe there is no right thing to say. On his side the silence will last only a few "
                + "seconds, but to a captain with a fault on his board, a few seconds is a long time.")
            .onEnter(() -> HbStory.setStr(HbStory.K_PATH, "silence"))
            .choice("Continue", "r_end");
        d.node("r_end")
            .say("The buoy goes back to listening.")
            .onEnter(() -> { if (HbStory.getStage() == HbStory.S_REPLY) HbStory.setStage(HbStory.S_LUSK); });
        return d;
    }

    // ---- stage 2: Lusk

    static HbDialogue luskScene() {
        HbStory.placeTender();
        HbDialogue d = new HbDialogue("l0", "Leave");
        String where = "the " + tenderSystem() + " system, " + tenderDistance() + " light-years from here";
        if (HbStory.truthPath()) {
            d.node("l0").illustration("dead_gate")
                .say("The reply comes in two voices. The first is Vey's, and it isn't the voice of a man who believes you yet.")
                .vey("Gate control, that is not funny. Two hundred... Identify yourself.")
                .say("A gap, long even compressed. Then a second voice cuts in on the same channel: younger, quick, with a "
                    + "technician's way of saying numbers.")
                .lusk("Captain, it isn't a joke. Look at the throat telemetry. Look for the far beacon. There isn't one.")
                .choice("Continue", "l1");
            d.node("l1")
                .lusk("Whoever you are out there: I'm Teodor Lusk, Gate Authority, travelling as a passenger, and I've been "
                    + "staring at this board since the hold started. By our clocks, that was four minutes ago. Thank you "
                    + "for not lying to us. A hold this long means "
                    + "the far end is gone. If you want to bring us out, the jump has to be bled into your side slowly, or "
                    + "it shears. That takes a throat tuner. Every Authority tender carried one.")
                .vey("Lusk, you're not cleared to... Fine. Fine. My navigator is sending you the tender registry. She says "
                    + "the nearest was stationed in " + where + ".")
                .say("Then, quieter, as if he's forgotten the channel is open:")
                .vey("Two hundred years.")
                .choice("Continue", "l_end");
        } else if (HbStory.lied()) {
            d.node("l0").illustration("dead_gate")
                .say("The reply is short, and it isn't from the captain. It comes on a different band, a private Authority "
                    + "tightbeam, and the voice is young and quick and very quiet.")
                .lusk("Gate control. You aren't gate control. My name is Teodor Lusk, Gate Authority, travelling as a "
                    + "passenger, and I can read a board. There's no far beacon. There's no traffic. Our clocks say "
                    + "we've been holding for four minutes. The clock on the throat says something my eyes keep refusing "
                    + "to read.")
                .choice("Continue", "l1");
            d.node("l1")
                .lusk("I don't know who you are. But you told him it was routine, and he believed you, and right now that's "
                    + "the kindest thing anyone could do for the fourteen hundred people in this hull. Please don't tell "
                    + "him. Not yet. Not until I can tell him something we can do.")
                .lusk("Here's what we can do. A hold this long means the far end is gone. To bring us out, the jump has to be "
                    + "bled into your side, slowly, or it shears. That takes a throat tuner. Every Authority tender carried "
                    + "one. The registry in my head says the nearest was stationed in " + where + ".")
                .choice("Continue", "l_end");
        } else {
            d.node("l0").illustration("dead_gate")
                .say("The buoy is shrieking before you've finished reading its log. The light in the gate jumped, hard, for "
                    + "a quarter of a second: a flare your sensors file as a stress event in a hull they cannot see.")
                .say("Then a voice on a private Authority band, young and quick and frightened:")
                .lusk("Whoever you are, don't do that again. The captain took your silence for a fault at the far end and "
                    + "ordered the engines up to push through the hold. You can't push through a hold. I pulled a breaker "
                    + "I'm not supposed to be able to reach. He's going to try again in about forty seconds, our time.")
                .choice("Continue", "l1");
            d.node("l1")
                .lusk("My name's Teodor Lusk, Gate Authority, travelling as a passenger. By our clocks we've been holding for "
                    + "four minutes and some, and a hold this long means the far end is "
                    + "gone. If you want us out in one piece, the jump has to be bled into your side, slowly. That takes a "
                    + "throat tuner. Every Authority tender carried one. The nearest was stationed in " + where + ".")
                .lusk("Please hurry. I don't know what forty seconds is on your side. I've tried to do the arithmetic. I "
                    + "can do it. I just can't make it mean anything.")
                .choice("Continue", "l_end");
        }
        d.node("l_end")
            .say("The coordinates match a dead system. Whatever is left of the tender will be there.")
            .onEnter(() -> { if (HbStory.getStage() == HbStory.S_LUSK) HbStory.setStage(HbStory.S_TENDER); });
        return d;
    }

    static HbDialogue tenderReminderScene() {
        HbDialogue d = new HbDialogue("tr0", "Leave");
        d.node("tr0").illustration("dead_gate")
            .say("The buoy has nothing new. The light in the throat breathes in and out, in no hurry at all.")
            .say("Lusk said the throat tuner would be aboard the Gate Authority tender in the " + tenderSystem() + " system.");
        return d;
    }

    // ---------------------------------------------------------------- stage 3: the tender station

    private static boolean canCut() {
        return have(Commodities.SUPPLIES) >= HbStory.TENDER_SUPPLIES && have(Commodities.HEAVY_MACHINERY) >= HbStory.TENDER_MACHINERY;
    }

    static HbDialogue tenderScene() {
        HbDialogue d = new HbDialogue("t0", "Leave");
        if (HbStory.flag(HbStory.K_TENDER_OPEN)) {
            d.node("t0").illustration("abandoned_station2")
                .say("The tender hangs where you left it, open now, and quieter than before. There is nothing left to read.");
            addTenderSalvage(d, d.node("t0"));
            return d;
        }
        d.node("t0").illustration("abandoned_station2")
            .say("The tender is a Gate Authority maintenance hull, long and narrow, built to sit inside a gate's throat for "
                + "weeks at a time. Its lights have been off for two hundred years. Its airlock still carries the Authority "
                + "seal, and the seal is still asking, politely, for a clearance code nobody alive has.")
            .choice("Cut through (" + HbStory.TENDER_SUPPLIES + " supplies, " + HbStory.TENDER_MACHINERY + " heavy machinery)", "t1")
                .enabledIf(HbScenes::canCut, "You need " + HbStory.TENDER_SUPPLIES + " supplies and "
                    + HbStory.TENDER_MACHINERY + " heavy machinery.")
            .choice("Leave", null).quiet();
        d.node("t1")
            .onEnter(() -> {
                take(d, Commodities.SUPPLIES, HbStory.TENDER_SUPPLIES);
                take(d, Commodities.HEAVY_MACHINERY, HbStory.TENDER_MACHINERY);
                HbStory.setFlag(HbStory.K_TENDER_OPEN);
                HbStory.setFlag(HbStory.K_TUNER);
                if (HbStory.getStage() == HbStory.S_TENDER) HbStory.setStage(HbStory.S_TUNE);
            })
            .say("Your crews cut in. Inside, everything is tidy. Somebody put the tools back before they left.")
            .say("The throat tuner is where Lusk said it would be: a rack of field coils the size of a shuttle, still in its "
                + "cradle, still sealed.")
            .say("Above the cradle, the station log is waiting on its last entry.")
            .choice("Read the last entry", "t2");
        d.node("t2")
            .colored("TENDER 14, GATE AUTHORITY. 14:02. ORDER RECEIVED, ALL STATIONS: ALL THROATS TO CLOSE. VESSELS IN "
                + "TRANSIT ARE NOT TO COMPLETE. HOLD ALL VESSELS IN TRANSIT. HOLD PENDING AUTHORITY.", HbStory.GLOW_COLOR)
            .colored("14:03. CONFIRMED. HOLDING.", HbStory.GLOW_COLOR)
            .colored("14:09. NO FURTHER INSTRUCTION.", HbStory.GLOW_COLOR)
            .say("There is nothing after that. Not who gave the order. Not why. Not what authority anyone was waiting for.")
            .say("Held, not lost. Somebody, at the very end, decided that much.")
            .choice("Load the tuner", "t3");
        d.node("t3")
            .say("The tuner goes into your largest hold. Your quartermaster asks what it is. You tell her it's a way of "
                + "letting somebody breathe out.");
        addTenderSalvage(d, d.node("t3"));
        return d;
    }

    private static void addTenderSalvage(HbDialogue d, HbDialogue.Node n) {
        n.choice("Salvage what's left of the tender", "t_salv").visibleIf(() -> !HbStory.flag(HbStory.K_TENDER_SALVAGED));
        n.choice("Leave", null).quiet();
        d.node("t_salv")
            .say("Your crews go through the tender deck by deck. The Authority took its people when it left, but not its "
                + "stores, and two hundred years of nobody has kept them very well.")
            .afterLines(() -> {
                HbStory.setFlag(HbStory.K_TENDER_SALVAGED);
                showLoot(d, tenderLoot());
            })
            .choice("Leave", null).quiet();
    }

    // ---------------------------------------------------------------- stage 4: the tuner

    static HbDialogue tuneScene() {
        HbDialogue d = new HbDialogue("u0", "Leave");
        d.node("u0").illustration("dead_gate")
            .say("Fitting the tuner takes your engineers most of a day. It goes into a maintenance socket on the gate's inner "
                + "rim that nobody has opened since the Domain.")
            .say("When it comes alive, the light in the throat doesn't brighten. It slows, the way a held breath slows when "
                + "you finally let a little of it go. Your comms board, which has been showing the buoy's patient trickle "
                + "of data, shows a voice in real time.")
            .choice("Continue", "u1");
        if (HbStory.truthPath()) {
            d.node("u1").person(HbStory.getVey())
                .vey("...can hear you. I can actually hear you. Lusk says we get about a minute of ours every time you open "
                    + "this, and then it's weeks again for you.")
                .vey("I've had twelve minutes to think about what you told me. I've told my officers. I haven't told the "
                    + "passengers. I don't know how.")
                .choice("\"You don't have to tell them yet.\"", "u_pay")
                .choice("\"They'll want the truth. You did.\"", "u_pay");
        } else if (HbStory.lied()) {
            d.node("u1").person(HbStory.getVey())
                .vey("Gate control! A live line at last. Your tuning crew has done something; the board's calmer. What's the "
                    + "hold estimate?")
                .say("Somewhere behind the captain, Lusk says nothing at all.")
                .choice("\"Not long now, Captain.\"", "u_pay")
                .choice("\"Stand by, Captain. You're in good hands.\"", "u_pay");
        } else {
            d.node("u1").person(HbStory.getVey())
                .vey("Who is this? Lusk says you're the one who sent nothing, then sent him looking for a station that's been "
                    + "dead for... he won't tell me how long. He also says that if I push the engines again I'll kill "
                    + "everyone aboard, and I believe him, because he's never been this rude to me before.")
                .vey("So. I'm listening. Where is gate control?")
                .choice("\"Hold position, Captain, and don't touch the engines. Lusk will explain.\"", "u_pay");
        }
        d.node("u_pay")
            .say("Before the window closes, the purser comes on the line. The strongroom holds Domain bearer scrip, and the "
                + "captain has authorised payment for the tender work. Domain scrip still clears at any port; collectors "
                + "pay well for it.")
            .afterLines(() -> {
                if (!HbStory.flag("$hb_paidTuner")) {
                    HbStory.setFlag("$hb_paidTuner");
                    HbStory.pay(d, HbStory.PAY_TUNER);
                }
            })
            .choice("Continue", "u_letter");
        MarketAPI m = HbStory.letterMarket();
        String world = m != null ? m.getName() : "the port";
        if (HbStory.lied()) {
            // 11 Dec, author: on the lie route the crew doesn't know, so no letter; Lusk's private errand instead
            d.node("u_letter").person(HbStory.getLusk())
                .say("As the window closes, a second, narrower channel opens underneath it: Lusk's private tightbeam, the "
                    + "same one he used before.")
                .lusk("He can't hear this. Nobody can. I keep doing the arithmetic. Fourteen hundred people don't go missing "
                    + "without somebody noticing. There must have been a search. A notice. A line in a registry.")
                .lusk("We sailed from " + world + ". If anyone ever looked for us, or remembered us, that's where it would be. "
                    + "Would you find out? And tell me on this line, not the open one.")
                .choice("\"I'll look.\"", "u_lend")
                .choice("\"I'll see what's left.\"", "u_lend");
            d.node("u_lend")
                .say("Lusk closes the tightbeam before anyone on his side notices it was open.")
                .onEnter(() -> {
                    if (HbStory.getStage() == HbStory.S_TUNE) {
                        HbStory.setFlag(HbStory.K_MEMORIAL);
                        HbStory.letterMarket();
                        HbStory.setStage(HbStory.S_LETTER);
                        HbLetterBarEvent.arm();
                    }
                });
            return d;
        }
        d.node("u_letter").person(HbStory.getWenna())
            .say("As the window closes, one more voice asks for a moment: an old woman, polite and unhurried.")
            .wenna("I'm sorry to take up your minute. My name is Wenna Daley. I boarded at " + world + " this morning. My son "
                + "Aldo stayed behind; he has a job at the port and a girl he won't tell me about.")
            .wenna("On the dock I cut a Domain ten-credit piece in half and gave him one half. I told him I'd send mine back "
                + "with word the minute I landed, and then he'd come and join me. Silly. He's twenty-six.")
            .wenna("Mr Lusk says it has been... longer than a morning, out there. I've recorded something for Aldo anyway, and "
                + "I've read out the numbers on my half, so whoever hears it will know it's me. If he's still... if there's "
                + "anyone. Would you take it?")
            .choice("\"I'll find them.\"", "u_end")
            .choice("\"I'll try.\"", "u_end");
        d.node("u_end")
            .say("The recording arrives on your datapad: three minutes long, addressed to a man who has been dead for nearly two "
                + "centuries. You don't play it. It isn't yours.")
            .onEnter(() -> {
                if (HbStory.getStage() == HbStory.S_TUNE) {
                    HbStory.letterMarket();
                    HbStory.setStage(HbStory.S_LETTER);
                    HbLetterBarEvent.arm();
                }
            });
        return d;
    }

    // ---------------------------------------------------------------- stages 5-6: the open channel

    private static final String[][] VIGNETTES = {
        {"The purser", "The soup has been out for nineteen minutes. The captain says it's up to you whether I hold the dinner "
            + "service. Lusk says it has been getting cold for two hundred years and can manage a little longer. I don't "
            + "know what he means by that and I'd rather not ask."},
        // (lie route: see PURSER_LIE; Lusk keeps the secret there, 11 Dec)
        {"Navigator Ibbet", "The stars outside the viewports haven't moved since we entered the throat. I've checked the "
            + "instruments four times. I'd like to know, from someone outside, whether I'm losing my mind."},
        {"A young man", "Sorry. We're on our honeymoon. There's a ferry at the far end that's meant to take us out to the "
            + "Ring Worlds. Do you know if it'll wait?"},
        {"A girl, about eight", "Is this the gate lady? It's a man. Hello. What colour are the stars on your side?"},
        {"An old man", "How long is the hold, do you know? My heart pills are in my luggage, and my luggage is in the hold, "
            + "and my daughter is going to be cross with me."},
    };

    private static final String[] PURSER_LIE = {"The purser", "The soup has been out for nineteen minutes. The captain "
        + "says it's up to you whether I hold the dinner service. Mr Lusk says it can manage a little longer. He hasn't "
        + "said much else since the hold started, which isn't like him."};

        private static int vignettesSeen() { return HbStory.mem().getInt(HbStory.K_VIGNETTES); }

    /** One short vignette per visit (once a day), while the live channel is open and nothing else is waiting. */
    private static boolean vignetteDue() {
        if (vignettesSeen() >= VIGNETTES.length) return false;
        if (!HbStory.mem().contains(HbStory.K_LAST_VIGNETTE_VISIT)) return true;
        return Global.getSector().getClock().getElapsedDaysSince(HbStory.mem().getLong(HbStory.K_LAST_VIGNETTE_VISIT)) >= 1f;
    }

    private static void addVignette(HbDialogue d, String id, String after) {
        int i = vignettesSeen();
        if (i >= VIGNETTES.length) return;
        String[] v = VIGNETTES[i];
        if (i == 0 && HbStory.lied()) v = PURSER_LIE;
        HbDialogue.Node n = d.node(id).passenger(v[0], v[1]).onEnter(() -> {
            HbStory.mem().set(HbStory.K_VIGNETTES, i + 1);
            HbStory.stamp(HbStory.K_LAST_VIGNETTE_VISIT);
        });
        boolean liar = HbStory.lied();
        switch (i) {
            case 0:
                n.choice("\"Serve dinner. Let them eat.\"", id + "_r").choice("\"Hold it a little longer.\"", id + "_r");
                d.node(id + "_r").say("Somewhere in the Halcyon, a dinner service either goes on or doesn't. Either way, "
                    + "nobody will taste the difference for a long time.").choice("Continue", after);
                break;
            case 1:
                if (liar) n.choice("\"Your instruments are fine. It's the hold.\"", id + "_r");
                else n.choice("\"You're not losing your mind. They've had two hundred years to move.\"", id + "_r");
                n.choice("\"Ask Lusk.\"", id + "_r");
                d.node(id + "_r").say("There is a long pause on the line, and then the navigator thanks you, very politely, "
                    + "the way people do when they have just been told something they already knew.").choice("Continue", after);
                break;
            case 2:
                n.choice("\"I don't know.\"", id + "_r").choice("\"Someone will be waiting for you.\"", id + "_r");
                d.node(id + "_r").say("He thanks you and goes back to someone who laughs at whatever he tells her. You can "
                    + "hear her ask if the ferry will wait.").choice("Continue", after);
                break;
            case 3:
                n.choice("\"The same colour. Just further apart.\"", id + "_r").choice("\"White, mostly. Some red ones.\"", id + "_r");
                d.node(id + "_r").say("She considers this with enormous seriousness, says \"Okay,\" and hands the comm back "
                    + "to an adult who apologises for her.").choice("Continue", after);
                break;
            default:
                n.choice("\"We'll have you out before you need them.\"", id + "_r").choice("\"Ask the purser to bring them up.\"", id + "_r");
                d.node(id + "_r").say("He says he'll tell his daughter you said so. She's meeting him at the far end.")
                    .choice("Continue", after);
        }
    }

    static HbDialogue channelScene() {
        HbDialogue d = new HbDialogue("c0", "Close the channel");
        int stage = HbStory.getStage();
        HbDialogue.Node c0 = d.node("c0").illustration("dead_gate")
            .say("The channel opens. On the Halcyon's side, the last time you spoke was about a minute ago.");
        if (stage == HbStory.S_LETTER && HbStory.luskErrand()) {
            if (HbStory.flag(HbStory.K_LETTER_FOUND)) {
                c0.choice("Send Lusk the recording of the wall, on his private line", "lm0");
            } else {
                MarketAPI m = HbStory.letterMarket();
                c0.say("If anyone ever looked for the Halcyon, Lusk thinks it would be on " + (m != null ? m.getName() : "the world "
                    + "they sailed from") + ".");
                c0.choice("Tell Lusk, on his private line, that you found nothing", "lmn0");
            }
        } else if (stage == HbStory.S_LETTER) {
            if (HbStory.flag(HbStory.K_LETTER_FOUND)) {
                c0.choice("Give Wenna Daley her family's reply", "lt0");
            } else {
                MarketAPI m = HbStory.letterMarket();
                c0.say("Wenna Daley's family, if there is any, would be on " + (m != null ? m.getName() : "her old world") + ".");
                c0.choice("Tell Wenna you couldn't find them", "ln0");
            }
        }
        if (vignetteDue()) c0.choice("Listen to whoever is on the line", "v");
        c0.choice("Close the channel", null).quiet();
        addVignette(d, "v", "c_after");
        d.node("c_after").say("The minute runs out, and the line goes back to a slow trickle of carrier tone.");

        // Lusk's errand (lie route), delivered
        d.node("lm0").person(HbStory.getLusk())
            .say("You send it down the tightbeam while the captain is busy on the open channel: the wall, the plate, all "
                + "fourteen hundred names, and the flowers.")
            .lusk("...They put up a wall.")
            .lusk("I'm on there, aren't I. Somewhere in the middle. Lusk, T. Transit engineer. Travelling as a passenger, "
                + "which is the one time I didn't have to work.")
            .choice("\"Someone still brings flowers.\"", "lm1");
        d.node("lm1").person(HbStory.getLusk())
            .lusk("Two hundred years, and someone still comes down to the berths.")
            .lusk("I'm keeping this. I don't know when I'll be able to show him. Maybe never. But I'm keeping it.")
            .say("A fee arrives from Lusk's own Gate Authority allowance, routed so the purser won't see it.")
            .afterLines(() -> {
                HbStory.setStr(HbStory.K_LETTER, "memorial");
                HbStory.pay(d, HbStory.PAY_LETTER);
                if (HbStory.getStage() == HbStory.S_LETTER) HbStory.setStage(HbStory.S_RHEE);
            });
        // Lusk's errand (lie route), nothing found
        d.node("lmn0").person(HbStory.getLusk())
            .lusk("Nothing. ...Well. That's an answer too. Not the one I wanted.")
            .lusk("Thank you for going. I'll pay you for the trip, at least.")
            .say("A fee arrives from Lusk's own Gate Authority allowance, routed so the purser won't see it.")
            .afterLines(() -> {
                HbStory.setStr(HbStory.K_LETTER, "none");
                HbStory.pay(d, HbStory.PAY_LETTER);
                if (HbStory.getStage() == HbStory.S_LETTER) HbStory.setStage(HbStory.S_RHEE);
            });

        // the letter, delivered
        d.node("lt0").person(HbStory.getWenna())
            .say("In the live minute, you play the reply for her: Pell Daley's voice, four tries' worth.")
            .say("He tells her about the coin first. For two hundred years the eldest Daley has worn Aldo's half on a chain, "
                + "and been told the same thing: Wenna said she'd send word. He tells her about the chair nobody sits in at "
                + "the solstice table. And he tells her that in his family, \"when Wenna writes\" means never.")
            .say("You don't hear all of it. You don't need to.")
            .wenna("\"When Wenna writes.\" They made me into a saying.")
            .say("She laughs, and then she doesn't.")
            .wenna("Aldo waited, then. He waited, and he told his children to wait, and they told theirs.")
            .wenna("Well. I wrote. Thank you for going. Thank you for finding them.")
            .choice("Continue", "lt1");
        d.node("lt1")
            .say("The purser adds a fee from the strongroom before the line closes, on the captain's orders.")
            .afterLines(() -> {
                HbStory.setStr(HbStory.K_LETTER, "found");
                HbStory.pay(d, HbStory.PAY_LETTER);
                if (HbStory.getStage() == HbStory.S_LETTER) HbStory.setStage(HbStory.S_RHEE);
            });
        // the letter, undelivered
        d.node("ln0").person(HbStory.getWenna())
            .wenna("No one? ...No. It was a long shot. It's been a long time out there, hasn't it. Longer than anyone will "
                + "say to me.")
            .wenna("Thank you for trying. Truly.")
            .choice("Continue", "ln1");
        d.node("ln1")
            .say("The purser pays a fee from the strongroom for your trouble before the line closes, on the captain's orders.")
            .afterLines(() -> {
                HbStory.setStr(HbStory.K_LETTER, "none");
                HbStory.pay(d, HbStory.PAY_LETTER);
                if (HbStory.getStage() == HbStory.S_LETTER) HbStory.setStage(HbStory.S_RHEE);
            });
        return d;
    }

    static HbDialogue pathWaitScene() {
        HbDialogue d = new HbDialogue("p0", "Close the channel");
        d.node("p0").illustration("dead_gate")
            .lusk("Not now. Please. Get them away from the gate. If they reach it while it's tuned, everything in the throat "
                + "shears.");
        return d;
    }

    // ---------------------------------------------------------------- stage 7: the truth

    static HbDialogue truthScene() {
        HbDialogue d = new HbDialogue("tr0", "Close the channel");
        d.onEnd(() -> {
            if (HbStory.getStage() == HbStory.S_TRUTH && HbStory.flag("$hb_truthHeard")) HbStory.setStage(HbStory.S_PATH);
        });
        if (HbStory.truthPath()) {
            d.node("tr0").person(HbStory.getVey())
                .vey("You're back. Lusk has been doing arithmetic about how long you were gone, and I've asked him to stop.")
                .vey("I told the passengers in the end. Some of them cried. One of them asked for a refund. I gave it to him.")
                .vey("Tell me what's out there now. Honestly. You've been honest with us since the first word.")
                .choice("Tell him about the Sector as it is", "tr1");
            d.node("tr1")
                .say("You tell him. The Hegemony and the Church and the Path. The pirates. The companies that own whole "
                    + "systems. The gates that don't work. The worlds that went quiet and never came back.")
                .vey("It sounds like the frontier did when I was a cadet. Only it's everywhere now.")
                .vey("Do you know what you are to us? Since the hold started, everything we've heard from outside this hull "
                    + "has been you. When the channel opens, the passengers crowd the corridor outside the comm room to "
                    + "listen. Half of them think you're the Gate Authority. The other half have a betting pool on what you "
                    + "look like.")
                .vey("Whatever we do next, I want you there for it.")
                .choice("Continue", "tr_end");
        } else if (HbStory.lied()) {
            d.node("tr0").person(HbStory.getVey())
                .vey("Gate control.")
                .say("A long pause, even in real time.")
                .vey("My navigator says the stars outside haven't moved in nineteen minutes. Lusk won't look at me. The purser "
                    + "has stopped asking about dinner. I've been a captain for twenty-two years, and I know what a crew "
                    + "sounds like when it's keeping something from me.")
                .vey("What aren't you telling me?")
                .choice("Tell him the truth", "tr_confess")
                .choice("\"Routine hold, Captain. Nothing more.\"", "tr_keep");
            d.node("tr_confess")
                .say("\"There is no gate control, Captain. The gates went dark when you entered. It's been two hundred years.\"")
                .say("The line is quiet for long enough that you check it's still open.")
                .vey("Two hundred years. You let me give a dinner service. You let me tell fourteen hundred people it was a "
                    + "routine hold.")
                .vey("...Lusk knew. Didn't you, Lusk. Of course you did.")
                .vey("I'll still need you. I don't have to like it.")
                .choice("Continue", "tr_end");
            d.node("tr_keep")
                .onEnter(() -> HbStory.setFlag(HbStory.K_LIE_KEPT))
                .say("You hold the line. On his side the answer takes less than a second. On yours, the silence before he "
                    + "speaks feels a great deal longer.")
                .vey("Routine hold. Understood, gate control.")
                .say("He doesn't believe you. He just doesn't have anything else to believe.")
                .say("On the private band, a moment later:")
                .lusk("He'll find out the moment we come out. You know that.")
                .choice("Continue", "tr_end");
        } else {
            d.node("tr0").person(HbStory.getVey())
                .vey("Lusk told me.")
                .vey("He sat me down in my own day cabin in the middle of a transit hold and told me. Two hundred years. No "
                    + "Domain. No gate control. He said you went quiet at the start because there was no good thing to say, "
                    + "and he said he understood.")
                .vey("I don't. Not yet. But you went and fetched a tuner out of a dead station for people you'd never met, and "
                    + "that will have to be enough for now.")
                .choice("\"I'm sorry I didn't answer.\"", "tr_end")
                .choice("\"What do you need from me?\"", "tr_end");
        }
        d.node("tr_end")
            .onEnter(() -> HbStory.setFlag("$hb_truthHeard"))
            .say("Your sensor officer cuts in: contacts dropping out of the dark at the edge of the system. Luddic Path "
                + "transponders, broadcasting on every band at once.")
            .colored("\"LUDD SHUT THE DOORS. LET THE DEAD STAY DEAD.\"", HbStory.PATH_COLOR)
            .lusk("If they hit the gate while it's tuned, everything in the throat shears. Everything. Please.");
        return d;
    }

    // ---------------------------------------------------------------- stage 6 and after the Path: Auditor Rhee

    static HbDialogue talkerScene(CampaignFleetAPI f, String scene) {
        if ("rhee".equals(scene)) return rheeScene(f);
        if ("rheeReturn".equals(scene)) return rheeReturnScene(f);
        HbDialogue d = new HbDialogue("q0", "Cut the comm link");
        d.node("q0").fleetInfo(f).say("The squadron doesn't answer. Its business, whatever it is, isn't with you right now.");
        return d;
    }

    static HbDialogue rheeScene(CampaignFleetAPI f) {
        HbDialogue d = new HbDialogue("rh0", "Cut the comm link");
        Set<String> asked = new HashSet<String>();
        d.onEnd(() -> {
            HbFleets.clearTalker();
            HbFleets.sendAway(f);
            if (HbStory.getStage() == HbStory.S_RHEE && HbStory.str(HbStory.K_RHEE).length() > 0) HbStory.setStage(HbStory.S_TRUTH);
        });
        d.node("rh0").fleetInfo(f)
            .colored("You're being hailed by a small Hegemony squadron that, judging by its drive plumes, has been following "
                + "your wake for some time.", Misc.getHighlightColor())
            .choice("Open the comm link", "rh0b");
        d.node("rh0b").person(HbStory.getRhee())
            .rhee("Captain. Casimir Rhee, Auditor, Office of Domain Continuity. You won't have heard of us. Most of the "
                + "Hegemony hasn't.")
            .rhee("Some weeks ago, a gate out on the fringe flared on every sensor net in the Sector. We know which gate. We "
                + "think we know what's in it.")
            ;
        if (HbStory.truthPath()) {
            d.node("rh0b").rhee("We heard sooner than you'd think. Somebody on that ship told the passengers the truth, and "
                + "the panic has been leaking out on the old Authority band for weeks.");
        }
        d.node("rh0b")
            .choice("\"What do you want?\"", "rh1")
            .choice("\"I don't know what you're talking about.\"", "rh0c");
        d.node("rh0c")
            .rhee("Of course. Let me tell you what I think you don't know, and you can stop me when I'm wrong.")
            .choice("Continue", "rh1");
        d.node("rh1")
            .rhee("The Hegemony is the Domain's legal successor. That isn't a slogan; it's the basis of every treaty we have "
                + "ever signed. Fourteen hundred Domain citizens with Domain papers, and a Domain captain carrying live "
                + "command keys, are not refugees. They are citizens. Ours.")
            .rhee("I can offer them what nobody else in this Sector can: recognition. Housing. Medical care. Their names in "
                + "a registry that still means something. And the captain's keys in the hands of people who know what "
                + "they are.")
            .choice("\"And what do they become? Exhibits?\"", "rh2a").visibleIf(() -> !asked.contains("a"))
            .choice("\"What are the keys for?\"", "rh2b").visibleIf(() -> !asked.contains("b"))
            .choice("\"They're yours. When they come out, I'll hand them over.\"", "rh_side")
            .choice("\"No. They decide for themselves.\"", "rh_refuse");
        d.node("rh2a")
            .onEnter(() -> asked.add("a"))
            .rhee("Some of them will be. I won't lie to you. There will be ceremonies, and speeches about continuity, and "
                + "some of the speeches will be mine.")
            .rhee("But the alternative is fourteen hundred people with Domain papers loose in a Sector where papers like that "
                + "can get you killed, or bought. I would rather they were exhibits than cargo.")
            .choice("\"What are the keys for?\"", "rh2b").visibleIf(() -> !asked.contains("b"))
            .choice("\"They're yours. When they come out, I'll hand them over.\"", "rh_side")
            .choice("\"No. They decide for themselves.\"", "rh_refuse");
        d.node("rh2b")
            .onEnter(() -> asked.add("b"))
            .rhee("Nobody knows. That's the honest answer. Domain command keys still validate on some Domain systems. Some "
                + "people in my office think they might validate on a gate.")
            .rhee("I think that's a fairy story. I also think it's not a fairy story I want in anybody else's hands.")
            .choice("\"And what do they become? Exhibits?\"", "rh2a").visibleIf(() -> !asked.contains("a"))
            .choice("\"They're yours. When they come out, I'll hand them over.\"", "rh_side")
            .choice("\"No. They decide for themselves.\"", "rh_refuse");
        d.node("rh_side")
            .onEnter(() -> HbStory.setStr(HbStory.K_RHEE, "sided"))
            .rhee("Thank you. I'll be close by when it matters. I'll try to make it matter well.");
        d.node("rh_refuse")
            .onEnter(() -> HbStory.setStr(HbStory.K_RHEE, "refused"))
            .rhee("I thought you might say that. I'd have thought less of you if you hadn't.")
            .rhee("I'm not going to fire on Domain citizens to save them, Captain. But I am not the only one who saw that "
                + "flare, and some of the others don't care about papers at all.");
        return d;
    }

    static HbDialogue rheeReturnScene(CampaignFleetAPI f) {
        HbDialogue d = new HbDialogue("rr0", "Cut the comm link");
        d.onEnd(() -> {
            HbFleets.clearTalker();
            HbFleets.sendAway(f);
            HbStory.setFlag(HbStory.K_RHEE_RETURNED);
            if (HbStory.getStage() == HbStory.S_PATH) HbStory.setStage(HbStory.S_FINALE);
        });
        d.node("rr0").fleetInfo(f)
            .colored("Auditor Rhee's squadron drops in at the edge of the system, a good deal larger than last time. Its "
                + "weapons are cold.", Misc.getHighlightColor())
            .choice("Open the comm link", "rr1");
        d.node("rr1").person(HbStory.getRhee())
            .rhee("That was well done. I'm sorry I wasn't here for it. I wasn't sure, until I saw them, whose side I'd have "
                + "come in on.")
            .rhee("I'm going to ask you one more time, because it is my job to ask. Let the Hegemony take them when they come out.")
            .choice("\"No.\"", "rr_no")
            .choice("\"...All right. Take them.\"", "rr_yes");
        d.node("rr_no")
            .rhee("Then I'll go home and write a report nobody will read. Good luck, Captain. Look after them.");
        d.node("rr_yes")
            .onEnter(() -> HbStory.setStr(HbStory.K_RHEE, "sided"))
            .rhee("Thank you. I'll wait at the edge of the system, where you can see me.");
        return d;
    }

    // ---------------------------------------------------------------- stage 8: the Path's case (author's branch, 8 Dec)

    private static final String[] PATH_Q = {"why", "people", "use", "voice", "feel"};

    /**
     * Hold-fast Ferrier hails the player on first contact and makes the Path's case: someone at the end of the Domain chose to
     * hold these ships, not finish their jumps; the people in the throat have been dead in every record for two hundred
     * years; the captain's live command keys would restart the Domain's wars; and closing the throat is a breath that
     * doesn't finish, nothing they will feel. The player can fight (the battle starts at once), cut the link (the fleet
     * keeps coming; a later comm link asks "Have you decided?"), or stand aside: the Closed ending.
     */
    static HbDialogue pathScene(CampaignFleetAPI f) {
        HbDialogue d = new HbDialogue("pa0", "Cut the comm link");
        boolean live = HbStory.getStage() == HbStory.S_PATH && !HbStory.flag(HbStory.K_PATH_PAID);
        if (!live) {
            d.node("pa0").fleetInfo(f)
                .colored("\"LUDD SHUT THE DOORS. LET THE DEAD STAY DEAD.\" The broadcast loops on every band. Nobody answers you.",
                    HbStory.PATH_COLOR);
            return d;
        }
        Set<String> asked = new HashSet<String>();
        boolean again = HbStory.flag(HbStory.G_PATH_HEARD);
        d.node("pa0").fleetInfo(f).onEnter(() -> HbStory.setFlag(HbStory.G_PATH_HEARD));
        if (!again) {
            d.node("pa0")
                .colored("The Path fleet hails you before it fires. That isn't what Path fleets do.", Misc.getHighlightColor())
                .choice("Open the comm link", "pa1");
            d.node("pa1").person(HbStory.getFerrier())
                .ferrier("Captain. I am Hold-fast Ferrier. I will say this once, because you have been kind to the dead, and kindness "
                    + "deserves an answer before it gets a sermon.")
                .ferrier("We have come to seal that gate. You have come to stop us. Before either of us does anything that "
                    + "can't be undone, ask me why.");
            addPathChoices(d, "pa1", asked);
        } else {
            d.node("pa0").person(HbStory.getFerrier())
                .ferrier("Have you decided, captain?");
            addPathChoices(d, "pa0", asked);
        }

        d.node("pq_why").onEnter(() -> asked.add("why"))
            .ferrier("Because someone already chose to. At the very end, when every gate in the Sector went dark at once, someone "
                + "held the ships in transit instead of finishing their jumps, and instead of killing them. Held, not "
                + "finished. They knew what was on the other side, captain. We don't. Neither do you. Neither does that "
                + "engineer, and he is the one who knows most.")
            .ferrier("Whoever gave that order was the last person in the Domain with the authority to give it. You want to "
                + "overrule them on the word of a buoy.");
        addPathChoices(d, "pq_why", asked);

        d.node("pq_people").onEnter(() -> asked.add("people"))
            .ferrier("There were. Every one of them has a death date in some registry, two hundred years old. Their children "
                + "grew up and died. Their grandchildren did.")
            .ferrier("You are not saving them from death, captain. You are digging them out of their graves into a Sector that "
                + "will use them.");
        addPathChoices(d, "pq_people", asked);

        d.node("pq_use").onEnter(() -> asked.add("use"))
            .ferrier("Their captain carries live Domain command keys. Ask the Hegemony's auditor what he wants with those. Ask "
                + "what the Hegemony will do with fourteen hundred real Domain citizens and a set of keys that might wake a "
                + "gate. Then ask Tri-Tachyon. Then ask the pirates.")
            .ferrier("You will start the Domain's wars over again, and you will start them over a dinner service.");
        addPathChoices(d, "pq_use", asked);

        // 8 Dec, author's idea: someone should say we can't be sure the Halcyon is what it says it is. Never answered
        // anywhere in the story: don't add a scene that confirms or denies it.
        d.node("pq_voice").onEnter(() -> asked.add("voice"))
            .ferrier("Have you? You have talked to a voice that comes out of a dead gate. You have never seen a face. You have "
                + "never seen the ship. Every single thing you know about what is in there, it told you itself.")
            .ferrier("If something were waiting on the far side of that gate and wanted to be let through, captain, it would "
                + "not sound like a monster. It would sound like a liner full of frightened people asking to come home.")
            .ferrier("I don't say they are lying. I say you can't know, and neither can I. The difference between us is "
                + "that only one of us is willing to open the door without knowing.");
        addPathChoices(d, "pq_voice", asked);

        // 8 Dec, author's idea: if the letter reached the Daleys, the player can hold it up as proof. Ferrier is shaken,
        // then comes back to the gate. It proves Wenna; it doesn't settle the doubt for good.
        d.node("pq_coin").onEnter(() -> asked.add("coin"))
            .say("You tell him about Wenna Daley. A letter to a son two hundred years dead, a dockhand who laughed at the name, "
                + "and half a Domain ten-credit piece on a chain, with numbers that ran on from hers without a gap.")
            .say("The channel stays quiet long enough that you check it's still open. When Ferrier speaks again, he speaks "
                + "slower.")
            .ferrier("...A family kept a coin for two hundred years, waiting on a letter.")
            .ferrier("Then she is who she says she is, and I'm glad for that family. I mean it.")
            .say("Another pause. You can almost hear him take hold of himself again.")
            .ferrier("A coin proves a woman, captain. It doesn't prove the door. Someone still held that ship at the end of the "
                + "world, and still never told anyone why. Nothing you've said changes what I came here to do.");
        addPathChoices(d, "pq_coin", asked);

        d.node("pq_feel").onEnter(() -> asked.add("feel"))
            .ferrier("Nothing they will feel. A breath that doesn't finish. That is all it has ever been for them.")
            .ferrier("We are not killing anyone, captain. We are ending a funeral that someone interrupted.");
        addPathChoices(d, "pq_feel", asked);

        d.node("p_fight")
            .ferrier("Then may Ludd forgive one of us.")
            .say("The channel closes. Across the system, the Path ships come about to meet you.")
            .choice("Engage", null).run(() -> d.handToBattle(() -> {
                CampaignFleetAPI path = HbFleets.get(HbFleets.K_PATH_FLEET);
                return HbFleets.alive(path) ? path : null;
            }));

        addClosedEnding(d, f);
        return d;
    }

    private static void addPathChoices(HbDialogue d, String id, Set<String> asked) {
        d.node(id)
            .choice("\"Why close it?\"", "pq_why").visibleIf(() -> !asked.contains("why"))
            .choice("\"There are fourteen hundred people in there.\"", "pq_people").visibleIf(() -> !asked.contains("people"))
            .choice("\"Use them how?\"", "pq_use").visibleIf(() -> asked.contains("people") && !asked.contains("use"))
            .choice("\"They're people. I've talked to them.\"", "pq_voice").visibleIf(() -> asked.contains("people") && !asked.contains("voice"))
            .choice("\"I carried a letter out of that gate. Her family knew her.\"", "pq_coin")
                .visibleIf(() -> asked.contains("voice") && !asked.contains("coin") && "found".equals(HbStory.str(HbStory.K_LETTER)))
            .choice("\"What happens to them if you close it?\"", "pq_feel").visibleIf(() -> asked.size() >= 2 && !asked.contains("feel"))
            .choice("\"No. You'll have to go through me.\"", "p_fight")
            .choice("\"...Do it. I'll stand aside.\"", "cl0")
            .choice("Cut the comm link", null).quiet();
    }

    /** The Closed ending: the player stands aside and the Path closes the throat. */
    private static void addClosedEnding(HbDialogue d, CampaignFleetAPI f) {
        d.node("cl0").person(HbStory.getFerrier())
            .ferrier("Then stand aside, and watch, so that someone remembers it was done with open eyes.")
            .say("You pull your fleet back. The Path ships go to the gate. Their engineers go out onto the rim in suits, "
                + "carrying charges that look older than they are, and fix them to the sockets where your crew fitted the "
                + "tuner.")
            .onEnter(() -> HbFleets.pathLeaves(f))
            .choice("Continue", "cl1");
        HbDialogue.Node cl1 = d.node("cl1").person(HbStory.getLusk())
            .say("The Halcyon's channel opens on its own.")
            .lusk("What are they doing on the rim? Those are shaped charges on the tuner sockets. Whoever you are, you have "
                + "to...")
            .lusk("...You're letting them.");
        if (HbStory.lied() && HbStory.lieKept()) {
            cl1.vey("Gate control? Gate control, we're showing activity on the rim. Please advise. Gate control?");
        } else if (HbStory.lied()) {
            cl1.vey("You lied to me once and then you told me the truth. I'd like to think this is the lie.");
        } else if (HbStory.truthPath()) {
            cl1.vey("You've told us the truth from the first word. Tell me this isn't what it looks like.");
        } else {
            cl1.vey("You went quiet at the start, too. I thought it was because there was nothing good to say.");
        }
        if ("found".equals(HbStory.str(HbStory.K_LETTER))) {
            cl1.say("Somewhere behind him, an old woman is asking someone whether her letter got through.");
        }
        cl1.choice("Say nothing", "cl2").choice("\"I'm sorry.\"", "cl2");
        d.node("cl2").illustration("dead_gate")
            .say("The charges go off along the rim, one after another, a ripple of small white flashes. The light in the "
                + "throat swells for the last time. Fourteen seconds in. It doesn't come out.")
            .say("Your sensors record one long Domain transponder note, the same one you heard the first time you came "
                + "here. Then nothing.")
            .say("The gate is dark and ordinary. There is nothing in it at all.")
            .onEnter(HbStory::removeGlow)
            .choice("Continue", "cl3");
        d.node("cl3").person(HbStory.getFerrier())
            .ferrier("It is finished. They were dead for two hundred years. Now they are allowed to be.")
            .ferrier("You stood with open eyes, captain, and that is rarer than courage. Take the blessing of Ludd, and what "
                + "comes with it: the old pilgrim roads, every holy world we still keep from before the Collapse.")
            .afterLines(() -> {
                FactionAPI pathFaction = Global.getSector().getFaction(com.fs.starfarer.api.impl.campaign.ids.Factions.LUDDIC_PATH);
                if (pathFaction != null) {
                    pathFaction.adjustRelationship(com.fs.starfarer.api.impl.campaign.ids.Factions.PLAYER, HbStory.CLOSED_PATH_REP);
                    highlight(d, "The blessing of Ludd: relationship with the Luddic Path +" + Math.round(HbStory.CLOSED_PATH_REP * 100f));
                }
                List<MarketAPI> worlds = HbPilgrimIntel.bestow();
                if (!worlds.isEmpty()) {
                    StringBuilder sb = new StringBuilder();
                    for (MarketAPI m : worlds) {
                        if (sb.length() > 0) sb.append(", ");
                        sb.append(m.getName());
                    }
                    highlight(d, "The pilgrim roads: " + worlds.size() + (worlds.size() == 1 ? " Pilgrim World" : " Pilgrim Worlds")
                        + " fully surveyed (" + sb + "). See \"The Pilgrim Roads\" in your intel.");
                } else {
                    text(d).addParagraph("Ferrier's face shows something close to shame. \"The roads are lost, even to us. Take "
                        + "this instead. It was given to Ludd; let it be given to you.\"");
                    HbStory.pay(d, HbStory.PAY_CLOSED_NO_PILGRIMS);
                }
                if (HbStory.sidedWithRhee()) {
                    FactionAPI heg = Global.getSector().getFaction(com.fs.starfarer.api.impl.campaign.ids.Factions.HEGEMONY);
                    if (heg != null) {
                        heg.adjustRelationship(com.fs.starfarer.api.impl.campaign.ids.Factions.PLAYER, HbStory.CLOSED_HEGEMONY_REP);
                        text(d).addParagraph("A one-line message arrives from Auditor Rhee: \"I hope it was worth it.\"");
                        highlight(d, "Relationship with the Hegemony " + Math.round(HbStory.CLOSED_HEGEMONY_REP * 100f));
                    }
                }
                HbStory.finish(HbStory.END_CLOSED);
            });
    }

    // ---------------------------------------------------------------- stage 9: the finale

    static HbDialogue finaleScene() {
        HbDialogue d = new HbDialogue("fi0", "Close the channel");
        d.node("fi0").person(HbStory.getVey())
            .vey("Lusk says the tuner's holding steady and the next decision is ours. He's wrong. It's yours too. You've "
                + "earned that.")
            .vey("He's laid it out for me. Three ways, he says.")
            .choice("Continue", "fi1");
        d.node("fi1").person(HbStory.getLusk())
            .lusk("One: I bleed the jump into your side and we come out. Here. Into all of it.")
            .lusk("Two: I open the throat the rest of the way and we finish the jump, to wherever the far end is now. Nobody "
                + "knows what's there. Nobody.")
            .lusk("Three: I turn the tuner down and we go back to the hold. Four minutes, for as long as the gate stands. We'd "
                + "never feel the years.")
            .say(() -> HbStory.sidedWithRhee() ? "On another band, Auditor Rhee's squadron waits at the edge of the system, "
                + "exactly where he said it would be." : "")
            .choice("\"Come out. Come through to us.\"", "a0")
            .choice("\"Finish the jump.\"", "o0")
            .choice("\"Turn it down. Let them rest.\"", "h0")
            .choice("\"The Hegemony will take you in.\"", "k0").visibleIf(HbStory::sidedWithRhee);

        // ---- Arrival
        d.node("a0").illustration("active_gate")
            .say("Lusk bleeds the jump out a breath at a time. It takes most of a day. The light in the throat brightens, and "
                + "brightens, and then something long and white and absurdly elegant slides out of the gate with its "
                + "running lights still set for a Domain dinner service.")
            .say("The Halcyon Approach, Domain liner, fourteen hundred and six souls aboard, completes her transit some two "
                + "hundred years late.")
            .onEnter(HbStory::removeGlow)
            .choice("Continue", "a1");
        if (!HbStory.lied()) {
            d.node("a1").person(HbStory.getVey())
                .vey("We're out. We're actually out. Everyone aboard is pressed against a viewport.")
                .vey("Captain, I have fourteen hundred people and no idea how to live in your Sector. You do. So I'm asking: "
                    + "how should we live?")
                .choice("\"Build it with me. My worlds, my protection.\"", "a_player")
                .choice("\"Join one of the powers that's already here.\"", "a_fac").visibleIf(() -> !HbColony.joinableFactions().isEmpty());
            d.node("a_player")
                .vey("Then we'll build. Lusk has volunteered to run things until you find somebody better. He has never run "
                    + "anything in his life. Find us a world, Captain, and we'll make it a home.")
                .onEnter(() -> settlePending("player"));
            HbDialogue.Node fac = d.node("a_fac")
                .vey("Who, then? You know them. We don't.");
            List<FactionAPI> list = HbColony.joinableFactions();
            int shown = 0;
            for (FactionAPI f : list) {
                if (shown++ >= 7) break;
                String id = f.getId();
                fac.choice("\"" + Misc.ucFirst(f.getDisplayNameWithArticle()) + ".\"", "a_fac_ok")
                    .run(() -> settlePending(id));
            }
            fac.choice("\"On second thought: build it with me.\"", "a_player");
            d.node("a_fac_ok")
                .vey(() -> "Then that's who we'll be. Find us a world, and " + HbColony.factionName(HbStory.str(HbStory.K_SETTLE_FOR))
                    + " can send the papers.");
        } else {
            d.node("a1").person(HbStory.getVey())
                .vey("We're out. I'm grateful. I want you to know that.")
                .vey(HbStory.lieKept()
                    ? "And I know now. Everyone aboard knows; you can't hide two hundred years from fourteen hundred "
                        + "viewports. I'm not going to ask you how we should live, because the last time I asked you "
                        + "anything, you told me it was a routine hold."
                    : "I'm not going to ask you how we should live, because the first time I asked you anything, you told me "
                        + "it was a routine hold.")
                .vey("We'll find our own world. Lusk will choose it; he's better with charts than with people. The purser has "
                    + "something for you. For the work. Not for you.")
                .afterLines(() -> HbStory.pay(d, HbStory.PAY_LIE_ARRIVAL))
                .choice("Continue", "a_own");
            d.node("a_own").person(HbStory.getLusk())
                .lusk("For what it's worth: I'd have done the same, and I'd have been wrong too.")
                .afterLines(() -> {
                    MarketAPI m = HbColony.foundTheirOwn();
                    if (m != null) {
                        String was = m.getMemoryWithoutUpdate().getString("$hb_originalName");
                        highlight(d, "The Halcyon's people settle on " + (was != null ? was : m.getName()) + ", in the "
                            + m.getStarSystem().getBaseName() + " system, as an independent colony. They name it "
                            + HbColony.COLONY_NAME + ", after the ship.");
                    } else {
                        highlight(d, "The Halcyon leaves, and you never learn where her people settled.");
                    }
                    HbStory.finish(HbStory.END_ARRIVAL);
                });
        }

        // ---- Onward
        d.node("o0").illustration("dead_gate")
            .say("Lusk opens the throat the rest of the way. The light in the gate doesn't brighten, and it doesn't fade. It "
                + "goes, the way a breath goes when it's finally let out.")
            .vey("Wherever the far end is now, we'll be there in a few seconds. We'll find out what's there. You won't. I'm "
                + "sorry about that.")
            .vey("The purser is sending the strongroom across before we go. We won't need Sector money where we're going.")
            .afterLines(() -> HbStory.pay(d, HbStory.PAY_ONWARD))
            .choice("Continue", "o1");
        d.node("o1")
            .say("The Halcyon Approach finishes her jump. The gate is dark and ordinary again, and your sensors cannot find "
                + "anything in it at all.")
            .onEnter(() -> { HbStory.removeGlow(); HbStory.finish(HbStory.END_ONWARD); });

        // ---- Held
        HbDialogue.Node h0 = d.node("h0").person(HbStory.getVey());
        if (HbStory.lieKept()) {
            h0.vey("Gate control, the board shows the hold settling back. That's... good? Lusk says it's good.")
                .vey("Thank you, gate control. We'll stand by.")
                .say("On the private band:")
                .lusk("He never has to know. I'll make sure of it. Thank you.");
        } else if (HbStory.lied()) {
            h0.vey("Four minutes, as long as the gate stands. You lied to me once and then you didn't. I'll take the second "
                + "one with me.")
                .vey("If someone ever finds whatever authority that hold was waiting for, maybe they'll come for us. If not, "
                    + "we'll never know that either.");
        } else {
            h0.vey("Four minutes, as long as the gate stands. Lusk swears we'll never feel the years.")
                .vey("Maybe someone will find whatever authority that hold was waiting for, and come for us. If they don't, "
                    + "we'll never know that either. Thank you for not leaving us in the dark while we decided.");
        }
        h0.choice("Continue", "h1");
        d.node("h1")
            .say("Lusk turns the tuner down. The light in the throat slows, and slows, and goes back to breathing: fourteen "
                + "seconds in, fourteen seconds out.")
            .say("Before the last live second closes, the purser pays out what the captain owes, and Lusk sends across "
                + "everything he carries from the Gate Authority, \"in case it's useful to someone with a future.\"")
            .afterLines(() -> {
                HbStory.pay(d, HbStory.PAY_HELD);
                CargoAPI notes = luskNotes();
                if (notes != null && !notes.isEmpty()) showLoot(d, notes);
                HbStory.finish(HbStory.END_HELD);
            });

        // ---- Custody
        d.node("k0").illustration("active_gate")
            .say("Auditor Rhee's squadron comes in close. Hegemony engineers take over the tuner. It takes them two days to "
                + "bring the Halcyon out, and they are careful, and they are polite, and they do not let the passengers near "
                + "the viewports.")
            .onEnter(HbStory::removeGlow)
            .choice("Continue", "k1");
        d.node("k1").person(HbStory.getVey())
            .vey(HbStory.lied() ? "You told me it was a routine hold. I suppose this is too."
                : "You promised us to someone before you asked us. I hope they're kinder to us than I would be.")
            .choice("Continue", "k2");
        d.node("k2").person(HbStory.getRhee())
            .rhee("They'll be cared for. You have my word, for whatever an auditor's word is worth.")
            .afterLines(() -> {
                HbStory.pay(d, HbStory.PAY_CUSTODY);
                highlight(d, "The Hegemony will remember this: relationship +" + HbStory.CUSTODY_REP_PER_MONTH
                    + " every month.");
                HbStory.finish(HbStory.END_CUSTODY);
            });
        return d;
    }

    /** Arrival (honest): the ship is out; the player now picks the world, at their own pace. */
    private static void settlePending(String forWho) {
        HbStory.setStr(HbStory.K_SETTLE_FOR, forWho);
        HbStory.mem().set(HbStory.G_SETTLE_PENDING, true);
        if (HbStory.getStage() == HbStory.S_FINALE) HbStory.setStage(HbStory.S_SETTLE);
    }

    // ---------------------------------------------------------------- after the endings

    static HbDialogue onwardEchoScene() {
        HbDialogue d = new HbDialogue("e0", "Leave");
        d.node("e0").illustration("dead_gate")
            .say("The relay buoy is still on the gate's rim, still listening. It holds one new entry.")
            .say("There is no voice, no carrier and no source. Just a timestamp, in the old Gate Authority format:")
            .colored("TRANSIT COMPLETE. 14:13.", HbStory.GLOW_COLOR)
            .say("Eleven minutes after the Halcyon Approach entered the gate. It doesn't say where.")
            .onEnter(() -> HbStory.setFlag(HbStory.K_ONWARD_HEARD));
        return d;
    }

    static HbDialogue heldWatchScene() {
        HbDialogue d = new HbDialogue("w0", "Leave");
        d.node("w0").illustration("dead_gate")
            .say("Fourteen seconds in. Fourteen seconds out.")
            .say("Somewhere in there, a dinner service is about to start.");
        return d;
    }

    // ---------------------------------------------------------------- Arrival: settling a world

    static HbDialogue settleScene(PlanetAPI planet) {
        String forWho = HbStory.str(HbStory.K_SETTLE_FOR);
        boolean mine = "player".equals(forWho) || forWho.length() == 0;
        HbDialogue d = new HbDialogue("s0", "Leave");
        d.node("s0").showPlanet(planet)
            // 10 Dec, author: no soil to kick on a gas giant
            .say(planet.isGasGiant() || (planet.getTypeId() != null && planet.getTypeId().contains("giant"))
                ? "You call the Halcyon Approach in to " + planet.getName() + ". Vey and Lusk take the first shuttle down "
                    + "into the cloud tops and spend an afternoon drifting through them, pointing out where the habitats "
                    + "could hang."
                : "You call the Halcyon Approach in to " + planet.getName() + ". Vey and Lusk come down on the first shuttle "
                    + "and walk the ground for an afternoon, kicking at the soil like farmers at an auction.")
            .say(mine ? "If they settle here, it will be your colony, starting at size " + HbStory.PLAYER_COLONY_SIZE
                    + ", with Teodor Lusk sitting in as a stand-in administrator."
                : "If they settle here, it will be a colony of " + HbColony.factionName(forWho) + ", starting at size "
                    + HbStory.NPC_COLONY_SIZE + ".")
            .choice("\"This is the place.\"", "s1")
            .choice("\"Not this one.\"", null).quiet();
        d.node("s1")
            .afterLines(() -> {
                MarketAPI m;
                if (mine) {
                    m = HbColony.foundForPlayer(planet);
                    text(d).addParagraph("By the end of the week there are fourteen hundred people on " + planet.getName()
                        + ", and lights in the windows. Lusk is in the administrator's office, looking terrified. He has put "
                        + "a chair by the door for anyone who needs to sit down and think.");
                    highlight(d, planet.getName() + " is now your colony. Teodor Lusk sits in the administrator's chair as a "
                        + "stand-in: he has no skills, and doesn't count toward your administrator limit or the penalty for "
                        + "governing too many colonies yourself. You can replace him in the colony screen, and ask him back "
                        + "whenever you land here.");
                } else {
                    m = HbColony.foundForFaction(planet, forWho);
                    FactionAPI f = Global.getSector().getFaction(forWho);
                    text(d).addParagraph(Misc.ucFirst(HbColony.factionName(forWho)) + " sends its papers inside a week, and "
                        + "a grant to go with them. By the end of the month there are fourteen hundred new citizens on "
                        + planet.getName() + ", and lights in the windows.");
                    if (f != null) {
                        f.adjustRelationship(com.fs.starfarer.api.impl.campaign.ids.Factions.PLAYER, HbStory.FACTION_REP);
                        highlight(d, "Relationship with " + f.getDisplayNameWithArticle() + " +" + Math.round(HbStory.FACTION_REP * 100f));
                    }
                    HbStory.pay(d, HbStory.FACTION_GRANT);
                }
                HbStory.mem().unset(HbStory.G_SETTLE_PENDING);
                if (m != null) HbStory.finish(HbStory.END_ARRIVAL);
            });
        return d;
    }

    // ---------------------------------------------------------------- loot

    private static DropData drop(String group, int chances, int value) {
        DropData dd = new DropData();
        dd.group = group;
        dd.chances = chances;
        dd.value = value;
        return dd;
    }

    /** The tender: a vanilla research station's drops ("station_research"), like the Red Well's derelict. */
    static CargoAPI tenderLoot() {
        List<DropData> value = new ArrayList<DropData>();
        List<DropData> random = new ArrayList<DropData>();
        try {
            SalvageEntityGenDataSpec spec = SalvageEntityGeneratorOld.getSalvageSpec("station_research");
            value.addAll(spec.getDropValue());
            random.addAll(spec.getDropRandom());
        } catch (Throwable t) {
            value.add(drop("basic", -1, 8000));
            random.add(drop("weapons2", 20, -1));
            random.add(drop("any_hullmod_high", 5, -1));
            random.add(drop("blueprints_low", 10, -1));
            random.add(drop("rare_tech_low", 2, -1));
            random.add(drop("package_bp", 2, -1));
        }
        return generate(value, random);
    }

    /** Held: Lusk's Gate Authority notes, old Domain fabrication licences among them (one roll on blueprints_low). */
    static CargoAPI luskNotes() {
        List<DropData> value = new ArrayList<DropData>();
        List<DropData> random = new ArrayList<DropData>();
        random.add(drop("blueprints_low", 1, -1));
        try { return generate(value, random); } catch (Throwable t) { return null; }
    }

    private static CargoAPI generate(List<DropData> value, List<DropData> random) {
        CampaignFleetAPI p = Global.getSector().getPlayerFleet();
        float rare = p.getStats().getDynamic().getValue(Stats.SALVAGE_VALUE_MULT_FLEET_INCLUDES_RARE);
        float fuel = p.getStats().getDynamic().getValue(Stats.FUEL_SALVAGE_VALUE_MULT_FLEET);
        CargoAPI c = SalvageEntity.generateSalvage(new Random(), 1f, rare, 1f, fuel, value, random);
        c.sort();
        return c;
    }

    /** Shows the loot screen over the open dialog; the dialog's choices are still there when it closes. */
    static void showLoot(HbDialogue d, CargoAPI loot) {
        d.getDialog().getVisualPanel().showLoot("Salvaged", loot, false, true, true, new CoreInteractionListener() {
            public void coreUIDismissed() { }
        });
    }
}
