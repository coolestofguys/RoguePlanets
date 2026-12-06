package roguePlanets.redwell;

import java.util.Set;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity;

/**
 * Ilse's drug requests. She asks four times, for more each time, always in person and always before the story ends:
 *
 *   1: 30  the main story's delivery (stage 3, with the gamma core); her courier is what calls the player back.
 *   2: 45  main story too: her second courier asks for it with the beta core; handed over in the beta-core scene.
 *   3: 60  due once the Bellwether scene is over.
 *   4: 80  due once the siege aftermath is over.
 *
 * None of it is ever stuck onto a story scene. When a Tether conversation ends and there is drug business waiting (a
 * handover, because the player is carrying what she asked for, or an ask whose moment has come), the player undocks,
 * and a moment later she calls them back aboard for it, as its own short conversation. At most once per Fold visit.
 * All four are required. The 30 and the 45 come by courier and are handed over in their own story scenes. The 60 must
 * be handed over before "a better way", the 80 before the Lantern finale (gate): that docking is the drug moment on its
 * own, and the story scene comes on the next.
 *
 * She never asks for the next batch in the same Fold visit as a handover. (There is no timer: the story's own
 * travel between asks is time enough for her to have used them up.)
 *
 * The handover is also where the player can ask why, or question how much, if they didn't at the ask: her answers
 * move from deflection to the truth (the BRIDLE cable has kept her in constant pain for longer than the player has
 * been alive), and each ask is more ashamed than the last.
 */
public class RwDrugs {

    static final int[] AMOUNT = {0, RwStory.ASK_DRUGS, 45, 60, 80};
    static final String K_GIVEN = "$rw_drugGiven";
    static final String K_GIVEN_VISIT = "$rw_drugGivenVisit";
    static final String K_ASKED = "$rw_drugAsked";
    static final String K_DUE = "$rw_drugDue";          // + n: the moment for ask n has come, but it had to wait
    static final String K_VISIT = "$rw_foldVisit";      // counts the player's trips into the Fold
    static final String K_IN_FOLD = "$rw_wasInFold";
    static final String K_HEARD = "$rw_drugHeard";      // + "why"/"q" + n: that answer has been heard
    static final String K_CALLBACK = "$rw_drugCallback"; // days left before she calls the player back aboard
    static final String K_CALLED_VISIT = "$rw_drugCalledVisit"; // the Fold visit in which she last did

    /** How long after undocking she calls the player back (about two seconds at normal speed). */
    static final float CALLBACK_DELAY = 0.25f;


    static int amount(int n) { return AMOUNT[n]; }

    /** The highest request the player has brought. */
    public static int given() { return RwStory.mem().getInt(K_GIVEN); }

    public static int asked() { return RwStory.mem().getInt(K_ASKED); }

    /** The request she has asked for and is still waiting on, or 0. */
    public static int outstanding() {
        int a = asked();
        return a > given() && a >= 1 ? a : 0;
    }

    /** Kept for the intel entry: the request she has asked for in person and not yet received. */
    public static int askedOpenRequest() { return outstanding() >= 2 ? outstanding() : 0; }

    /** Called by RwScript about twice a second: counts each new trip into the Fold. */
    static void trackVisits(boolean inFold, float days) {
        boolean was = RwStory.flag(K_IN_FOLD);
        if (inFold && !was) {
            RwStory.mem().set(K_VISIT, RwStory.mem().getInt(K_VISIT) + 1);
            RwStory.setFlag(K_IN_FOLD);
        } else if (!inFold && was) {
            RwStory.mem().unset(K_IN_FOLD);
        }
    }

    private static int visit() { return RwStory.mem().getInt(K_VISIT); }

