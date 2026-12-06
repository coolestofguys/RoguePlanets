package roguePlanets.redwell;

import java.util.Map;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.intel.bar.PortsideBarData;
import com.fs.starfarer.api.impl.campaign.intel.bar.PortsideBarEvent;
import com.fs.starfarer.api.impl.campaign.intel.bar.events.BaseBarEvent;

/**
 * Stage 6, in two parts. The first Tri-Tachyon port the player asks at is a dead end: nobody will talk, and a junior
 * staffer quietly suggests another port. At any other Tri-Tachyon port, the old technician who held the cable for
 * Project BRIDLE is waiting. (Where Tri-Tachyon has fewer than two ports, any other port will do for the second part.)
 * Only one copy is ever offered at a time; it is taken out of the bar once heard, and RwScript puts it back as needed.
 */
public class RwVeteranBarEvent extends BaseBarEvent {

    private static final String O_SIT = "rw_vet_sit";
    private static final String O_BRIDLE = "rw_vet_bridle";
    private static final String O_DUNNO = "rw_vet_dunno";
    private static final String O_ALIVE = "rw_vet_alive";
    private static final String O_SILENT = "rw_vet_silent";
    private static final String O_LEAVE = "rw_vet_leave";
    private static final String O_MISS_LEAVE = "rw_vet_missLeave";

    /** The port where nobody would talk (the first part). */
    static final String K_MISS = "$rw_vetMissMarket";

    private static boolean missed() { return RwStory.str(K_MISS).length() > 0; }

    private static int triTachyonPorts() {
        int n = 0;
        for (MarketAPI m : Global.getSector().getEconomy().getMarketsCopy()) {
            if (Factions.TRITACHYON.equals(m.getFactionId()) && !m.isPlayerOwned() && !m.isHidden()) n++;
        }
        return n;
    }

    private MarketAPI here() {
        return dialog != null && dialog.getInteractionTarget() != null ? dialog.getInteractionTarget().getMarket() : null;
    }

    /** Adds the veteran to the bar, unless he is already there. */
    public static void arm() {
        PortsideBarData bar = PortsideBarData.getInstance();
        if (bar == null) return;
        for (PortsideBarEvent e : bar.getEvents()) if (e instanceof RwVeteranBarEvent) return;
        bar.addEvent(new RwVeteranBarEvent());
    }

    private static boolean anyTriTachyonPort() {
        for (MarketAPI m : Global.getSector().getEconomy().getMarketsCopy()) {
            if (Factions.TRITACHYON.equals(m.getFactionId()) && !m.isPlayerOwned() && !m.isHidden()) return true;
        }
        return false;
    }

    @Override
    public boolean isAlwaysShow() { return true; }

    /** Deliberately does not use the base check, which would pin the event to the first market it was shown at. */
    @Override
    public boolean shouldShowAtMarket(MarketAPI market) {
        if (market == null || market.isPlayerOwned() || RwStory.getStage() != RwStory.S_VETERAN) return false;
        boolean tt = Factions.TRITACHYON.equals(market.getFactionId());
        if (!missed()) return tt || !anyTriTachyonPort();
        if (market.getId().equals(RwStory.str(K_MISS))) return false;      // not the port that turned the player away
        return tt || triTachyonPorts() < 2;
    }

    @Override
    public void addPromptAndOption(InteractionDialogAPI dialog, Map<String, MemoryAPI> memoryMap) {
        super.addPromptAndOption(dialog, memoryMap);
        if (!missed()) {
            dialog.getTextPanel().addPara("A table of off-duty Tri-Tachyon staff is arguing over a game of cards, service "
                + "pins still on their collars.");
            dialog.getOptionPanel().addOption("Ask the card players about Project BRIDLE", this);
            return;
        }
        dialog.getTextPanel().addPara("An old man with a Tri-Tachyon service pin, worn almost smooth, is drinking alone "
            + "and watching the door.");
        dialog.getOptionPanel().addOption("Sit down with the old man", this);
    }

