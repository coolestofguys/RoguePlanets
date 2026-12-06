package roguePlanets.rules;

import java.util.List;
import java.util.Map;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.util.Misc.Token;

import roguePlanets.first.FirstScenes;

/**
 * Rule command: TfOpen. Used by "The First" (rules tf_entityOpen and tf_envoyOpen). Hands the open dialog for a
 * Primacy Marker, the Pathfinder Relay, the unknown marker or the Pathfinder Envoy over to the story's own conversation.
 */
public class TfOpen extends BaseCommandPlugin {
    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null) return false;
        return FirstScenes.open(dialog, dialog.getInteractionTarget());
    }
}