    /** The story stages during which ask n may be made (all before the finale). */
    private static boolean inWindow(int n) {
        int st = RwStory.getStage();
        if (st == RwStory.S_SIEGE && RwStory.str(RwStory.K_SIEGE_SIDE).length() > 0) return false;
        if (n == 2) return st >= RwStory.S_BETA && st < RwStory.S_LANTERN;
        if (n == 3) return st >= RwStory.S_RADIANT && st < RwStory.S_LANTERN;   // after she has given her name
        if (n == 4) return st == RwStory.S_LANTERN;                             // the siege aftermath
        return false;
    }

    /** She is still at the Tether: not after "release", "sever" or "sold". */
    private static boolean sheStays() {
        if (!RwStory.isOver()) return true;
        String e = RwStory.getEnding();
        return RwStory.END_SHELTER.equals(e) || RwStory.END_LISTEN.equals(e);
    }

    /**
     * Ask n may be made now: it is the next one, it is in its window, and the previous batch wasn't handed over in this
     * same Fold visit.
     */
    static boolean canAsk(int n) {
        if (n < 2 || n > 4 || RwStory.isOver() || !inWindow(n)) return false;
        if (asked() >= n || given() != n - 1) return false;
        return RwStory.mem().getInt(K_GIVEN_VISIT) != visit();
    }

    static void setDue(int n) { RwStory.setFlag(K_DUE + n); }

    private static boolean due(int n) { return RwStory.flag(K_DUE + n); }

    static void markAsked(int n) {
        if (asked() < n) RwStory.mem().set(K_ASKED, n);
        RwStory.mem().unset(K_DUE + n);
        RwIntel.refreshTaming();
    }

    /** Request 1 (the main story's delivery). */
    static void deliveredFirst() {
        markAsked(1);
        delivered(1);
    }

    // ---------------------------------------------------------------- the second request (the beta-core scene)

    /** Her courier asked for the 45 (with the beta core). */
    static void askedSecond() { markAsked(2); }

    /** Handed over with the beta core. */
    static void deliveredSecond() { markAsked(2); delivered(2); }

    /** "Why more?" and "That's half again..." in a delivery hub; the answers come back to p + "hub". */
    static void addSecondQuestionChoices(RwDialogue.Node hub, String p) {
        hub.choice(whyText(2), p + "why").visibleIf(() -> !heard("why", 2))
            .run(() -> RwStory.setFlag(K_HEARD + "why" + 2));
        hub.choice(questionText(2), p + "q").visibleIf(() -> !heard("q", 2))
            .run(() -> RwStory.setFlag(K_HEARD + "q" + 2));
    }

    /** Her two answers, built once. */
    static void addSecondQuestionNodes(RwDialogue d, String p) {
        why(d, 2, p);
        question(d, 2, p);
    }

    private static void delivered(int n) {
        RwStory.mem().set(K_GIVEN, n);
        RwStory.mem().set(K_GIVEN_VISIT, visit());
        RwIntel.refreshTaming();
        roguePlanets.story.IlseCrossover.onDelivery(); // the one crossover with the Afterlight: Ellis may ask about it later
    }

    private static int have() {
        CargoAPI c = Global.getSector().getPlayerFleet().getCargo();
        return (int) c.getCommodityQuantity(Commodities.DRUGS);
    }

    private static void hand(RwDialogue d, int n) {
        int qty = amount(n);
        Global.getSector().getPlayerFleet().getCargo().removeCommodity(Commodities.DRUGS, qty);
        AddRemoveCommodity.addCommodityLossText(Commodities.DRUGS, qty, d.getDialog().getTextPanel());
        delivered(n);
    }

    // ---------------------------------------------------------------- the first ask's questions (at the delivery)

    /** Adds "why" and "question" to a delivery hub. */
    static void addFirstQuestionChoices(RwDialogue.Node hub, Set<String> asked) {
        hub.choice("\"What are the drugs for?\"", "d_why").visibleIf(() -> !asked.contains("why"))
            .run(() -> asked.add("why"));
        hub.choice("\"" + RwStory.ASK_DRUGS + " is a lot for one person.\"", "d_q").visibleIf(() -> !asked.contains("q"))
            .run(() -> asked.add("q"));
    }

