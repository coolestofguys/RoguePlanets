package roguePlanets.rules;

import java.util.List;
import java.util.Map;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.util.Misc.Token;

import roguePlanets.heldbreath.HbColony;

/**
 * Rule command: HbLusk. "The Held Breath": Teodor Lusk, stand-in administrator of the Halcyon's colony. Like the Trash
 * King's call-back (RpKingOffer / RpKingRestore), but with no time limit (rules hb_luskOpt, hb_luskRestore).
 *   HbLusk offer    adds "Ask Teodor Lusk to take the chair again" while he is out of it
 *   HbLusk restore  puts him back in the chair
 */
public class HbLusk extends BaseCommandPlugin {
    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null || params.isEmpty()) return false;
        SectorEntityToken target = dialog.getInteractionTarget();
        if (target == null || target.getMarket() == null) return false;
        String what = params.get(0).getString(memoryMap);
        if ("offer".equals(what)) {
            if (!HbColony.canAskBack(target.getMarket())) return false;
            dialog.getOptionPanel().addOption("Ask Teodor Lusk to take the administrator's chair again", "hbLuskRestore");
            return false;
        }
        if ("restore".equals(what)) return HbColony.reinstate(target.getMarket());
        return false;
    }
}
