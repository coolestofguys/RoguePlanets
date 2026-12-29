package roguePlanets.heldbreath;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.BattleAPI;
import com.fs.starfarer.api.campaign.InteractionDialogPlugin;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.combat.EngagementResultAPI;
import com.fs.starfarer.api.impl.campaign.FleetInteractionDialogPluginImpl;
import com.fs.starfarer.api.util.Misc;

/**
 * The Held Breath's own small conversation engine (a copy of the Red Well's, kept apart so the storylines share no code). A set of nodes, each with some lines
 * and some options. An option can run an action and move to another node; an option leading nowhere ends the talk.
 * A node with no options shows a single "Leave" (or "Cut the comm link") button.
 */
public class HbDialogue implements InteractionDialogPlugin {

    private static final String LEAVE = "__hb_leave";

    public interface Text { String get(); }
    public interface Check { boolean ok(); }

    public static class Choice {
        String text;
        Text textFn;
        String next;
        Runnable action;
        Check enabled;
        Check visible;
        String disabledTip;
        boolean gray, quiet, noTail;
        Node owner;

        /** The label as shown now. */
        String label() { return textFn != null ? textFn.get() : text; }

        /** Adds another choice to the same node, so choices can be chained. */
        public Choice choice(String text, String next) { return owner.choice(text, next); }

        public Choice run(Runnable r) { this.action = r; return this; }
        /** Printed in faint grey, as an action rather than speech. */
        public Choice gray() { this.gray = true; return this; }
        /** Ends the talk at once, even if a tail is waiting (the player is being moved, say). */
        public Choice noTail() { this.noTail = true; return this; }
        /** Nothing is printed when it is chosen. */
        public Choice quiet() { this.quiet = true; return this; }
        /** Not shown at all unless the check passes. */
        public Choice visibleIf(Check c) { this.visible = c; return this; }
        /** Greyed out (with a tooltip) unless the check passes. */
        public Choice enabledIf(Check c, String tooltip) { this.enabled = c; this.disabledTip = tooltip; return this; }
    }

    public static class Node {
        final List<Object[]> lines = new ArrayList<Object[]>(); // {kind, text or Text, colour}
        final List<Choice> choices = new ArrayList<Choice>();
        PersonAPI person, second;
        CampaignFleetAPI fleet;
        boolean showEntity;
        com.fs.starfarer.api.campaign.PlanetAPI planet;
        Runnable onEnter, afterLines;
        String illustration;
        HbDialogue owner;

