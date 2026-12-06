package roguePlanets.rules;

import java.util.List;
import java.util.Map;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.util.Misc.Token;

import roguePlanets.redwell.RwPortEpilogue;
import roguePlanets.redwell.RwStory;

/**
 * Rule command: RwIlseLeaves. Used by "The Red Well" (rule rw_ilseOffDo). After the Sever ending, at the next port:
 * shows Ilse, plays her walk-away paragraph and clears $rw_ilseAboard.
 */
public class RwIlseLeaves extends BaseCommandPlugin {
    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null) return false;
        try { dialog.getVisualPanel().showPersonInfo(RwStory.getHandler(), true); } catch (Throwable t) { }
        dialog.getTextPanel().addPara(RwPortEpilogue.line(), RwStory.HANDLER_COLOR);
        RwPortEpilogue.gone();
        return true;
    }
}
