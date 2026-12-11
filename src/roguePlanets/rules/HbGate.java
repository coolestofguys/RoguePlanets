package roguePlanets.rules;

import java.util.List;
import java.util.Map;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.impl.campaign.rulecmd.FireAll;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.Misc.Token;

import roguePlanets.heldbreath.HbScenes;

/**
 * Rule command: HbGate. Used by "The Held Breath" at the held gate (rules hb_gateOpt, hb_gateTalk, hb_gateUseBlock,
 * hb_gateJanusBlock, hb_gateFlyBlock).
 *   HbGate offer   adds the story's option to the gate menu when the story has business there
 *   HbGate open    hands the dialog to the story's conversation
 *   HbGate refuse  the throat is occupied: no travel through this gate while the Halcyon is held in it
 *   HbGate fly     flying through the glowing throat: the crew won't
 */
public class HbGate extends BaseCommandPlugin {
    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null || params.isEmpty()) return false;
        String what = params.get(0).getString(memoryMap);
        if ("offer".equals(what)) {
            String label = HbScenes.gateOptionLabel();
            if (label == null) return false;
            dialog.getOptionPanel().addOption(label, "hb_gateTalk");
            return true;
        }
        if ("open".equals(what)) return HbScenes.openGate(dialog);
        if ("refuse".equals(what)) {
            dialog.getTextPanel().addPara("The gate does not answer. Its throat is occupied: something has been holding it "
                + "open since long before you were born, and it does not make room.", Misc.getHighlightColor());
            FireAll.fire(null, dialog, memoryMap, "PopulateGateOptions");
            return true;
        }
        if ("fly".equals(what)) {
            dialog.getTextPanel().addPara("Your helm officer lines up on the throat, then stops and turns to you. \"With respect, "
                + "Captain. There's something in there. I'm not flying through it.\"");
            FireAll.fire(null, dialog, memoryMap, "PopulateGateOptions");
            return true;
        }
        return false;
    }

}