        /** Plain narration, in grey. */
        public Node say(String text) { lines.add(new Object[] {"say", text, null}); return this; }
        /**
         * The scene's arrival line. If something else already happened first this visit (something earlier in the same visit), the bridge is shown instead, so the player doesn't arrive twice. A null bridge shows nothing.
         */
        public Node arrival(String full, String bridge) {
            Text t = () -> (owner != null && owner.arrived) ? bridge : full;
            lines.add(new Object[] {"say", t, null});
            return this;
        }
        /** Narration worked out when the node is shown. */
        public Node say(Text t) { lines.add(new Object[] {"say", t, null}); return this; }
        /** A spoken line:  Label: "text"  in the given colour. */
        public Node voice(String label, String text, Color c) {
            lines.add(new Object[] {"voice", label + ": \"" + text + "\"", c});
            return this;
        }
        /** Captain Marcus Vey, over the gate channel. */
        public Node vey(String text) { return voice("Captain Vey", text, HbStory.VEY_COLOR); }
        /** Captain Vey, a line worked out when it is shown. */
        public Node vey(Text text) { return voice("Captain Vey", text, HbStory.VEY_COLOR); }
        /** Teodor Lusk, the Gate Authority engineer. */
        public Node lusk(String text) { return voice("Teodor Lusk", text, HbStory.LUSK_COLOR); }
        /** Auditor Casimir Rhee of the Hegemony. */
        public Node rhee(String text) { return voice("Auditor Rhee", text, HbStory.RHEE_COLOR); }
        /** Hold-fast Ferrier, the Path's preacher-captain at the gate. */
        public Node ferrier(String text) { return voice("Hold-fast Ferrier", text, HbStory.PATH_COLOR); }
        /** Wenna Daley, the passenger with the letter. */
        public Node wenna(String text) { return voice("Wenna Daley", text, HbStory.PASSENGER_COLOR); }
        /** Any other passenger or crew member aboard the Halcyon. */
        public Node passenger(String label, String text) { return voice(label, text, HbStory.PASSENGER_COLOR); }
        /** A spoken line worked out when it is shown. */
        public Node voice(String label, Text text, Color c) {
            Text t = () -> label + ": \"" + text.get() + "\"";
            lines.add(new Object[] {"say", t, c});
            return this;
        }
        /** Shows one of the game's illustrations (category "illustrations"). */
        public Node illustration(String id) { this.illustration = id; return this; }
        /** A line in a given colour (the game's own "You're being hailed" line, for instance). */
        public Node colored(String text, Color c) { lines.add(new Object[] {"say", text, c}); return this; }
        /** Runs when the node is entered, before its lines are drawn. */
        public Node onEnter(Runnable r) { this.onEnter = r; return this; }
        /** Runs after the node's lines are drawn (rewards, so their gain text comes last). */
        public Node afterLines(Runnable r) { this.afterLines = r; return this; }
        /** Adds to whatever already runs after the lines, instead of replacing it. */
        public Node alsoAfterLines(Runnable r) {
            Runnable prev = afterLines;
            afterLines = prev == null ? r : () -> { prev.run(); r.run(); };
            return this;
        }
        public Node person(PersonAPI p) { this.person = p; return this; }
        /** A second portrait beside the first, for a scene between two people. */
        public Node secondPerson(PersonAPI p) { this.second = p; return this; }
        public Node fleetInfo(CampaignFleetAPI f) { this.fleet = f; return this; }
        /** Shows a planet's picture. */
        public Node showPlanet(com.fs.starfarer.api.campaign.PlanetAPI p) { this.planet = p; return this; }
        /** Shows the interaction target's own picture. */
        public Node showEntity() { this.showEntity = true; return this; }

        /** A choice whose label is worked out when it is shown. */
        public Choice choice(Text text, String next) {
            Choice c = choice("", next);
            c.textFn = text;
            return c;
        }

        /** True until anything has been added. */
        public boolean isEmpty() { return lines.isEmpty() && choices.isEmpty() && afterLines == null; }

        public Choice choice(String text, String next) {
            Choice c = new Choice();
            c.text = text;
            c.next = next;
            c.owner = this;
            choices.add(c);
            return c;
        }
    }

    private final Map<String, Node> nodes = new HashMap<String, Node>();
    private String startId;
    private final String leaveText;
    private InteractionDialogAPI dialog;
    private Runnable onEnd;
    private boolean arrived;
    private String tail;
    private Check tailIf;

    /**
     * A node shown when the conversation would otherwise end (by "Leave" or a choice leading nowhere), if the check
     * still passes then. Shown at most once.
     */
    public void setTail(String id, Check when) { this.tail = id; this.tailIf = when; }

    private boolean tryTail() {
        if (tail == null) return false;
        String t = tail;
        tail = null;
        if (tailIf != null && !tailIf.ok()) return false;
        enter(t);
        return true;
    }

    /** Something was shown before the scene's own start, so its arrival lines give way to their bridges. */
    public void setArrived(boolean a) { this.arrived = a; }

    public HbDialogue(String startId, String leaveText) {
        this.startId = startId;
        this.leaveText = leaveText == null ? "Leave" : leaveText;
    }

    public Node node(String id) {
        Node n = nodes.get(id);
        if (n == null) {
            n = new Node();
            n.owner = this;
            nodes.put(id, n);
        }
        return n;
    }

    /** Starts somewhere other than the first node (used when the game has already shown the hail). */
    public HbDialogue startAt(String id) { this.startId = id; return this; }

    /** The node the conversation opens on. */
    public String getStartId() { return startId; }

    /** Runs when the conversation ends, whichever way it ends. */
    public HbDialogue onEnd(Runnable r) { this.onEnd = r; return this; }

