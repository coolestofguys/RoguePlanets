package roguePlanets.story;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.PersonAPI;

/**
 * The one crossover between the Afterlight and the Red Well (author's request, 6 Dec).
 * If the Afterlight (with Ellis aboard) is in the player's fleet when the player hands a batch of drugs to Ilse,
 * a few days later Ellis asks what drugs are like: neither Ellis nor the light has any idea. After the player answers,
 * Ellis says something they were not sure whether to say: the way Ilse reaches for the quiet ships is something
 * "we" have felt before. Once, long ago, she reached that way further than she meant to, and it was not the machines
 * that heard her. Never explained, never mentioned to Ilse, plays once per game.
 * Wording follows the Afterlight's ending: before any ending Ellis says "we" and can't say who else they meant;
 * in Coexist the light speaks too; in Be yourself Ellis talks about the light from outside.
 * Not after Silence (Ellis is silent), Refuse (Ellis is gone) or Become (Ellis is gone).
 */
public class IlseCrossover {

    private static final String ID = "x_ilse";
    private static final String K_PEND = "$afl_ilse_pend";
    private static final String K_WAIT = "$afl_ilse_wait";

    /** Days after the delivery before Ellis asks: 3 to 5. */
    private static final float MIN_DAYS = 3f, EXTRA_DAYS = 2f;
    /** If Ellis still hasn't been able to ask this long after it was due, it is dropped (a later delivery can bring it back). */
    private static final float GIVE_UP_DAYS = 30f;

    private static MemoryAPI mem() { return AfterlightStory.mem(); }

    private static boolean endingAllows() {
        String end = AfterlightStory.getFlag("ending");
        return !"silence".equals(end) && !"refuse".equals(end) && !"become".equals(end);
    }

    /** The Afterlight is in the player's fleet right now, with Ellis aboard. */
    private static boolean ellisInFleet() {
        if (roguePlanets.AfterlightCaptainScript.captainGone() || roguePlanets.AfterlightCaptainScript.captainAway()) return false;
        CampaignFleetAPI p = Global.getSector().getPlayerFleet();
        Object m = Global.getSector().getMemoryWithoutUpdate().get(roguePlanets.AfterlightCaptainScript.KEY_MEMBER_OBJ);
        return m != null && p != null && p.getFleetData().getMembersListCopy().contains(m);
    }

    /** Called by the Red Well whenever a batch of drugs is handed to Ilse. */
    public static void onDelivery() {
        try {
            if (AfterlightStory.isUsed(ID) || mem().contains(K_PEND)) return;
            if (!AfterlightStory.isClaimed() || AfterlightStory.getStage() < 4) return; // Ellis hasn't started talking yet
            if (!endingAllows() || !ellisInFleet()) return;
            mem().set(K_PEND, Global.getSector().getClock().getTimestamp());
            mem().set(K_WAIT, MIN_DAYS + EXTRA_DAYS * (float) Math.random());
            Global.getLogger(IlseCrossover.class).info("Afterlight / Red Well: Ellis saw the delivery; they will ask about it in a few days.");
        } catch (Throwable t) {
            Global.getLogger(IlseCrossover.class).warn("Afterlight / Red Well crossover: " + t);
        }
    }

    /** Test aid: Ellis asks at the next quiet moment. */
    public static void test() {
        AfterlightStory.clearUsed(ID);
        mem().set(K_PEND, Global.getSector().getClock().getTimestamp());
        mem().set(K_WAIT, 0f);
    }

    /** Called about once a second from the story script, while the Afterlight is with the player. Returns true if Ellis spoke. */
    public static boolean tick() {
        if (!mem().contains(K_PEND)) return false;
        if (AfterlightStory.isUsed(ID) || !endingAllows()) { clear(); return false; }
        float days = Global.getSector().getClock().getElapsedDaysSince(mem().getLong(K_PEND));
        float wait = mem().getFloat(K_WAIT);
        if (days > wait + GIVE_UP_DAYS) { clear(); return false; }
        if (days < wait) return false;
        if (Global.getSector().getCampaignUI().isShowingDialog()) return false;
        if (!ellisInFleet() || !AfterlightStory.isQuietMoment()) return false;
        if (!show()) return false;
        clear();
        return true;
    }

