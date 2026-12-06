package roguePlanets.redwell;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.CoreInteractionListener;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.impl.campaign.procgen.SalvageEntityGenDataSpec;
import com.fs.starfarer.api.impl.campaign.procgen.SalvageEntityGenDataSpec.DropData;
import com.fs.starfarer.api.impl.campaign.procgen.themes.SalvageEntityGeneratorOld;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.SalvageEntity;

/**
 * Salvage for the story's places, made by the game's own salvage generator and shown on the normal loot screen.
 *
 *   The Tri-Tachyon derelict: exactly what a vanilla research station drops ("station_research": basic goods worth
 *   8,000, plus random weapons, hullmods, rare blueprints and a small chance of a colony item).
 *   The BRIDLE field station: decent, a step below that, with no colony items (basic goods worth 6,000, plus random
 *   weapons, hullmods, a chance of gamma or beta cores, and some extended commodities).
 *
 * The player's rare-item salvage bonuses apply, as they do in vanilla. Each place can be salvaged once.
 */
public class RwLoot {

    public static final String K_DERELICT_SALVAGED = "$rw_derelictSalvaged";
    public static final String K_STATION_SALVAGED = "$rw_stationSalvaged";

    private static DropData drop(String group, int chances, int value) {
        DropData d = new DropData();
        d.group = group;
        d.chances = chances;
        d.value = value;
        return d;
    }

    /** The derelict: a vanilla research station's drops. */
    static CargoAPI derelictLoot() {
        List<DropData> value = new ArrayList<DropData>();
        List<DropData> random = new ArrayList<DropData>();
        try {
            SalvageEntityGenDataSpec spec = SalvageEntityGeneratorOld.getSalvageSpec("station_research");
            value.addAll(spec.getDropValue());
            random.addAll(spec.getDropRandom());
        } catch (Throwable t) {
            // the same table, written out, in case the spec can't be read
            value.add(drop("basic", -1, 8000));
            random.add(drop("weapons2", 20, -1));
            random.add(drop("any_hullmod_high", 5, -1));
            random.add(drop("blueprints_low", 10, -1));
            random.add(drop("rare_tech_low", 2, -1));
            random.add(drop("package_bp", 2, -1));
        }
        return generate(value, random);
    }

    /**
     * Kessane's blacksite, stripped after he is executed: basic goods, a few weapons and hullmods, 2 gamma cores and a
     * beta, and one ship blueprint worth about 100,000 (one the player doesn't know yet, if possible). Never a colony
     * item.
     */
    static CargoAPI blacksiteLoot() {
        List<DropData> value = new ArrayList<DropData>();
        List<DropData> random = new ArrayList<DropData>();
        value.add(drop("basic", -1, 5000));
        random.add(drop("weapons2", 8, -1));
        random.add(drop("any_hullmod_high", 2, -1));
        CargoAPI loot = generate(value, random);
        loot.addCommodity(com.fs.starfarer.api.impl.campaign.ids.Commodities.GAMMA_CORE, 2);
        loot.addCommodity(com.fs.starfarer.api.impl.campaign.ids.Commodities.BETA_CORE, 1);
        String bp = blueprintHull();
        if (bp != null) loot.addSpecial(new com.fs.starfarer.api.campaign.SpecialItemData("ship_bp", bp), 1);
        return loot;
    }

    /** Blueprints worth about 100,000 (size base + half the hull's value): Fury, Apogee, Champion, Eagle. */
    private static final String[] BLACKSITE_BLUEPRINTS = {"fury", "apogee", "champion", "eagle"};

    private static String blueprintHull() {
        com.fs.starfarer.api.util.WeightedRandomPicker<String> unknown =
            new com.fs.starfarer.api.util.WeightedRandomPicker<String>(RwStory.random);
        com.fs.starfarer.api.util.WeightedRandomPicker<String> any =
            new com.fs.starfarer.api.util.WeightedRandomPicker<String>(RwStory.random);
        for (String id : BLACKSITE_BLUEPRINTS) {
            try {
                if (Global.getSettings().getHullSpec(id) == null) continue;
            } catch (Throwable t) { continue; }
            any.add(id, 1f);
            if (!Global.getSector().getPlayerFaction().knowsShip(id)) unknown.add(id, 1f);
        }
        return !unknown.isEmpty() ? unknown.pick() : any.pick();
    }

    /** The BRIDLE field station: decent, but no colony items. */
    static CargoAPI stationLoot() {
        List<DropData> value = new ArrayList<DropData>();
        List<DropData> random = new ArrayList<DropData>();
        value.add(drop("basic", -1, 6000));
        random.add(drop("weapons2", 12, -1));
        random.add(drop("any_hullmod_high", 3, -1));
        random.add(drop("ai_cores2", 4, -1));
        random.add(drop("extended", 3, 4000));
        return generate(value, random);
    }

    private static CargoAPI generate(List<DropData> value, List<DropData> random) {
        CampaignFleetAPI p = Global.getSector().getPlayerFleet();
        float rare = p.getStats().getDynamic().getValue(Stats.SALVAGE_VALUE_MULT_FLEET_INCLUDES_RARE);
        float fuel = p.getStats().getDynamic().getValue(Stats.FUEL_SALVAGE_VALUE_MULT_FLEET);
        CargoAPI c = SalvageEntity.generateSalvage(new Random(), 1f, rare, 1f, fuel, value, random);
        c.sort();
        return c;
    }

    /** Shows the loot screen over the open dialog; the dialog's choices are still there when it closes. */
    static void show(RwDialogue d, CargoAPI loot) {
        d.getDialog().getVisualPanel().showLoot("Salvaged", loot, false, true, true, new CoreInteractionListener() {
            public void coreUIDismissed() { }
        });
    }
}