    /** Adds to whatever already runs when the conversation ends, after it. */
    public HbDialogue alsoOnEnd(Runnable r) {
        Runnable prev = onEnd;
        onEnd = prev == null ? r : () -> { prev.run(); r.run(); };
        return this;
    }

    public InteractionDialogAPI getDialog() { return dialog; }

    /** Opens the conversation on its own (not from a rule), with the given entity as the target. */
    public boolean show(SectorEntityToken target) {
        return Global.getSector().getCampaignUI().showInteractionDialog(this, target);
    }

    /** Replaces whatever plugin the open dialog has (an entity's or a fleet encounter's) with this conversation. */
    public void takeOver(InteractionDialogAPI dialog) {
        dialog.setPlugin(this);
        init(dialog);
    }

    private boolean handedOff;

    /**
     * Ends this conversation and hands the open dialog to the game's own fleet encounter, straight to the engagement.
     * setup runs after the comm-link encounter is closed: it sets up the battle and returns a fleet in it to target.
     * If that fleet is already in a battle, the game joins the player to the side that isn't hostile to them.
     */
    public void handToBattle(java.util.function.Supplier<CampaignFleetAPI> setup) {
        handedOff = true;
        if (onEnd != null) {
            Runnable r = onEnd;
            onEnd = null;
            r.run();
        }
        endFleetEncounter();
        CampaignFleetAPI target = setup.get();
        if (target == null || !target.isAlive()) { dialog.dismiss(); return; }
        dialog.setInteractionTarget(target);
        FleetInteractionDialogPluginImpl.FIDConfig config = new FleetInteractionDialogPluginImpl.FIDConfig();
        config.straightToEngage = true;
        config.showWarningDialogWhenNotHostile = false;
        config.showCommLinkOption = false;
        FleetInteractionDialogPluginImpl plugin = new NoGoingBack(config);
        dialog.setPlugin(plugin);
        plugin.init(dialog);
    }

    /**
     * The game's own fleet encounter, minus "Go back": vanilla offers it for any battle already in progress, and here it
     * would just walk the player out of a fight they chose to start.
     */
    static class NoGoingBack extends FleetInteractionDialogPluginImpl {
        NoGoingBack(FIDConfig config) { super(config); }

        @Override
        protected void updatePreCombat() {
            super.updatePreCombat();
            if (options != null && options.hasOption(OptionId.GO_TO_MAIN)) options.removeOption(OptionId.GO_TO_MAIN);
        }
    }

    private void finish() {
        if (onEnd != null) {
            Runnable r = onEnd;
            onEnd = null;
            r.run();
        }
        endFleetEncounter();
        dialog.dismiss();
    }

    /**
     * Clicking on a story fleet starts a fleet encounter, and the game puts both fleets into a battle object before this
     * conversation takes over. The encounter would normally close that battle when it ends; since it never gets the
     * chance, close it here (as "nobody fought"), or the two fleets stay locked in battle and get auto-resolved.
     */
    private void endFleetEncounter() {
        try {
            CampaignFleetAPI player = Global.getSector().getPlayerFleet();
            BattleAPI b = player == null ? null : player.getBattle();
            if (b == null || b.isDone()) return;
            b.leave(player, false);
            b.finish(BattleAPI.BattleSide.NO_JOIN, false);
            player.getFleetData().setSyncNeeded();
            player.getFleetData().syncIfNeeded();
        } catch (Throwable t) {
            Global.getLogger(HbDialogue.class).warn("The Held Breath: could not close the fleet encounter", t);
        }
    }

    // Options stay greyed out for a moment, so a stray 1/2/3 keypress cannot pick an answer (as in the other storylines).
    private static final float FIRST_LOCK_SECONDS = 1.5f;
    private static final float NEXT_LOCK_SECONDS = 0.6f;
    private float lockTimer = 0f;
    private boolean firstNode = true;
    private final List<Object> lockedData = new ArrayList<Object>();

    @Override
    public void init(InteractionDialogAPI dialog) {
        this.dialog = dialog;
        dialog.setBackgroundDimAmount(0.4f);
        enter(startId);
    }