    /** Builds her two answers once; both come back to backTo. */
    static void addFirstQuestionNodes(RwDialogue d, String backTo) {
        d.node("d_why")
            .ilse("Sleeping.")
            .say("She says it too quickly.")
            .ilse("The noise gets loud at night. They make it quieter. That's all you need to know, captain.")
            .choice("Next", backTo).quiet();
        d.node("d_q")
            .ilse("Then it's a good thing I'm not one person.")
            .say("She smiles as if it's a joke. You aren't sure it is. Her hand has gone to the back of her neck, where "
                + "the cable goes in, and she doesn't seem to notice it there.")
            .choice("Next", backTo).quiet();
    }

    // ---------------------------------------------------------------- when it happens

    /** At the end of a story scene: the moment for ask n has come. She makes it later, in its own conversation. */
    static void askLater(RwDialogue.Node end, int n) {
        end.alsoAfterLines(() -> setDue(n));
    }

    private static boolean handoverReady() {
        int owed = outstanding();
        return sheStays() && owed >= 3 && have() >= amount(owed);  // 45 is handed over in the beta-core scene
    }

    private static boolean askReady() {
        int n = given() + 1;
        return n >= 3 && n <= 4 && due(n) && canAsk(n);            // 45 is asked by her courier
    }

    /** There is drug business for this visit, and she hasn't already called the player back for it this visit. */
    private static boolean pending() {
        if (RwStory.mem().getInt(K_CALLED_VISIT) == visit()) return false;
        if (RwStory.getStage() == RwStory.S_SIEGE && (RwStory.flag(RwStory.K_SIEGE_STARTED)
            || RwStory.str(RwStory.K_SIEGE_SIDE).length() > 0)) return false; // not with the Directive in the Fold
        return askReady();   // handovers happen when the player docks carrying the drugs (handoverAtDock)
    }

    /**
     * Docking at the Tether carrying a batch she asked for: that docking is the handover, whatever the stage. If a story
     * scene is waiting on it (the 60 before "a better way", the 80 before the pod), she sends the player out to come
     * back aboard for that scene.
     */
    static RwDialogue handoverAtDock() {
        if (!handoverReady()) return null;
        int n = outstanding();
        int stage = RwStory.getStage();
        boolean beforeStory = (n == 3 && stage == RwStory.S_DAMPENER && !RwStory.flag("$rw_betterWayHeard"))
            || (n == 4 && stage == RwStory.S_LANTERN && RwStory.flag(RwStory.K_AFTERMATH)
                && !RwStory.flag(RwStory.K_POD_TOLD));
        return scene(false, n, true, beforeStory);
    }

    /**
     * She has a request to make this visit and hasn't made it yet (she would call the player back for it). While it is
     * waiting, the Tether doesn't offer to push the player out of the Fold.
     */
    static boolean askWaiting() { return pending(); }

    /**
     * The player docks again before she has called them back (or after ignoring the call): that docking is the request
     * itself, so it can't be skipped by leaving the Fold first.
     */
    static RwDialogue askAtDock() {
        if (!RwStory.mem().contains(K_CALLBACK) || !pending()) return null;
        RwStory.mem().unset(K_CALLBACK);
        return scene(false, 0, false, false);
    }

    /** Every Tether conversation ends here: if she has an ask to make, she calls the player back once they undock. */
    static void talkEnded() {
        if (pending()) RwStory.mem().set(K_CALLBACK, CALLBACK_DELAY);
    }

    /** From RwScript, about twice a second. */
    static void tickCallback(boolean inFold, float days) {
        if (!RwStory.mem().contains(K_CALLBACK)) return;
        if (!inFold) { RwStory.mem().unset(K_CALLBACK); return; }
        if (!RwStory.isQuietMoment(1500f)) return;
        float left = RwStory.mem().getFloat(K_CALLBACK) - days;
        if (left > 0f) { RwStory.mem().set(K_CALLBACK, left); return; }
        RwStory.mem().unset(K_CALLBACK);
        RwDialogue d = pending() ? scene(true, 0, false, false) : null;
        if (d != null && RwStory.getTether() != null) d.show(RwStory.getTether());
    }

