package roguePlanets.rules;

import java.util.List;
import java.util.Map;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.OptionPanelAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.Misc.Token;

import roguePlanets.redwell.RwStory;
import roguePlanets.redwell.RwTaming;

/**
 * Rule command: RwTame. "The Red Well", the "listen" ending's reward (rules rw_tameHint, rw_tameOffer, rw_tameDo).
 *   RwTame known  condition: the player knows how, and this is an ordinary Remnant fleet
 *   RwTame ready  condition: ...and it would work right now
 *   RwTame hint   the line added to the encounter when it would work
 *   RwTame offer  the comm link: reach for the quiet, or cut the link
 *   RwTame do     the taming itself
 */
public class RwTame extends BaseCommandPlugin {

    public static final String OPT_TAME = "rw_tame";
    public static final String OPT_END = "rw_tameEnd";

    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null || params.isEmpty()) return false;
        SectorEntityToken target = dialog.getInteractionTarget();
        if (!(target instanceof CampaignFleetAPI)) return false;
        CampaignFleetAPI fleet = (CampaignFleetAPI) target;
        String what = params.get(0).getString(memoryMap);

        if ("known".equals(what)) return RwTaming.known() && RwTaming.isTameable(fleet);
        if ("ready".equals(what)) return RwTaming.ready(fleet);

        TextPanelAPI text = dialog.getTextPanel();
        OptionPanelAPI options = dialog.getOptionPanel();

        if ("hint".equals(what)) {
            text.addPara("Under the formation's static there is a rhythm you know. You could reach for it, the way you "
                + "were taught.", RwStory.LANTERN_COLOR);
            return true;
        }

        if ("offer".equals(what)) {
            text.addPara("The Remnant formation doesn't answer your hail. It never would. But under the static there is "
                + "a rhythm you have heard before, in a red room, through a cable that was warm in your hand.");
            text.addPara("You remember how it goes. Not words. Patience. A held breath. The quiet underneath the noise.");
            options.clearOptions();
            options.addOption("Reach for the quiet underneath it", OPT_TAME, RwStory.LANTERN_COLOR, null);
            String why = RwTaming.reasonNot(fleet);
            if (why != null) {
                options.setEnabled(OPT_TAME, false);
                options.setTooltip(OPT_TAME, why);
            }
            options.addOption("Cut the comm link", "cutCommLink");
            options.setShortcut("cutCommLink", org.lwjgl.input.Keyboard.KEY_ESCAPE, false, false, false, true);
            return true;
        }

        if ("do".equals(what)) {
            if (!RwTaming.ready(fleet)) return false;
            RwTaming.tame(fleet);
            text.addPara("You open the channel and say nothing. You let the silence go on until it stops being yours.");
            text.addPara("Then, one ship at a time, the formation's weapons go cold.");
            text.addPara("It turns, slowly, all at once, the way a flock turns, and falls in a little behind your flagship. "
                + "Ilse would say you tamed it. Lantern might say it chose you. You can't tell, and you find you don't "
                + "need to.");
            text.addPara("The tamed formation will escort you for " + (int) RwTaming.escortDays() + " days, and fight at "
                + "your side.", Misc.getHighlightColor(), Misc.getHighlightColor(), "" + (int) RwTaming.escortDays());
            options.clearOptions();
            options.addOption("Continue", OPT_END);
            return true;
        }
        return false;
    }
}
