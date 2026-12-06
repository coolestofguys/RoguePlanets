package roguePlanets.redwell;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.PlayerMarketTransaction;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.SubmarketAPI;
import com.fs.starfarer.api.campaign.listeners.ColonyInteractionListener;
import com.fs.starfarer.api.fleet.FleetMemberAPI;

/**
 * The Gentled can't be sold. Vanilla markets already refuse automated ships; only black markets take them, so if the
 * player sells it there, the sale is undone at once: the ship comes back to the fleet and the credits go back.
 * Registered as a transient listener by RwScript.
 */
public class RwGentledGuard implements ColonyInteractionListener {

    @Override
    public void reportPlayerMarketTransaction(PlayerMarketTransaction t) {
        if (t == null || t.getShipsSold() == null || t.getShipsSold().isEmpty()) return;
        String id = RwStory.str(RwScenes.K_GENTLED_ID);
        if (id.length() == 0) return;
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        SubmarketAPI sub = t.getSubmarket();
        if (player == null) return;
        for (PlayerMarketTransaction.ShipSaleInfo info : t.getShipsSold()) {
            FleetMemberAPI m = info.getMember();
            if (m == null || !id.equals(m.getId())) continue;
            if (sub != null && sub.getCargo() != null && sub.getCargo().getMothballedShips() != null) {
                sub.getCargo().getMothballedShips().removeFleetMember(m);
            }
            player.getFleetData().addFleetMember(m);
            player.getCargo().getCredits().subtract(info.getPrice());
            Global.getSector().getCampaignUI().addMessage("The buyer's crew won't go near the Gentled. Its lights came on "
                + "red while they were inspecting it. The sale is off, and the Gentled is back with your fleet.",
                RwStory.HANDLER_COLOR);
        }
    }

    @Override public void reportPlayerOpenedMarket(MarketAPI market) { }
    @Override public void reportPlayerClosedMarket(MarketAPI market) { }
    @Override public void reportPlayerOpenedMarketAndCargoUpdated(MarketAPI market) { }

    /** Called every frame by RwScript: makes sure one guard is listening. */
    static void ensure() {
        if (!Global.getSector().getListenerManager().hasListenerOfClass(RwGentledGuard.class)) {
            Global.getSector().getListenerManager().addListener(new RwGentledGuard(), true);
        }
    }
}
