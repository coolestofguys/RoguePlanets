package roguePlanets;

import java.awt.Color;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.ids.Drops;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.impl.campaign.procgen.SalvageEntityGenDataSpec.DropData;
import com.fs.starfarer.api.impl.campaign.terrain.DebrisFieldTerrainPlugin.DebrisFieldParams;
import com.fs.starfarer.api.impl.campaign.terrain.DebrisFieldTerrainPlugin.DebrisFieldSource;
import com.fs.starfarer.api.util.Misc;

/**
 * Ember Fall (condition "ember_fall"). Each Ember Fall world always has a debris field in orbit (the game's own debris
 * fields: it glows and is salvaged as normal). Every 30-60 days the old field fades and a fresh one takes its place.
 * A field the player has salvaged is not replaced early: the next one comes with the normal cycle, so it can't be
 * farmed. While the player owns a colony on an Ember Fall world, the player's fleets get
 * +25% salvage (not rare items, same as the Salvaging skill) anywhere in that system.
 * Nothing here is saved except two memory keys on each planet.
 */
public class EmberFallScript implements EveryFrameScript {

    public static final String CONDITION_ID = "ember_fall";
    public static final float SALVAGE_BONUS = 0.25f;
    public static final float MIN_DAYS = 30f, MAX_DAYS = 60f;
    /** Longer than any cycle, so a field only ever fades on its own if the cycle somehow stops. */
    public static final float FIELD_DAYS = MAX_DAYS + 30f;
    private static final String K_LAST = "$rp_emberLast";   // when the wait started
    private static final String K_WAIT = "$rp_emberWait";   // days to wait from then
    private static final String K_FIELD = "$rp_emberField";
    private static final String BONUS_ID = "rp_ember_fall";

    private final Random random = new Random();
    private float scanTimer = 0f;
    /** Systems where the player owns an Ember Fall colony (refreshed with each scan). */
    private final Set<LocationAPI> bonusSystems = new HashSet<LocationAPI>();

    public boolean isDone() { return false; }
    public boolean runWhilePaused() { return false; }

    public void advance(float amount) {
        if (Global.getSector() == null) return;
        scanTimer -= Global.getSector().getClock().convertToDays(amount);
        if (scanTimer <= 0f) {
            scanTimer = 0.5f; // twice a day is plenty
            scan();
        }
        applyBonus();
    }

    private void scan() {
        bonusSystems.clear();
        long now = Global.getSector().getClock().getTimestamp();
        for (StarSystemAPI system : Global.getSector().getStarSystems()) {
            for (PlanetAPI p : system.getPlanets()) {
                MarketAPI m = p.getMarket();
                if (m == null || !m.hasCondition(CONDITION_ID)) continue;
                if (m.isPlayerOwned() && !m.isPlanetConditionMarketOnly()) bonusSystems.add(system);

                MemoryAPI mem = p.getMemoryWithoutUpdate();
                SectorEntityToken current = currentField(p);
                if (current == null) mem.unset(K_FIELD); // salvaged, or it faded
                boolean firstTime = !mem.contains(K_LAST);
                boolean due = !firstTime
                    && Global.getSector().getClock().getElapsedDaysSince(mem.getLong(K_LAST)) >= mem.getFloat(K_WAIT);
                if (!firstTime && !due) continue;
                // time for a fresh field: the old one fades out as the new one appears
                if (current != null) Misc.fadeAndExpire(current);
                try {
                    SectorEntityToken field = spawnField(p);
                    if (field != null) mem.set(K_FIELD, field);
                } catch (Throwable t) {
                    Global.getLogger(EmberFallScript.class).warn("Ember Fall: no debris field for " + p.getName(), t);
                }
                mem.set(K_LAST, now);
                mem.set(K_WAIT, MIN_DAYS + random.nextFloat() * (MAX_DAYS - MIN_DAYS));
            }
        }
    }

    /** The debris field this world shed, if it is still there. */
    public static SectorEntityToken currentField(SectorEntityToken planet) {
        if (planet == null) return null;
        Object o = planet.getMemoryWithoutUpdate().get(K_FIELD);
        if (!(o instanceof SectorEntityToken)) return null;
        SectorEntityToken f = (SectorEntityToken) o;
        if (!f.isAlive() || f.isExpired() || f.getContainingLocation() == null) return null;
        return f;
    }

    private SectorEntityToken spawnField(PlanetAPI p) {
        float width = 200f + p.getRadius() * 0.5f;
        DebrisFieldParams params = new DebrisFieldParams(width, 0.7f + random.nextFloat() * 0.3f, FIELD_DAYS, 12f);
        params.source = DebrisFieldSource.MIXED;
        params.glowColor = new Color(255, 130, 50, 255); // still hot from the breach
        params.baseSalvageXP = 300;
        SectorEntityToken field = Misc.addDebrisField(p.getContainingLocation(), params, random);
        field.setCircularOrbit(p, random.nextFloat() * 360f, p.getRadius() + width * 0.5f + 80f,
            20f + random.nextFloat() * 10f);

        // modest scrap, a fair chance of weapons and a small chance of a hull mod spec
        field.getDropValue().clear();
        field.getDropRandom().clear();
        DropData basic = new DropData();
        basic.group = Drops.BASIC;
        basic.value = 5000;
        field.addDropValue(basic);
        if (random.nextFloat() < 0.5f) {
            DropData w = new DropData();
            w.group = Drops.WEAPONS2;
            w.chances = 1;
            field.addDropRandom(w);
        }
        if (random.nextFloat() < 0.12f) {
            DropData h = new DropData();
            h.group = Drops.ANY_HULLMOD_LOW;
            h.chances = 1;
            field.addDropRandom(h);
        }
        return field;
    }

    /** +25% salvage for the player's fleets in a system where they own an Ember Fall colony. */
    private void applyBonus() {
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        if (player == null) return;
        boolean on = player.getContainingLocation() != null && bonusSystems.contains(player.getContainingLocation());
        if (on) {
            player.getStats().getDynamic().getStat(Stats.SALVAGE_VALUE_MULT_FLEET_NOT_RARE)
                .modifyFlat(BONUS_ID, SALVAGE_BONUS, "Ember Fall");
        } else {
            player.getStats().getDynamic().getStat(Stats.SALVAGE_VALUE_MULT_FLEET_NOT_RARE).unmodify(BONUS_ID);
        }
    }
}