    private void enter(String id) {
        Node n = nodes.get(id);
        if (n == null) { finish(); return; }
        if (n.onEnter != null) n.onEnter.run();

        if (n.fleet != null && n.fleet.isAlive() && Global.getSector().getPlayerFleet() != null) {
            dialog.getVisualPanel().showFleetInfo(n.fleet.getName(), n.fleet, "Your fleet", Global.getSector().getPlayerFleet());
        } else if (n.person != null) {
            dialog.getVisualPanel().showPersonInfo(n.person, true);
            if (n.second != null) dialog.getVisualPanel().showSecondPerson(n.second);
            else dialog.getVisualPanel().hideSecondPerson();
        } else if (n.planet != null && n.planet.isAlive()) {
            dialog.getVisualPanel().showPlanetInfo(n.planet);
        } else if (n.illustration != null) {
            try {
                dialog.getVisualPanel().showImageVisual(new com.fs.starfarer.api.InteractionDialogImageVisual(
                    Global.getSettings().getSpriteName("illustrations", n.illustration), 480, 300));
            } catch (Throwable t) { }
        } else if (n.showEntity) {
            SectorEntityToken t = dialog.getInteractionTarget();
            if (t != null && t.getCustomInteractionDialogImageVisual() != null) {
                dialog.getVisualPanel().showImageVisual(t.getCustomInteractionDialogImageVisual());
            }
        }

        for (Object[] line : n.lines) {
            String text = line[1] instanceof Text ? ((Text) line[1]).get() : (String) line[1];
            Color c = (Color) line[2];
            if (text == null || text.length() == 0) continue;
            dialog.getTextPanel().addParagraph(text, c != null ? c : Misc.getTextColor());
        }
        if (n.afterLines != null) n.afterLines.run();

        dialog.getOptionPanel().clearOptions();
        lockedData.clear();
        for (Choice c : n.choices) {
            if (c.visible != null && !c.visible.ok()) continue;
            dialog.getOptionPanel().addOption(c.label(), c);
            lockedData.add(c);
        }
        if (lockedData.isEmpty()) {
            dialog.getOptionPanel().addOption(leaveText, LEAVE);
            dialog.setOptionOnEscape(leaveText, LEAVE);
            lockedData.add(LEAVE);
        }
        for (Object data : lockedData) dialog.getOptionPanel().setEnabled(data, false);
        lockTimer = firstNode ? FIRST_LOCK_SECONDS : NEXT_LOCK_SECONDS;
        firstNode = false;
    }

    private void unlock() {
        for (Object data : lockedData) {
            boolean on = true;
            if (data instanceof Choice) {
                Choice c = (Choice) data;
                if (c.enabled != null && !c.enabled.ok()) {
                    on = false;
                    if (c.disabledTip != null) dialog.getOptionPanel().setTooltip(c, c.disabledTip);
                }
            }
            dialog.getOptionPanel().setEnabled(data, on);
        }
        lockedData.clear();
    }

    @Override
    public void optionSelected(String optionText, Object optionData) {
        if (lockTimer > 0f || optionData == null) return;
        if (LEAVE.equals(optionData)) {
            if (!tryTail()) finish();
            return;
        }
        if (!(optionData instanceof Choice)) return;
        Choice c = (Choice) optionData;
        if (c.enabled != null && !c.enabled.ok()) return;
        if (!c.quiet) dialog.getTextPanel().addParagraph(c.label(), c.gray ? Misc.getGrayColor() : Misc.getBasePlayerColor());
        if (c.action != null) c.action.run();
        if (handedOff) return;
        if (c.next == null) { if (c.noTail || !tryTail()) finish(); }
        else enter(c.next);
    }

    @Override
    public void advance(float amount) {
        if (lockTimer <= 0f) return;
        lockTimer -= amount;
        if (lockTimer <= 0f) {
            lockTimer = 0f;
            unlock();
        }
    }

    @Override public void optionMousedOver(String optionText, Object optionData) { }
    @Override public void backFromEngagement(EngagementResultAPI battleResult) { }
    @Override public Object getContext() { return null; }
    @Override public Map<String, MemoryAPI> getMemoryMap() { return roguePlanets.DialogMemory.create(); }
}