    /**
     * The 60 and the 80 are required: the story scene after each ask waits until that batch is handed over. Called by
     * the Tether router before that scene (n = 3 before "a better way", n = 4 before the Lantern finale). Returns what
     * to show instead, or null if the story can go on:
     *   - the batch is handed over: null;
     *   - she asked and the player has it: the handover, on its own docking; the story scene comes on the next;
     *   - she asked and the player doesn't have it: she won't go on without it;
     *   - she hasn't asked yet and may: the ask, on its own docking;
     *   - she hasn't asked yet and can't yet (a handover in this same visit): not yet.
     */
    static RwDialogue gate(int n) {
        if (given() >= n || RwStory.isOver()) return null;
        if (asked() >= n) {
            if (have() >= amount(n)) return scene(false, n, true, true);
            return RwScenes.drugsMissing(n);
        }
        if (given() == n - 1 && due(n) && canAsk(n)) return scene(false, n, false, false);
        return RwScenes.drugsNotYet(n);
    }

    /** Is the story waiting on batch n (for the intel entry)? */
    static boolean required(int n) { return given() < n && asked() >= n; }

    /**
     * The drug moment on its own. hailed: she called the player back aboard after a conversation (a handover if they
     * have what she asked for, otherwise her next ask). Otherwise it is the docking before a story scene that needs
     * batch n: handover says which.
     */
    private static RwDialogue scene(boolean hailed, int held, boolean heldHandover, boolean beforeStory) {
        boolean handover;
        final int n;
        if (held > 0) {
            handover = heldHandover;
            n = held;
        } else {
            handover = handoverReady();
            n = handover ? outstanding() : given() + 1;
            if (!handover && !askReady()) return null;
        }
        RwStory.mem().set(K_CALLED_VISIT, visit());

        RwDialogue d = new RwDialogue(hailed ? "dc0" : "dr0", "Leave");
        if (hailed) {
            d.node("dc0").person(RwStory.getHandler())
                .say("You are still clearing the Tether's docking ring when it hails you again.")
                .ilse(n == 2 ? "Captain? Before you go. Could you come back aboard? Just for a minute."
                    : n == 3 ? "Captain. Could you come back? I'm sorry. It won't take long."
                    : "Please come back aboard. I can't ask you this over the comm.")
                .choice("Go back aboard", "dr0");
        }
        RwDialogue.Node o = d.node("dr0").showEntity().person(RwStory.getHandler());
        opening(o, n, handover);
        if (handover) {
            // before a story scene, the handover sends the player out to come back aboard for it
            String after = beforeStory ? "dre" : null;
            o.say("You have the " + amount(n) + " units of drugs she asked for.");
            questionsHub(d, o, n, "drp_", null, true);
            questionsHub(d, d.node("drp_hub"), n, "drp_", null, true);
            why(d, n, "drp_");
            question(d, n, "drp_");
            give(d, n, "drp_", after);
            if (beforeStory && n == 3) {
                d.node("dre")
                    .say("She doesn't let you go straight away. She looks at you properly, for the first time since you came "
                        + "aboard.")
                    .ilse("Come back aboard in a little while. You look like you've brought something else with you, and I "
                        + "want to be able to listen when you tell me.");
            } else if (beforeStory && n == 4) {
                d.node("dre")
                    .say("She catches your sleeve before you can turn to go.")
                    .ilse("Give me a little while, then come back aboard. There's something I saw, at the end of the siege. You need "
                        + "to know it, and I need a minute before I can say it.");
            }
        } else {
            ask(o, n, true);
            o.afterLines(() -> markAsked(n));
            questionsHub(d, o, n, "drq_", null, false);
            questionsHub(d, d.node("drq_hub"), n, "drq_", null, false);
            why(d, n, "drq_");
            question(d, n, "drq_");
            give(d, n, "drq_", null);   // if the player already has them with them
        }
        return d;
    }