    @Override
    public void init(InteractionDialogAPI dialog, Map<String, MemoryAPI> memoryMap) {
        super.init(dialog, memoryMap);
        if (!missed()) {
            text.addPara("You ask the table about Project BRIDLE. The game stops. Four faces turn toward you, and none of "
                + "them are friendly.");
            text.addPara("\"Never heard of it,\" says the one holding the cards, too quickly. Somebody else laughs, the way "
                + "people laugh at a drunk who has wandered into the wrong bar.");
            text.addPara("On your way out, a woman with a junior pin catches your eye and shakes her head, very slightly. "
                + "\"Not here,\" she says, barely moving her lips. \"The old hands drink somewhere else. Try another of "
                + "our ports.\"");
            options.clearOptions();
            options.addOption("Leave", O_MISS_LEAVE);
            return;
        }
        text.addPara("He looks at you the way people look at weather coming in.");
        text.addPara("\"You've got the look,\" he says. \"Somebody opened a door they shouldn't have. Was it you?\"");
        options.clearOptions();
        options.addOption("\"What do you know about Project BRIDLE?\"", O_BRIDLE);
        options.addOption("\"I don't know what you mean.\"", O_DUNNO);
    }

    @Override
    public void optionSelected(String optionText, Object optionData) {
        if (O_MISS_LEAVE.equals(optionData)) {
            MarketAPI m = here();
            RwStory.setStr(K_MISS, m != null ? m.getId() : "unknown");
            done = true;
            PortsideBarData.getInstance().removeEvent(this);
            RwIntel.refresh();
            return;
        }
        if (O_DUNNO.equals(optionData)) {
            text.addPara("\"Sure you don't.\" He pushes the other chair out with his foot. \"Sit down anyway. I've been "
                + "waiting a long time to tell somebody, and you're the one who came.\"");
            options.clearOptions();
            options.addOption("Sit", O_SIT);
        } else if (O_BRIDLE.equals(optionData) || O_SIT.equals(optionData)) {
            text.addPara("\"I was a tech on it. A kid, really. I held the cable while they plugged them in.\" He turns "
                + "his glass slowly on the table. \"Most of them screamed. Zero-eleven didn't. She laughed. Said it "
                + "tickled. Said they were saying hello.\"");
            text.addPara("\"When the battlegroup went missing, the Directorate called it a fault in transit. I always "
                + "thought she just... walked them out. Like dogs off a lead.\" He drinks. \"Or they walked her. I "
                + "used to lie awake trying to work out which. Never could.\"");
            options.clearOptions();
            options.addOption("\"She's alive.\"", O_ALIVE);
            options.addOption("Say nothing", O_SILENT);
        } else if (O_ALIVE.equals(optionData) || O_SILENT.equals(optionData)) {
            if (O_ALIVE.equals(optionData)) {
                RwStory.setFlag(RwStory.K_TOLD_VET);
                text.addPara("He goes very still. Then he nods, slowly, as if you've confirmed a rumour about the weather.");
            } else {
                text.addPara("He watches your face for a long moment, and whatever he finds there seems to be enough.");
            }
            text.addPara("\"If she's alive, she isn't who she was. Nobody stays who they were with that many voices in "
                + "their head. The question was always which of them is doing the talking.\"");
            text.addPara("\"And if you found her, they'll find you. The Directive never closed that file. Recovery in "
                + "progress.\" He puts a few coins on the table, more than the drinks cost, and leaves without looking back.");
            options.clearOptions();
            options.addOption("Leave", O_LEAVE);
        } else if (O_LEAVE.equals(optionData)) {
            done = true;
            PortsideBarData.getInstance().removeEvent(this);
            if (RwStory.getStage() == RwStory.S_VETERAN) RwStory.setStage(RwStory.S_CONFRONT);
        }
    }

    @Override
    public boolean shouldRemoveEvent() {
        return done || RwStory.getStage() != RwStory.S_VETERAN;
    }
}
