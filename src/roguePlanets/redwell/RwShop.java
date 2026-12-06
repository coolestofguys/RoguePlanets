package roguePlanets.redwell;

import java.util.ArrayList;
import java.util.List;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.econ.CommoditySpecAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.fleet.FleetMemberType;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;

/**
 * The "shelter" ending's reward: Ilse sells the Remnant hulls the herd brings in, at a fair price (their buy value), and
 * buys AI cores from the player for CORE_BUY_MULT times the best turn-in rate of any base-game faction (in vanilla,
 * Tri-Tachyon's 3x, so 45,000 / 135,000 / 675,000 for gamma / beta / alpha): worth the trip out. The hull stock
 * is refreshed every RESTOCK_DAYS.
 *
 * She does not sell cores: buying above the turn-in rate and selling would be a money loop. Hulls cost their full
 * buy value, more than any market pays for them, so reselling is never a profit either.
 */
public class RwShop {

    public static final float RESTOCK_DAYS = 30f;
    public static final float CORE_BUY_MULT = 1.5f;   // she pays 1.5x the best base-game turn-in rate
    public static final float SHIP_MARKUP = 1f;       // hulls at a fair price: their buy value

    static final String K_STAMP = "$rw_shopStamp";
    static final String K_SHIPS = "$rw_shopShips";
    static final String[] CORES = {Commodities.GAMMA_CORE, Commodities.BETA_CORE, Commodities.ALPHA_CORE};

    // ---------------------------------------------------------------- stock

    @SuppressWarnings("unchecked")
    static List<String> shipStock() {
        Object o = RwStory.mem().get(K_SHIPS);
        if (o instanceof List) return (List<String>) o;
        List<String> l = new ArrayList<String>();
        RwStory.mem().set(K_SHIPS, l);
        return l;
    }

    /** New stock the first time, and every RESTOCK_DAYS after. */
    static void restockIfDue() {
        if (RwStory.mem().contains(K_STAMP) && !RwStory.waited(K_STAMP, RESTOCK_DAYS)) return;
        RwStory.stamp(K_STAMP);
        java.util.Random r = RwStory.random;

        WeightedRandomPicker<String> picker = new WeightedRandomPicker<String>(r);
        add(picker, "glimmer_Assault", 3f);
        add(picker, "lumen_Standard", 3f);
        add(picker, "fulgent_Assault", 2f);
        add(picker, "scintilla_Strike", 2f);
        add(picker, "brilliant_Standard", 1.5f);
        add(picker, "nova_Standard", 0.7f);
        add(picker, "apex_Standard", 0.7f);
        add(picker, "radiant_Standard", 0.4f);
        List<String> ships = shipStock();
        ships.clear();
        for (int i = 0; i < 3 && !picker.isEmpty(); i++) ships.add(picker.pickAndRemove());
    }

    private static void add(WeightedRandomPicker<String> p, String variant, float w) {
        if (Global.getSettings().doesVariantExist(variant)) p.add(variant, w);
    }

    // ---------------------------------------------------------------- prices

    /** The base game's factions (modded ones are left out of the turn-in comparison). */
    static final String[] BASE_GAME_FACTIONS = {Factions.HEGEMONY, Factions.PERSEAN, Factions.DIKTAT,
        Factions.TRITACHYON, Factions.LUDDIC_CHURCH, Factions.LUDDIC_PATH, Factions.INDEPENDENT, Factions.PIRATES,
        Factions.LIONS_GUARD, Factions.KOL};

    /** The best AI-core turn-in rate any base-game faction that buys cores offers (1 if none can be read). */
    static float bestTurnInMult() {
        float best = 0f;
        for (String id : BASE_GAME_FACTIONS) {
            FactionAPI f = Global.getSector().getFaction(id);
            if (f == null) continue;
            try {
                if (!f.getCustomBoolean("buysAICores")) continue;
                best = Math.max(best, f.getCustomFloat("AICoreValueMult"));
            } catch (Throwable t) { }
        }
        return best > 0f ? best : 1f;
    }