    private static boolean heard(String what, int n) { return RwStory.flag(K_HEARD + what + n); }

    /**
     * The choices around an ask or a handover: why, question (each only until heard), hand them over (at a handover),
     * or go on. Answers are remembered, so the player isn't offered the same question at the ask and again at the
     * handover.
     */
    private static void questionsHub(RwDialogue d, RwDialogue.Node hub, int n, String p, String exit, boolean handover) {
        final int qty = amount(n);
        hub.choice(whyText(n), p + "why").visibleIf(() -> !heard("why", n))
            .run(() -> RwStory.setFlag(K_HEARD + "why" + n));
        hub.choice(questionText(n), p + "q").visibleIf(() -> !heard("q", n))
            .run(() -> RwStory.setFlag(K_HEARD + "q" + n));
        if (handover) {
            hub.choice("Give them to her (" + qty + ")", p + "give").run(() -> hand(d, n));
            hub.choice("Not now", exit).quiet();
        } else {
            hub.choice("\"I have them with me.\" (" + qty + ")", p + "give")
                .visibleIf(() -> have() >= qty)
                .run(() -> hand(d, n));
            hub.choice("\"I'll bring them.\"", exit);
        }
    }

    // ---------------------------------------------------------------- the words, request by request

    /** How she meets the player. A handover gets its own picture, so nothing is described twice. */
    private static void opening(RwDialogue.Node o, int n, boolean handover) {
        if (handover && n == 3) {
            o.say("She meets you at the airlock on her feet, one hand on the frame to keep it that way. She looks at what "
                + "you're carrying before she looks at you.");
            return;
        }
        if (handover && n == 4) {
            o.say("She is waiting at the airlock this time, and she isn't counting anything anymore. She is watching your "
                + "hands.");
            return;
        }
        switch (n) {
            case 2:
                o.say("The clamps open as you come alongside. She is waiting just inside the airlock, holding the empty crate "
                    + "from your last delivery as if she has forgotten she is carrying it. She is looking at the crate, "
                    + "not at you.");
                break;
            case 3:
                o.say("When the clamps open, Ilse is sitting on the deck beside the airlock with her back to the wall and "
                    + "her knees drawn up. She doesn't get up. It takes you a moment to understand that she can't, not "
                    + "quickly.");
                break;
            default:
                o.say("She is back at the viewport, one hand flat against the glass. She has started counting things "
                    + "under her breath: doses, hours, days.");
        }
    }

    /**
     * Her ask. atStart: she is asking at the start of a visit, holding the empty crate (the opening describes it);
     * otherwise she is asking at the end of a scene, as the player leaves, with no crate in her hands.
     */
    private static void ask(RwDialogue.Node a, int n, boolean atStart) {
        switch (n) {
            case 2:
                if (atStart) {
                    a.ilse("I need more. Forty-five this time, if you can find them.")
                     .say("She says it to the crate. Her thumb works at a splinter in its corner.")
                     .ilse("I know. I know what it looks like. You don't have to say it.");
                } else {
                    a.ilse("I'll need more. Forty-five this time, if you pass a port that has them.")
                     .say("She says it to the floor. Her thumb works at a loose thread on her sleeve.")
                     .ilse("I know. I know what it looks like. You don't have to say it.");
                }
                break;
            case 3:
                a.say("She has the words ready. You can tell she has said them to herself, over and over, before you came.")
                 .ilse("Sixty. Please. Whenever you're passing a port. I'm sorry.")
                 .say("She makes herself look at you while she says it, and you can see what it costs her.")
                 .ilse("I hate this. I hate that every time you come here, it's to bring me this. I hate that you're the "
                     + "only one I can ask, and I hate what you must think when I do.");
                break;
            default:
                a.say("She doesn't say the number. She presses a scrap of paper into your hand instead, folded small, and "
                     + "doesn't let go of it straight away. Written on it, in careful, shaky letters: 80.")
                 .ilse("I couldn't say it out loud. I tried, before you came. I tried three times.")
                 .say("She looks at the floor between your feet.")
                 .ilse("You must be so tired of me.");
        }
    }

