package roguePlanets.heldbreath;

import java.util.Map;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.intel.bar.PortsideBarData;
import com.fs.starfarer.api.impl.campaign.intel.bar.PortsideBarEvent;
import com.fs.starfarer.api.impl.campaign.intel.bar.events.BaseBarEvent;

/**
 * Stage 5: Wenna Daley's letter. At the one port where her family lives now, a dockhand named Pell Daley is drinking
 * by the window. In his family "when Wenna writes" means never, and the eldest wears her son Aldo's half of the Domain
 * coin she cut in two on the dock. Her recording reads out the numbers on her half, and they run on from his: that is
 * how he knows. The player carries his reply back to the gate. Only one copy is ever in
 * the bar; it is removed once heard (or once the stage moves on), and HbScript puts it back while it is needed.
 */
public class HbLetterBarEvent extends BaseBarEvent {

    private static final String O_JOKE = "hb_letter_joke";
    private static final String O_COIN = "hb_letter_coin";
    private static final String O_PLAY = "hb_letter_play";
    private static final String O_WAIT = "hb_letter_wait";
    private static final String O_HOW = "hb_letter_how";
    private static final String O_SEND = "hb_letter_send";
    private static final String O_LEAVE = "hb_letter_leave";
    private static final String O_WALL_READ = "hb_wall_read";
    private static final String O_WALL_REC = "hb_wall_record";

    /** Adds the event to the bar, unless it is already there. */
    public static void arm() {
        PortsideBarData bar = PortsideBarData.getInstance();
        if (bar == null) return;
        for (PortsideBarEvent e : bar.getEvents()) if (e instanceof HbLetterBarEvent) return;
        bar.addEvent(new HbLetterBarEvent());
    }

    @Override
    public boolean isAlwaysShow() { return true; }

    /** Deliberately not the base check, which would pin the event to the first market it was shown at. */
    @Override
    public boolean shouldShowAtMarket(MarketAPI market) {
        if (market == null || HbStory.getStage() != HbStory.S_LETTER || HbStory.flag(HbStory.K_LETTER_FOUND)) return false;
        MarketAPI target = HbStory.letterMarket();
        return target != null && target.getId().equals(market.getId());
    }

    @Override
    public void addPromptAndOption(InteractionDialogAPI dialog, Map<String, MemoryAPI> memoryMap) {
        super.addPromptAndOption(dialog, memoryMap);
        if (HbStory.luskErrand()) {
            // 11 Dec, author: the lie route's errand for Lusk (did anyone ever look for them?)
            dialog.getTextPanel().addPara("Asked about a liner called the Halcyon Approach, the bartender frowns, then points "
                + "down the concourse. \"There's a wall. Down by the old Domain berths.\"");
            dialog.getOptionPanel().addOption("Go and see the wall", this);
            return;
        }
        dialog.getTextPanel().addPara("Asked about anyone named Daley, the bartender nods at a broad-shouldered dockhand "
            + "drinking alone by the window.");
        dialog.getOptionPanel().addOption("Talk to the dockhand", this);
    }

    @Override
    public void init(InteractionDialogAPI dialog, Map<String, MemoryAPI> memoryMap) {
        super.init(dialog, memoryMap);
        if (HbStory.luskErrand()) {
            text.addPara("The old Domain berths are the quiet end of the port, the part nobody has bothered to rebuild. Set into "
                + "the wall beside the last berth is a bronze plate, half covered by newer pipework.");
            text.addPara("HALCYON APPROACH. LOST IN TRANSIT. Below it, in small letters worn almost smooth, the names. You "
                + "don't count them. You already know how many there are.");
            options.clearOptions();
            options.addOption("Read the names", O_WALL_READ);
            return;
        }
        // 10 Dec, after play-testing (author: "this wall of text is too big"): the scene comes in short steps now
        text.addPara("His name is Pell Daley. He works the cargo ramps, like his father did, and his father's father.");
        text.addPara("When you say the name Wenna, he laughs out loud. \"Wenna Daley? Who's been telling you our family jokes?\"");
        options.clearOptions();
        options.addOption("\"Family jokes?\"", O_JOKE);
    }