    private static void clear() {
        mem().unset(K_PEND);
        mem().unset(K_WAIT);
    }

    // ---------------------------------------------------------------- the conversation

    private static boolean show() {
        String end = AfterlightStory.getFlag("ending");
        final boolean coexist = "coexist".equals(end);
        final boolean free = "free".equals(end);
        PersonAPI e = AfterlightCaptainLookup.captain();
        StoryDialogue d = new StoryDialogue("q", ID, true);

        d.node("q").person(e)
            .say("The Afterlight opens a channel. Ellis waits a moment before speaking, the way they do when a question has been with them for days.")
            .ellis("The crates you carried to the woman with the cable. The manifest called them drugs.")
            .ellis("I know what they are made of. I do not know what they are for.")
            .ellis("What are they like?");

        StoryDialogue.Node q = d.node("q");
        q.choice("\"They dull pain. For a while.\"", "r0").values(1, 0, 0).flag("x_ilse", "pain");
        q.choice("\"They make the world go quiet.\"", "r1").values(0, 0, 1).flag("x_ilse", "quiet");
        q.choice("\"You stop being yourself for a few hours.\"", "r2").values(0, 1, 0).flag("x_ilse", "self");
        q.choice("\"Why do you ask?\"", "r3").values(0, 0, 1).flag("x_ilse", "asked");

        d.node("r0").person(e)
            .ellis("For a while. And afterward the pain is still there, waiting where she left it?")
            .ellis("That sounds less like a cure than a place to rest.");
        d.node("r1").person(e)
            .ellis("Quiet. I know quiet very well.")
            .ellis("I did not know it was something people had to carry home in crates.");
        d.node("r2").person(e)
            .ellis("You set yourself down, like cargo, and pick yourself up again in the morning.")
            .ellis("I wonder whether it is always the same self you pick up.");
        d.node("r3").person(e)
            .ellis("Because she would not look at the crate while it was handed over.")
            .ellis("I wanted to know what could be worth that.");
        for (int i = 0; i < 4; i++) d.node("r" + i).choice("...", "h1").quiet();

        d.node("h1").person(e)
            .ellis("There is something else. I was not sure whether to say it.")
            .ellis("When she reaches for the quiet ships, she does not use words. She leans into the dark, and waits for it to lean back.")
            .choice("...", "h2").quiet();

        StoryDialogue.Node h2 = d.node("h2").person(e);
        if (free) h2.ellis("The light has felt that before.");
        else h2.ellis("We have felt that before.");
        h2.ellis("Not from the ships. From her. Once, long ago, she reached out like that, further than she meant to.")
          .ellis("It was not the machines that heard her.");
        if (coexist) h2.voice("The light", "She called once. We did not answer.");

        StoryDialogue.Node hub = d.node("hub").person(e);
        for (StoryDialogue.Node n : new StoryDialogue.Node[] {h2, hub}) {
            if (!coexist && !free) n.choice("\"We?\"", "w").once("w");
            n.choice("\"What did she say?\"", "s").once("s");
            n.choice("\"Does she know?\"", "k").once("k");
            n.choice("\"Close comm link.\"", null);
        }

        d.node("w").person(e)
            .ellis("I said that strangely.")
            .ellis("I am not sure yet who else I meant.")
            .choice("...", "hub").quiet();

        StoryDialogue.Node s = d.node("s").person(e)
            .ellis("Nothing with words. A hand held out in the dark, to see whether anything would take it.");
        if (coexist) s.voice("The light", "We did not take it. We did not yet know that was something one could do.");
        else if (free) s.ellis("Nothing took it. I do not think the light knew how, then. I may ask it, the next time I go.");
        else s.ellis("Nothing took it. Nothing knew how, then.");
        s.choice("...", "hub").quiet();

        d.node("k").person(e)
            .ellis("I do not think so. She has listened for the quiet ones for so long that she has forgotten there was ever anything else to hear.")
            .ellis("I do not think it is mine to tell her.")
            .choice("...", "hub").quiet();

        return d.show();
    }
}