    private static String whyText(int n) {
        if (n == 2) return "\"Why do you need more?\"";
        if (n == 3) return "\"Ilse. Why do you really need them?\"";
        return "\"Why?\"";
    }

    private static String questionText(int n) {
        switch (n) {
            case 2: return "\"That's half again what you asked for last time.\"";
            case 3: return "\"Is there really no other way?\"";
            default: return "\"Are they even still helping?\"";
        }
    }

    private static void why(RwDialogue d, int n, String p) {
        switch (n) {
            case 2:
                d.node(p + "why")
                    .ilse("Because the last lot ran out.")
                    .say("She hears how that sounds, and closes her eyes for a moment.")
                    .ilse("It isn't for fun, if that's what you're asking. It hasn't been fun for a very long time. It's "
                        + "maintenance. Like patching the hull. Nobody asks the hull why it needs patching.")
                    .choice("Next", p + "hub").quiet();
                break;
            case 3:
                d.node(p + "why")
                    .ilse("All right. You've earned the truth, I think. Sit, if you want. This takes a minute.")
                    .ilse("BRIDLE was never meant to be worn this long. The cable goes into my spine, high up, between the "
                        + "shoulders. Where it goes in, the nerves never healed. They never will. They grew around it the "
                        + "way a tree grows around a fence wire, and every one of them hurts. All the time. Every hour of "
                        + "every day, for longer than you've been alive.")
                    .say("She says it flatly, the way people talk about the weather in a place they can't leave.")
                    .choice("Next", p + "why2").quiet();
                d.node(p + "why2")
                    .ilse("And it isn't only mine. When the herd is restless, I feel it. When one of them is damaged, I feel "
                        + "that too, somewhere in my back. A hull breach is a burn that doesn't stop. That wild one we broke "
                        + "together? I felt every hit you landed on it. I didn't tell you. I didn't want you to hold back.")
                    .ilse("So I take the drugs. Not to feel good. I don't remember what good felt like. I take them so the "
                        + "pain goes from screaming to shouting, because on a shout I can still get up. I can still eat. I "
                        + "can still talk to them, and they can still talk to me, and nobody out there gets hurt.")
                    .say("She laughs, very softly, and halfway through it turns into something else. She presses the heel of "
                        + "her hand against her eyes until it stops.")
                    .ilse("Some days I'm just tired of being brave about it. That's all. Some days I just want somebody "
                        + "to know.")
                    .choice("Sit down beside her", p + "sit")
                    .choice("Next", p + "hub").quiet();
                d.node(p + "sit")
                    .say("You sit on the cold deck beside her. For a while neither of you says anything. Then, very "
                        + "carefully, as if she isn't sure she's allowed, she leans her head against your shoulder.")
                    .say("She is lighter than she looks. You can feel the cable shift against your arm every time she "
                        + "breathes.")
                    .ilse("Thank you. For not saying anything clever.")
                    .choice("Next", p + "hub").quiet();
                break;
            default:
                d.node(p + "why")
                    .ilse("The same reason. It's only louder now.")
                    .ilse("When the Directive came, so many of them were hurt at once. I felt every one. Most of it faded. "
                        + "Some of it didn't. I think some of it has nowhere left to go but me.")
                    .ilse("I'm not getting better, captain. I don't think that's how this goes. I just want the time I have "
                        + "left to be bearable. I want to look out of that window and see them, and not only feel them.")
                    .choice("Next", p + "hub").quiet();
        }
    }