    @Override
    public void optionSelected(String optionText, Object optionData) {
        if (O_WALL_READ.equals(optionData)) {
            text.addPara("Nobody has cleaned the plate in a very long time, except in one place. Near the bottom, a single name "
                + "has been rubbed bright by hands: DALEY, WENNA. There are fresh flowers under it, and the stub of a candle.");
            text.addPara("A dockworker going past sees you looking. \"A family comes down every solstice. Leaves those. They "
                + "never say who for.\"");
            options.clearOptions();
            options.addOption("Record it for Lusk", O_WALL_REC);
            return;
        }
        if (O_WALL_REC.equals(optionData)) {
            text.addPara("You record the whole wall, name by name, and the flowers last.");
            HbStory.setFlag(HbStory.K_LETTER_FOUND);
            HbIntel.refresh();
            options.clearOptions();
            options.addOption("Leave", O_LEAVE);
            return;
        }
        if (O_JOKE.equals(optionData)) {
            text.addPara("In the Daley family, he explains, \"when Wenna writes\" means never. You'll get your money back when "
                + "Wenna writes. The shuttle will be on time when Wenna writes.");
            text.addPara("\"She was real, though. Great-great-I-lose-count grandmother. Got on a liner the week the gates went "
                + "out, and promised her boy Aldo she'd send for him the minute she landed. He waited at this port the rest "
                + "of his life.\"");
            options.clearOptions();
            options.addOption("\"And the family still remembers her?\"", O_COIN);
        } else if (O_COIN.equals(optionData)) {
            text.addPara("He pulls a chain out from under his collar. On it hangs half of an old Domain ten-credit piece, cut "
                + "clean across.");
            text.addPara("\"She took the other half. Said she'd send it back with the letter. It goes to the eldest, with a chair "
                + "at the solstice table nobody's allowed to sit in.\" He tucks it away. \"Mostly it's a joke.\"");
            options.clearOptions();
            options.addOption("Play him her message", O_PLAY);
        } else if (O_PLAY.equals(optionData)) {
            text.addPara("You don't listen to the message; it isn't yours. You watch his face instead.");
            text.addPara("He's smiling at first, the way you smile at a prank you haven't worked out yet. Then the voice on the "
                + "recording says \"Aldo,\" and he stops smiling.");
            text.addPara("Near the end, she reads out the numbers stamped on her half of the coin, slowly, the way you'd read "
                + "them to a child. He already has the chain off. His lips move along with her. Her numbers run on from his "
                + "without a gap.");
            options.clearOptions();
            options.addOption("Wait", O_WAIT);
        } else if (O_WAIT.equals(optionData)) {
            text.addPara("He sits for a long time. Somebody at the next table laughs, and he flinches as if he'd forgotten "
                + "anyone else was in the room.");
            text.addPara("\"Wenna wrote,\" he says, very quietly.");
            text.addPara("Then he looks up at you, and his face changes. \"That's two hundred years. That recording isn't two "
                + "hundred years old. She says she boarded this morning. How is that her? How is that her now?\"");
            options.clearOptions();
            options.addOption("\"Her ship never came out of the gate.\"", O_HOW);
        } else if (O_HOW.equals(optionData)) {
            // 10 Dec, author: Pell must question how she can be speaking, and only ask to reply once he knows she's alive
            text.addPara("You tell him what you know. A liner caught in a gate on the day the gates went out, held there ever "
                + "since. For the people aboard, a few minutes have passed. As far as Wenna knows, she said goodbye to Aldo "
                + "this morning.");
            text.addPara("He doesn't interrupt once. When you finish, he says, \"So she's still on the ship. She's still going "
                + "home.\" Then, louder, to the whole bar, half laughing and half something else: \"Wenna wrote!\"");
            text.addPara("Nobody knows what it means. A few of them cheer anyway. He turns back to you. \"If I said something, "
                + "could she hear it?\"");
            options.clearOptions();
            options.addOption("\"That's why I'm here.\"", O_SEND);
        } else if (O_SEND.equals(optionData)) {
            text.addPara("He records it on your datapad, there at the bar, with his back to the room. It takes him four tries. "
                + "You hear him say \"the half's still here\" more than once.");
            text.addPara("\"Tell her...\" he starts, and stops. \"No. It's on there. Just give it to her.\"");
            HbStory.setFlag(HbStory.K_LETTER_FOUND);
            HbIntel.refresh();
            options.clearOptions();
            options.addOption("Leave", O_LEAVE);
        } else if (O_LEAVE.equals(optionData)) {
            done = true;
            PortsideBarData.getInstance().removeEvent(this);
        }
    }

    @Override
    public boolean shouldRemoveEvent() {
        return done || HbStory.getStage() != HbStory.S_LETTER || HbStory.flag(HbStory.K_LETTER_FOUND);
    }
}
