package roguePlanets.first;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Items;
import com.fs.starfarer.api.impl.campaign.ids.Personalities;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import com.fs.starfarer.api.impl.campaign.ids.Skills;
import com.fs.starfarer.api.campaign.SpecialItemData;
import com.fs.starfarer.api.campaign.FleetAssignment;
import com.fs.starfarer.api.util.Misc;

/**
 * "The First", after the ending. Nothing announces any of this: the player only finds it by going back to the
 * Pathfinder Relay. What waits there depends on the ending.
 *
 *   truth   - the Corps has disbanded. The relay can be stripped once for Pathfinder tech, then the Envoy leaves for good.
 *   faith   - the Corps carries on. The Corps exchange: it buys survey data at a premium.
 *   witness - Pathfinder Oduya asks to join the player's fleet as an officer.
 */
public class FirstAfter {

    static final String K_SALVAGED = "$tf_relaySalvaged";
    static final String K_JOINED = "$tf_pfJoined";

    private static MemoryAPI mem() { return FirstStory.mem(); }

    private static TextPanelAPI text(FirstDialogue d) {
        return d.getDialog() == null ? null : d.getDialog().getTextPanel();
    }

    // ---------------------------------------------------------------- the relay, after the story

    static FirstDialogue relayScene() {
        String ending = FirstStory.getEnding();
        if ("truth".equals(ending)) return truthRelay();
        if ("faith".equals(ending)) return faithRelay();
        if ("witness".equals(ending)) return witnessRelay();
        FirstDialogue d = new FirstDialogue("r0", null);
        d.node("r0").showEntity().say("The relay's dish is still turning, transmitting into the dark.");
        return d;
    }

    /** The Corps is finished: the relay can be stripped once. */
    private static FirstDialogue truthRelay() {
        final FirstDialogue d = new FirstDialogue("r0", null);
        if (mem().getBoolean(K_SALVAGED)) {
            d.node("r0").showEntity()
                .say("The relay is dark and stripped to the frame. The dish has stopped turning.");
            return d;
        }
        d.node("r0").showEntity()
            .say("The relay is quiet. The dish has stopped turning, and the cryo bay doors stand open. Every pod is empty, "
                + "and the frost on the glass has long since melted.")
            .say("Somebody has left the hatches unsealed and the cargo racks unlocked. Pinned to the airlock is a hand-written "
                + "note in old Domain script. Your science officer translates it: TAKE WHAT IS USEFUL. WE ARE DONE BEING FIRST.");
        d.node("r0").choice("Strip the relay", "r1");
        d.node("r1")
            .say("Your crews work through the relay deck by deck. Most of it is older than anything in your own fleet, "
                + "patched and repatched for centuries, but the Corps kept its records and its tools in perfect order.")
            .afterLines(new Runnable() {
                public void run() {
                    mem().set(K_SALVAGED, true);
                    CargoAPI c = Global.getSector().getPlayerFleet().getCargo();
                    TextPanelAPI t = text(d);
                    // the Corps' own ships and their survey suite
                    addSpecial(c, t, new SpecialItemData(Items.SHIP_BP, "apogee"));
                    addSpecial(c, t, new SpecialItemData(Items.SHIP_BP, "shepherd"));
                    addSpecial(c, t, new SpecialItemData(Items.MODSPEC, "surveying_equipment"));
                    c.addCommodity(Commodities.HEAVY_MACHINERY, 40);
                    c.addFuel(300);
                    if (t != null) {
                        com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity.addCommodityGainText(Commodities.HEAVY_MACHINERY, 40, t);
                        com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity.addCommodityGainText(Commodities.FUEL, 300, t);
                    }
                    // and with nothing left to guard, the Envoy leaves for good
                    FirstEnvoy.leaveForGood();
                }
            });
        return d;
    }

    private static void addSpecial(CargoAPI c, TextPanelAPI t, SpecialItemData data) {
        try {
            if (Items.MODSPEC.equals(data.getId()) && Global.getSettings().getHullModSpec(data.getData()) == null) return;
            if (Items.SHIP_BP.equals(data.getId()) && Global.getSettings().getHullSpec(data.getData()) == null) return;
            c.addSpecial(data, 1);
            if (t != null) com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity.addItemGainText(data, 1, t);
        } catch (Throwable e) {
            Global.getLogger(FirstAfter.class).warn("The First: could not give " + data.getId() + " " + data.getData(), e);
        }
    }

    /** The Corps carries on: the Corps exchange, where they buy survey data at a premium. */
    private static FirstDialogue faithRelay() {
        final FirstDialogue d = new FirstDialogue("r0", null);
        d.node("r0").showEntity().person(FirstStory.getPathfinder())
            .say("The relay's dish is turning. Someone has bolted a trading hatch onto the cargo bay, and a hand-painted "
                + "sign above it reads CORPS EXCHANGE.")
            .pf("Surveyor. The Corps is busier than it's been in a century, and we've more charts to fill than hands to "
                + "fill them. We'll pay well for yours.");
        shopChoices(d, d.node("r0"));
        d.node("ok").say(new FirstDialogue.Text() {
            public String get() {
                return "You have " + Misc.getDGSCredits(Global.getSector().getPlayerFleet().getCargo().getCredits().get()) + ".";
            }
        });
        shopChoices(d, d.node("ok"));
        d.node("bye").pf("Good charts, surveyor.");
        return d;
    }

