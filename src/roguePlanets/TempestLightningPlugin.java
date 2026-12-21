package roguePlanets;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.lwjgl.opengl.GL11;
import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignEngineLayers;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.impl.campaign.BaseCustomEntityPlugin;
import com.fs.starfarer.api.util.Misc;

/**
 * Lightning over a Tempest World. An invisible entity sits at the planet's centre and draws:
 *   - sheet lightning (common): a soft blue-white glow inside the clouds that flickers for a moment,
 *   - jagged bolts (rare): a branching line that cracks across the cloud tops, sometimes striking twice.
 * Every flash is made fresh (position, size, shape, branching), weighted toward the planet's night side.
 * Nothing runs unless the player is in the same system, and none of it is saved.
 */
public class TempestLightningPlugin extends BaseCustomEntityPlugin {

    private static final Color SHEET = new Color(150, 180, 255);
    private static final Color BOLT = new Color(205, 225, 255);

    private static class Flash {
        float x, y;          // offset from the planet centre, in units of planet radius
        float size, stretch, angle;
        float life, maxLife, strength;
        List<float[]> lines; // null for sheet lightning; otherwise polylines (x0,y0,x1,y1,...) in planet radii
        int restrikes;
    }

    private transient List<Flash> flashes;
    private transient Random random;
    private transient float sheetTimer, boltTimer;
    private transient SpriteAPI glow;
    private transient boolean expiring;

    private PlanetAPI getPlanet() {
        SectorEntityToken focus = entity == null ? null : entity.getOrbitFocus();
        return focus instanceof PlanetAPI ? (PlanetAPI) focus : null;
    }

    private void ensure() {
        if (flashes == null) flashes = new ArrayList<Flash>();
        if (random == null) random = new Random();
        if (glow == null) glow = Global.getSettings().getSprite("roguePlanets_fx", "flash");
    }

    /** A random point on the planet's face, usually on the side turned away from its star. */
    private float[] pickSpot(PlanetAPI planet, float maxR) {
        Vector2f night = null;
        if (planet.getContainingLocation() instanceof StarSystemAPI) {
            PlanetAPI star = ((StarSystemAPI) planet.getContainingLocation()).getStar();
            if (star != null) night = Misc.normalise(Vector2f.sub(planet.getLocation(), star.getLocation(), new Vector2f()));
        }
        float x = 0f, y = 0f;
        for (int i = 0; i < 20; i++) {
            float r = maxR * (float) Math.sqrt(random.nextFloat());
            float a = random.nextFloat() * 6.2832f;
            x = r * (float) Math.cos(a);
            y = r * (float) Math.sin(a);
            if (night == null || x * night.x + y * night.y > -0.2f || random.nextFloat() < 0.3f) break;
        }
        return new float[] { x, y };
    }

    private void spawnSheet(PlanetAPI planet) {
        Flash f = new Flash();
        float[] p = pickSpot(planet, 0.85f);
        f.x = p[0]; f.y = p[1];
        f.size = 0.12f + random.nextFloat() * 0.25f;
        f.stretch = 0.6f + random.nextFloat() * 1.0f;
        f.angle = random.nextFloat() * 360f;
        f.maxLife = f.life = 0.15f + random.nextFloat() * 0.35f;
        f.strength = 0.5f + random.nextFloat() * 0.5f;
        flashes.add(f);
    }

    private void spawnBolt(PlanetAPI planet) {
        Flash f = new Flash();
        float[] p = pickSpot(planet, 0.75f);
        f.x = p[0]; f.y = p[1];
        f.size = 0.2f;
        f.maxLife = f.life = 0.12f + random.nextFloat() * 0.18f;
        f.strength = 1f;
        f.restrikes = random.nextFloat() < 0.35f ? 1 : 0;
        f.lines = new ArrayList<float[]>();
        float scale = 0.6f + random.nextFloat() * 0.9f;
        float branchChance = 0.1f + random.nextFloat() * 0.4f;
        float wiggle = 0.3f + random.nextFloat() * 0.6f;
        int segs = 3 + random.nextInt(12);
        float x = f.x, y = f.y, a = random.nextFloat() * 6.2832f;
        List<Float> main = new ArrayList<Float>();
        main.add(x); main.add(y);
        for (int i = 0; i < segs; i++) {
            a += (float) random.nextGaussian() * wiggle;
            float step = (0.015f + random.nextFloat() * 0.03f) * scale;
            x += step * (float) Math.cos(a);
            y += step * (float) Math.sin(a);
            if (x * x + y * y > 0.9f) break; // stay on the planet's face
            main.add(x); main.add(y);
            if (random.nextFloat() < branchChance) {
                List<Float> b = new ArrayList<Float>();
                float bx = x, by = y, ba = a + (random.nextBoolean() ? 1f : -1f) * (0.5f + random.nextFloat() * 0.6f);
                b.add(bx); b.add(by);
                for (int j = 0, n = 2 + random.nextInt(3); j < n; j++) {
                    ba += (float) random.nextGaussian() * 0.5f;
                    bx += 0.02f * scale * (float) Math.cos(ba);
                    by += 0.02f * scale * (float) Math.sin(ba);
                    if (bx * bx + by * by > 0.9f) break;
                    b.add(bx); b.add(by);
                }
                if (b.size() >= 4) f.lines.add(toArray(b));
            }
        }
        if (main.size() < 4) return;
        f.lines.add(0, toArray(main));
        flashes.add(f);
    }