    private static void question(RwDialogue d, int n, String p) {
        switch (n) {
            case 2:
                d.node(p + "q")
                    .ilse("I can count, captain.")
                    .say("Then, more quietly, not quite to you:")
                    .ilse("It takes more now. It always takes more. That's how it goes, isn't it? I just thought I'd have "
                        + "longer before it started.")
                    .choice("Next", p + "hub").quiet();
                break;
            case 3:
                d.node(p + "q")
                    .ilse("There were doctors, for the first few of us. It's in the reports, if you kept them. 'Operator "
                        + "discomfort within acceptable limits.'")
                    .ilse("I used to lie awake wondering whose limits they meant.")
                    .say("She looks at the cable where it disappears over her shoulder.");
                if (!RwStory.flag("$rw_betterWayHeard")) {
                    d.node(p + "q")
                        .ilse("If you ever find a better way, bring me that instead. I'll take it. I promise you I'll take "
                            + "it.");
                } else if (RwStory.flag("$rw_dampenerTried")) {
                    d.node(p + "q")
                        .ilse("There was another way. You brought it to me, and I put it down.")
                        .ilse("I'd rather hurt than be that alone. I meant it. This is what it costs. I'm only sorry it's "
                            + "you who has to carry it.");
                } else {
                    d.node(p + "q")
                        .ilse("You're already looking for one. I know. This is for until you find it.")
                        .ilse("And for if it doesn't work. I'm trying not to hope too hard.");
                }
                d.node(p + "q").choice("Next", p + "hub").quiet();
                break;
            default:
                d.node(p + "q")
                    .say("She takes a long time to answer.")
                    .ilse("Less than they did.")
                    .ilse("And I'm frightened of the day they stop. That's the truth. Not the herd, not the Directive, not "
                        + "dying out here. The day I take them and nothing happens. That's the one I lie awake for.")
                    .ilse("So I'm asking you for the time in between. That's all this ever was. Time in between.")
                    .choice("Next", p + "hub").quiet();
        }
    }

    private static void give(RwDialogue d, int n, String p, String exit) {
        RwDialogue.Node g = d.node(p + "give");
        g.afterLines(() -> RwStory.pay(d, RwStory.PAY_DRUGS[n]));
        switch (n) {
            case 2:
                g
                    .say("She takes the crate and holds it against her chest with both arms, the way you'd hold something "
                        + "that might be taken back.")
                    .ilse("Thank you. I mean that. I know I don't say it right. I'm out of practice at being given things.")
                    .say("She turns away to put it down, so that you won't see her face while she does.")
                    .say("She pays you, and doesn't meet your eyes while she does it.");
                if (exit != null) g.choice("Next", exit).quiet();
                break;
            case 3:
                g
                    .say("She doesn't take the crate right away. She rests one hand flat on the lid and leaves it there, "
                        + "and breathes, slow and careful, like someone setting down something heavy.")
                    .ilse("It'll be all right for a while now. A little while.")
                    .ilse("I'm sorry you had to carry that here. I'm sorry it's always this.")
                    .ilse("You didn't have to keep coming back, you know. Most people would have stopped after the first "
                        + "time. Most people would have stopped at 'drugs'.")
                    .say("She holds out a credit chit. When you hesitate, she folds your hand closed around it.")
                    .ilse("Please. Let it be a trade. Let it be something I can pay for.");
                if (exit != null) g.choice("Next", exit).quiet();
                break;
            default:
                g
                    .say("She asks you to wait in the galley. When she comes back a few minutes later, she won't look at "
                        + "you at first, but her shoulders have come down from somewhere near her ears.")
                    .ilse("I didn't want you to watch. I don't know why. You've seen everything else.")
                    .ilse("There's a window, after. An hour, maybe, when it's almost quiet. I used to spend it asleep.")
                    .say("She looks at you.")
                    .ilse("Lately I spend it talking to you, if you're here. I think that's better.")
                    .say("There is a credit chit on the deck by the viewport, already loaded. She doesn't mention it, and "
                        + "neither do you.");
                if (exit != null) g.choice("Next", exit).quiet();
        }
    }
}
