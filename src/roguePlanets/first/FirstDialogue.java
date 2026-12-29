package roguePlanets.first;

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
import com.fs.starfarer.api.util.Misc;

/**
 * The First's own small conversation engine (kept apart from the Afterlight's). A set of nodes, each with some lines
 * and some options. An option can run an action and move to another node; an option leading nowhere ends the talk.
 * A node with no options shows a single "Leave" (or "Cut the comm link") button.
 */
public class FirstDialogue implements InteractionDialogPlugin {

    private static final String LEAVE = "__tf_leave";

    public interface Text { String get(); }
    public interface Check { boolean ok(); }

    public static class Choice {
        String text;
        String next;
        Runnable action;
        Check enabled;
        String disabledTip;
        boolean gray, quiet;

        public Choice run(Runnable r) { this.action = r; return this; }
        /** Printed in faint grey, as an action rather than speech. */
        public Choice gray() { this.gray = true; return this; }
        /** Nothing is printed when it is chosen. */
        public Choice quiet() { this.quiet = true; return this; }
        /** Greyed out (with a tooltip) unless the check passes. */
        public Choice enabledIf(Check c, String tooltip) { this.enabled = c; this.disabledTip = tooltip; return this; }
    }

    public static class Node {
        final List<Object[]> lines = new ArrayList<Object[]>(); // {kind, text or Text, colour}
        final List<Choice> choices = new ArrayList<Choice>();
        PersonAPI person;
        CampaignFleetAPI fleet;
        boolean showEntity;
        com.fs.starfarer.api.campaign.PlanetAPI planet;
        Runnable onEnter, afterLines;

        /** Plain narration, in grey. */
        public Node say(String text) { lines.add(new Object[] {"say", text, null}); return this; }
        /** Narration worked out when the node is shown. */
        public Node say(Text t) { lines.add(new Object[] {"say", t, null}); return this; }
        /** A spoken line:  Label: "text"  in the given colour. */
        public Node voice(String label, String text, Color c) {
            lines.add(new Object[] {"voice", label + ": \"" + text + "\"", c});
            return this;
        }
        /** The Pathfinder speaks. */
        public Node pf(String text) { return voice(FirstStory.pfName(), text, FirstStory.PATHFINDER_COLOR); }
        /** A line in a given colour (the game's own "You're being hailed" line, for instance). */
        public Node colored(String text, Color c) { lines.add(new Object[] {"say", text, c}); return this; }
        /** Runs when the node is entered, before its lines are drawn. */
        public Node onEnter(Runnable r) { this.onEnter = r; return this; }
        /** Runs after the node's lines are drawn (rewards, so their gain text comes last). */
        public Node afterLines(Runnable r) { this.afterLines = r; return this; }
        public Node person(PersonAPI p) { this.person = p; return this; }
        public Node fleetInfo(CampaignFleetAPI f) { this.fleet = f; return this; }
        /** Shows a planet's picture. */
        public Node showPlanet(com.fs.starfarer.api.campaign.PlanetAPI p) { this.planet = p; return this; }
        /** Shows the interaction target's own picture. */
        public Node showEntity() { this.showEntity = true; return this; }

        public Choice choice(String text, String next) {
            Choice c = new Choice();
            c.text = text;
            c.next = next;
            choices.add(c);
            return c;
        }
    }

    private final Map<String, Node> nodes = new HashMap<String, Node>();
    private String startId;
    private final String leaveText;
    private InteractionDialogAPI dialog;
    private Runnable onEnd;

    public FirstDialogue(String startId, String leaveText) {
        this.startId = startId;
        this.leaveText = leaveText == null ? "Leave" : leaveText;
    }

    public Node node(String id) {
        Node n = nodes.get(id);
        if (n == null) {
            n = new Node();
            nodes.put(id, n);
        }
        return n;
    }

    /** Starts somewhere other than the first node (used when the game has already shown the hail). */
    public FirstDialogue startAt(String id) { this.startId = id; return this; }

    /** Runs when the conversation ends, whichever way it ends. */
    public FirstDialogue onEnd(Runnable r) { this.onEnd = r; return this; }

    public InteractionDialogAPI getDialog() { return dialog; }

    /** Replaces whatever plugin the open dialog has (an entity's or a fleet encounter's) with this conversation. */
    public void takeOver(InteractionDialogAPI dialog) {
        dialog.setPlugin(this);
        init(dialog);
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
     * Clicking on the Envoy starts a fleet encounter, and the game puts both fleets into a battle object before this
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
            Global.getLogger(FirstDialogue.class).warn("The First: could not close the fleet encounter", t);
        }
    }

    // Options stay greyed out for a moment, so a stray 1/2/3 keypress cannot pick an answer (as in the Afterlight's).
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
        } else if (n.planet != null && n.planet.isAlive()) {
            dialog.getVisualPanel().showPlanetInfo(n.planet);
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
        if (n.choices.isEmpty()) {
            dialog.getOptionPanel().addOption(leaveText, LEAVE);
            dialog.setOptionOnEscape(leaveText, LEAVE);
            lockedData.add(LEAVE);
        } else {
            for (Choice c : n.choices) {
                dialog.getOptionPanel().addOption(c.text, c);
                lockedData.add(c);
            }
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
            finish();
            return;
        }
        if (!(optionData instanceof Choice)) return;
        Choice c = (Choice) optionData;
        if (c.enabled != null && !c.enabled.ok()) return;
        if (!c.quiet) dialog.getTextPanel().addParagraph(c.text, c.gray ? Misc.getGrayColor() : Misc.getBasePlayerColor());
        if (c.action != null) c.action.run();
        if (c.next == null) finish();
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