    private static float[] toArray(List<Float> list) {
        float[] out = new float[list.size()];
        for (int i = 0; i < out.length; i++) out[i] = list.get(i);
        return out;
    }

    @Override
    public void advance(float amount) {
        if (entity == null || !entity.isInCurrentLocation()) {
            if (flashes != null) flashes.clear();
            return;
        }
        PlanetAPI planet = getPlanet();
        if (planet == null) return;
        if (!"tempest_world".equals(planet.getTypeId())) {
            // the world was changed into something else (TASC terraforming, say): the storms are gone
            if (flashes != null) flashes.clear();
            if (!expiring) {
                expiring = true;
                Misc.fadeAndExpire(entity, 0.1f);
            }
            return;
        }
        ensure();

        sheetTimer -= amount;
        if (sheetTimer <= 0f) {
            spawnSheet(planet);
            sheetTimer = 0.6f + random.nextFloat() * 1.6f;   // sheet lightning: every 0.6-2.2 seconds
        }
        boltTimer -= amount;
        if (boltTimer <= 0f) {
            spawnBolt(planet);
            boltTimer = 5f + random.nextFloat() * 9f;          // a visible bolt: every 5-14 seconds
        }

        for (int i = flashes.size() - 1; i >= 0; i--) {
            Flash f = flashes.get(i);
            f.life -= amount;
            if (f.life <= 0f) {
                if (f.restrikes > 0) {                          // a quick second strike down the same channel
                    f.restrikes--;
                    f.life = f.maxLife * 0.7f;
                } else {
                    flashes.remove(i);
                }
            }
        }
    }

    @Override
    public float getRenderRange() {
        PlanetAPI planet = getPlanet();
        return (planet == null ? 300f : planet.getRadius()) + 200f;
    }

    @Override
    public void render(CampaignEngineLayers layer, ViewportAPI viewport) {
        if (flashes == null || flashes.isEmpty()) return;
        PlanetAPI planet = getPlanet();
        if (planet == null) return;
        ensure();
        float alphaMult = viewport.getAlphaMult();
        if (alphaMult <= 0f) return;

        float pr = planet.getRadius();
        Vector2f c = planet.getLocation();

        for (Flash f : flashes) {
            float t = Math.max(0f, f.life / f.maxLife);
            float flicker = 0.55f + 0.45f * random.nextFloat();
            float a = f.strength * t * flicker * alphaMult;
            float px = c.x + f.x * pr, py = c.y + f.y * pr;

            // the cloud glow (all flashes have one; it is the whole of sheet lightning)
            glow.setAdditiveBlend();
            glow.setColor(f.lines == null ? SHEET : BOLT);
            glow.setAngle(f.angle);
            float gs = f.size * pr * 2f;
            glow.setSize(gs * f.stretch, gs / f.stretch);
            glow.setAlphaMult(Math.min(1f, a * (f.lines == null ? 0.9f : 0.6f)));
            glow.renderAtCenter(px, py);

            if (f.lines == null) continue;
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
            GL11.glEnable(GL11.GL_LINE_SMOOTH);
            for (int pass = 0; pass < 2; pass++) {
                for (int k = 0; k < f.lines.size(); k++) {
                    float[] line = f.lines.get(k);
                    boolean trunk = k == 0;
                    GL11.glLineWidth(pass == 0 ? (trunk ? 5f : 3f) : (trunk ? 2f : 1f));
                    float la = pass == 0 ? a * 0.25f : a * (trunk ? 1f : 0.7f);
                    GL11.glColor4f(BOLT.getRed() / 255f, BOLT.getGreen() / 255f, BOLT.getBlue() / 255f, Math.min(1f, la));
                    GL11.glBegin(GL11.GL_LINE_STRIP);
                    for (int i = 0; i + 1 < line.length; i += 2) {
                        GL11.glVertex2f(c.x + line[i] * pr, c.y + line[i + 1] * pr);
                    }
                    GL11.glEnd();
                }
            }
            GL11.glLineWidth(1f);
            GL11.glDisable(GL11.GL_LINE_SMOOTH);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        }
    }
}
