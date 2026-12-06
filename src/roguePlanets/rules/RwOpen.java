package roguePlanets.rules;

import java.util.List;
import java.util.Map;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.util.Misc.Token;

import roguePlanets.redwell.RwScenes;

/**
 * Rule command: RwOpen. Used by "The Red Well" (rules rw_entityOpen and rw_quietComm). Hands the open dialog for the
 * Tether, the Tri-Tachyon derelict or one of the story's fleets over to the story's own conversation.
 */
public class RwOpen extends BaseCommandPlugin {
    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null) return false;
        return RwScenes.open(dialog, dialog.getInteractionTarget());
    }
}