    private static int roundUp(float v, int step) { return (int) (Math.ceil(v / step) * step); }

    /** What she pays for one core. */
    static int coreBuyPrice(String id) {
        CommoditySpecAPI spec = Global.getSettings().getCommoditySpec(id);
        return Math.round(spec.getBasePrice() * bestTurnInMult() * CORE_BUY_MULT);
    }

    private static int playerHas(String id) {
        return (int) Global.getSector().getPlayerFleet().getCargo().getCommodityQuantity(id);
    }

    static FleetMemberAPI makeShip(String variant) {
        FleetMemberAPI m = Global.getFactory().createFleetMember(FleetMemberType.SHIP,
            Global.getSettings().getVariant(variant).clone());
        m.getRepairTracker().setCR(m.getRepairTracker().getMaxCR());
        return m;
    }

    static int shipPrice(String variant) {
        FleetMemberAPI m = makeShip(variant);
        float v = Math.max(m.getBaseBuyValue(), m.getBaseValue());
        v *= roguePlanets.SurvivalScaling.shipPriceMult(m.getHullSpec().getHullSize()); // Survival Mode ship prices (1 otherwise)
        return roundUp(v * SHIP_MARKUP, 1000);
    }

    private static float credits() {
        return Global.getSector().getPlayerFleet().getCargo().getCredits().get();
    }

    private static String aOrAn(String word) {
        return word.length() > 0 && "AEIOUaeiou".indexOf(word.charAt(0)) >= 0 ? "an" : "a";
    }

    private static String coreName(String id) { return Global.getSettings().getCommoditySpec(id).getName(); }

    // ---------------------------------------------------------------- the dialog

    /** Adds the shop to the Tether's menu in the "shelter" ending. Its nodes come back to hubId. */
    static void addToHub(RwDialogue d, RwDialogue.Node hub, String hubId) {
        restockIfDue();
        hub.choice("See what the herd has brought in", "shop");
        if (!d.node("shop").isEmpty()) return; // the shop's own nodes are built once per visit

        RwDialogue.Node shop = d.node("shop")
            .say("She leads you down to a cold hold near the bottom of the station. The quiet ones leave hulls here for her, "
                + "scrubbed clean and waiting. Along one wall there is a rack of empty core housings.")
            .say((RwDialogue.Text) () -> stockLine())
            .colored("Remnant hulls need the Automated Ships skill to field properly.", Misc.getGrayColor());
        buyChoices(d, shop, hubId);

        RwDialogue.Node again = d.node("shop2").showEntity().say((RwDialogue.Text) () -> stockLine());
        buyChoices(d, again, hubId);

        d.node("why_price")
            .ilse("They go to the herd. Every core you sell me is flying again inside a week.")
            .say("She glances at the empty housings along the wall.")
            .ilse("They always want more. More every year. I used to think they were hungry. Now I think they're "
                + "growing. I don't ask what into. They'd tell me, and then I'd know.")
            .choice("Next", "shop2").quiet();
    }

