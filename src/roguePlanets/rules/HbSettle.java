package roguePlanets.rules;

import java.util.List;
import java.util.Map;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.util.Misc.Token;

import roguePlanets.heldbreath.HbColony;
import roguePlanets.heldbreath.HbScenes;
import roguePlanets.heldbreath.HbStory;

/**
 * Rule command: HbSettle. "The Held Breath", Arrival (honest): after the Halcyon comes through, any uncolonised, fully
 * surveyed world offers "Bring the Halcyon's people here" until it is used (rules hb_settleOpt, hb_settleSel).
 *   HbSettle offer   adds the option if this world qualifies
 *   HbSettle open    hands the dialog to the settling scene
 */
public class HbSettle extends BaseCommandPlugin {
    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null || params.isEmpty()) return false;
        String what = params.get(0).getString(memoryMap);
        if ("offer".equals(what)) {
            if (HbStory.getStage() != HbStory.S_SETTLE) return false;
            if (!HbColony.eligible(dialog.getInteractionTarget())) return false;
            dialog.getOptionPanel().addOption("Bring the Halcyon's people here", "hb_settle");
            return true;
        }
        if ("open".equals(what)) return HbScenes.openSettle(dialog);
        return false;
    }
}