    /** Survey data sells here for a quarter more than its usual price. */
    public static final float SURVEY_PREMIUM = 1.25f;
    private static final String[] SURVEY = { Commodities.SURVEY_DATA_1, Commodities.SURVEY_DATA_2,
        Commodities.SURVEY_DATA_3, Commodities.SURVEY_DATA_4, Commodities.SURVEY_DATA_5 };

    private static float surveyValue(String id) {
        com.fs.starfarer.api.campaign.econ.CommoditySpecAPI spec = Global.getSettings().getCommoditySpec(id);
        if (spec == null) return 0f;
        float base = spec.getBasePrice();
        if (base <= 0f) base = spec.getUtility() * 1000f;
        return base * SURVEY_PREMIUM;
    }

    private static int surveyOffer() {
        CargoAPI c = Global.getSector().getPlayerFleet().getCargo();
        float total = 0f;
        for (String id : SURVEY) total += c.getCommodityQuantity(id) * surveyValue(id);
        return Math.round(total);
    }

    private static void shopChoices(final FirstDialogue d, FirstDialogue.Node n) {
        n.choice("Sell all your survey data", "ok")
            .enabledIf(new FirstDialogue.Check() {
                public boolean ok() { return surveyOffer() > 0; }
            }, "You have no survey data to sell.")
            .run(new Runnable() {
                public void run() {
                    int total = surveyOffer();
                    CargoAPI c = Global.getSector().getPlayerFleet().getCargo();
                    TextPanelAPI t = text(d);
                    for (String id : SURVEY) {
                        int q = Math.round(c.getCommodityQuantity(id));
                        if (q <= 0) continue;
                        c.removeCommodity(id, q);
                        if (t != null) com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity.addCommodityLossText(id, q, t);
                    }
                    c.getCredits().add(total);
                    if (t != null) com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity.addCreditsGainText(total, t);
                }
            });
        n.choice("Leave", "bye");
    }

    /** Pathfinder Oduya asks to come along. */
    private static FirstDialogue witnessRelay() {
        final FirstDialogue d = new FirstDialogue("r0", null);
        if (mem().getBoolean(K_JOINED)) {
            d.node("r0").showEntity().say("The relay's dish is still turning, transmitting into the dark.");
            return d;
        }
        d.node("r0").showEntity().person(FirstStory.getPathfinder())
            .say("The relay's dish is still turning. A single figure is waiting in the airlock, a kit bag at "
                + FirstStory.hisHer() + " feet.")
            .pf("Second suits me. It turns out I like it. But the Corps doesn't need me sitting here waiting for the next "
                + "first, and I'd rather see what you find.")
            .pf("You told me to come down and look. I'm asking if I can keep doing that. With you.");
        d.node("r0").choice("\"Welcome aboard, Pathfinder.\"", "r1");
        d.node("r0").choice("\"Not yet.\"", "r2");
        d.node("r1").pf("Then I'll leave a light on here for whoever comes next.")
            .afterLines(new Runnable() {
                public void run() { joinFleet(text(d)); }
            });
        d.node("r2").pf("Then I'll wait. I'm good at waiting.");
        return d;
    }

    private static void joinFleet(TextPanelAPI t) {
        if (mem().getBoolean(K_JOINED)) return;
        mem().set(K_JOINED, true);
        PersonAPI p = FirstStory.getPathfinder();
        // the Envoy goes home without its captain
        CampaignFleetAPI f = FirstEnvoy.getFleet();
        if (f != null && f.isAlive()) {
            PersonAPI stand = Global.getSector().getFaction(Factions.INDEPENDENT).createRandomPerson(FirstStory.random);
            stand.setFaction(Factions.NEUTRAL);
            f.setCommander(stand);
            if (f.getFlagship() != null) f.getFlagship().setCaptain(stand);
        }
        FirstEnvoy.leaveForGood();

        p.setFaction(Factions.PLAYER);
        p.setRankId(Ranks.SPACE_CAPTAIN);
        p.setPostId(Ranks.POST_OFFICER);
        p.setPersonality(Personalities.STEADY);
        p.getStats().setLevel(5);
        p.getStats().setSkillLevel(Skills.HELMSMANSHIP, 2);
        p.getStats().setSkillLevel(Skills.FIELD_MODULATION, 1);
        p.getStats().setSkillLevel(Skills.TARGET_ANALYSIS, 1);
        p.getStats().setSkillLevel(Skills.SYSTEMS_EXPERTISE, 1);
        p.getStats().setSkillLevel(Skills.COMBAT_ENDURANCE, 1);
        Global.getSector().getPlayerFleet().getFleetData().addOfficer(p);
        if (t != null) {
            t.setFontSmallInsignia();
            t.addParagraph(p.getNameString() + " has joined your fleet as an officer.", Misc.getPositiveHighlightColor());
            t.setFontInsignia();
        }
    }

}
