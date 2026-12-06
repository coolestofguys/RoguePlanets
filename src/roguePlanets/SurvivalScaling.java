package roguePlanets;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.ShipAPI.HullSize;
import com.fs.starfarer.api.util.Misc;

/**
 * Survival Mode support (author's call, 6 Dec). Everything here returns 1 (no change) in a normal game; only a game
 * started in Survival Mode is affected. The numbers are read from the game's own Survival settings (the "ext_" keys in
 * starsector-core/data/config/settings.json), so the mod follows them if the game or another mod changes them.
 */
public class SurvivalScaling {

    /** True only in a Survival Mode campaign. */
    public static boolean on() {
        try {
            return Misc.isExtended();
        } catch (Throwable t) {
            return false;
        }
    }

    private static float setting(String key, float normal) {
        if (!on()) return 1f;
        try {
            return Global.getSettings().getFloat(key);
        } catch (Throwable t) {
            return normal;
        }
    }

    /** What the game multiplies a ship's buy price by in Survival (5 / 5 / 6 / 8 for frigate to capital). */
    public static float shipPriceMult(HullSize size) {
        if (!on() || size == null) return 1f;
        int index = size.ordinal() - 2; // the same index vanilla uses: FRIGATE = 0 ... CAPITAL_SHIP = 3
        if (index < 0) index = 0;
        if (index > 3) index = 3;
        try {
            return Global.getSettings().optFloatFromArray("ext_shipBuyPriceMult", index, 1f);
        } catch (Throwable t) {
            return 1f;
        }
    }

    /** Share of wrecks that can be recovered after a battle (0.2 in Survival). */
    public static float shipRecoverFraction() { return setting("ext_shipRecoverableFraction", 0.2f); }

    /** Share of weapons that survive into salvage (0.2 in Survival). */
    public static float weaponDropFraction() { return setting("ext_weaponSalvageDropFraction", 0.2f); }

    /** Share of special items, blueprints included, in salvage (0.5 in Survival). */
    public static float specialItemDropFraction() { return setting("ext_specialItemSalvageDropFraction", 0.5f); }

    /** Share of commodities in salvage (0.3 in Survival). */
    public static float commodityDropFraction() { return setting("ext_commoditySalvageDropFraction", 0.3f); }

    /** Share of AI cores that drop (0.1 in Survival). */
    public static float aiCoreDropFraction() { return setting("ext_aiCoreDropFraction", 0.1f); }

    /** How much more growth a colony needs in Survival (2). Used where the mod has its own "points to the next thing". */
    public static float colonyGrowthMult() { return setting("ext_colonyGrowthRequiredMult", 2f); }
}