    private static String stockLine() {
        StringBuilder sb = new StringBuilder("In the hold today: ");
        List<String> parts = new ArrayList<String>();
        for (String v : shipStock()) {
            parts.add("a " + Global.getSettings().getVariant(v).getHullSpec().getHullName() + "-class hull");
        }
        if (parts.isEmpty()) return "The hold is empty. \"Come back in a few weeks,\" she says. \"They'll have "
            + "found more.\"";
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append(i == parts.size() - 1 ? " and " : ", ");
            sb.append(parts.get(i));
        }
        return sb.append(".").toString();
    }

    private static void buyChoices(RwDialogue d, RwDialogue.Node n, String hubId) {
        for (String id : CORES) {
            final String core = id;
            n.choice((RwDialogue.Text) () -> "Sell her your " + coreName(core) + "s (" + playerHas(core) + " x "
                    + Misc.getDGSCredits(coreBuyPrice(core)) + ")", "sold")
                .visibleIf(() -> playerHas(core) > 0)
                .run(() -> {
                    int qty = playerHas(core);
                    int pay = qty * coreBuyPrice(core);
                    CampaignFleetAPI p = Global.getSector().getPlayerFleet();
                    p.getCargo().removeCommodity(core, qty);
                    p.getCargo().getCredits().add(pay);
                    AddRemoveCommodity.addCommodityLossText(core, qty, d.getDialog().getTextPanel());
                    AddRemoveCommodity.addCreditsGainText(pay, d.getDialog().getTextPanel());
                });
        }
        for (int i = 0; i < 3; i++) {
            final int slot = i;
            n.choice((RwDialogue.Text) () -> slot < shipStock().size()
                    ? "Look at the " + Global.getSettings().getVariant(shipStock().get(slot)).getHullSpec().getHullName()
                        + "-class hull" : "", "ship" + slot)
                .visibleIf(() -> slot < shipStock().size());
            addShipNode(d, slot);
        }
        n.choice("\"What do you do with the cores?\"", "why_price").gray();
        n.choice("Back", hubId).quiet();
    }

    /** What she says at each berth, so the three hulls don't all get the same line. */
    private static final String[] SLOT_LINES = {
        "The hull sits in its berth, dark and clean. \"It flew with them a long time,\" she says. \"It'll fly with "
            + "you. Mostly.\"",
        "This one still has scoring along its flank, polished smooth but not filled. \"They brought it in themselves,\" "
            + "she says. \"Towed it the whole way. I didn't ask them to.\" She runs a hand along the scar. \"I think they "
            + "wanted it to go somewhere.\"",
        "The last berth is the coldest. The hull in it sits a little apart from the others, nose turned toward the "
            + "door. \"That one waits,\" she says. \"Every time I come down, it's facing whoever comes in. I don't know if "
            + "it's watching for a captain or just watching.\""
    };

    private static void addShipNode(RwDialogue d, int slot) {
        RwDialogue.Node s = d.node("ship" + slot);
        if (!s.isEmpty()) return;
        s.afterLines(() -> {
            if (slot < shipStock().size()) d.getDialog().getVisualPanel().showFleetMemberInfo(makeShip(shipStock().get(slot)));
        });
        s.say((RwDialogue.Text) () -> slot < shipStock().size() ? SLOT_LINES[slot] : "");
        s.choice((RwDialogue.Text) () -> slot < shipStock().size()
                ? "Buy it (" + Misc.getDGSCredits(shipPrice(shipStock().get(slot))) + ")" : "", "bought")
            .visibleIf(() -> slot < shipStock().size())
            .enabledIf(() -> slot < shipStock().size() && credits() >= shipPrice(shipStock().get(slot)),
                "You can't afford it.")
            .run(() -> {
                String v = shipStock().get(slot);
                int price = shipPrice(v);
                FleetMemberAPI m = makeShip(v);
                CampaignFleetAPI p = Global.getSector().getPlayerFleet();
                p.getCargo().getCredits().subtract(price);
                p.getFleetData().addFleetMember(m);
                m.getRepairTracker().setCR(m.getRepairTracker().getMaxCR());
                shipStock().remove(slot);
                AddRemoveCommodity.addCreditsLossText(price, d.getDialog().getTextPanel());
                AddRemoveCommodity.addFleetMemberGainText(m, d.getDialog().getTextPanel());
            });
        s.choice("Back", "shop2").quiet();
    }

    /** After a purchase, or a sale. */
    static void addBoughtNode(RwDialogue d) {
        d.node("sold").showEntity()
            .say("She lifts each core out of your crate herself and sets it in a housing along the wall, carefully, the way "
                + "you'd put something back where it belongs.")
            .choice("Next", "shop2").quiet();
        d.node("bought").showEntity()
            .say("She marks something off on a slate. She doesn't count the credits. You get the feeling she would know "
                + "if they were short.")
            .choice("Next", "shop2").quiet();
    }
}
