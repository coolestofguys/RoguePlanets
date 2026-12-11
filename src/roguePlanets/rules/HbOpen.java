package roguePlanets.rules;

import java.util.List;
import java.util.Map;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.util.Misc.Token;

import roguePlanets.heldbreath.HbScenes;

/**
 * Rule command: HbOpen. Used by "The Held Breath" (rules hb_entityOpen and hb_quietComm). Hands the open dialog for the
 * Gate Authority tender or one of the story's fleets over to the story's own conversation.
 */
public class HbOpen extends BaseCommandPlugin {
    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null) return false;
        return HbScenes.open(dialog, dialog.getInteractionTarget());
    }
}
