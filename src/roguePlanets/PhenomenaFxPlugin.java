package roguePlanets;

import java.awt.Color;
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
 * Diamond Rain's shimmer. An invisible entity sits at the world's centre (PhenomenaScript puts it there) and scatters
 * a fine glitter over the cloud tops: many pinpoints, each a pixel or two wide whatever the zoom, that twinkle for a
 * moment and then light up somewhere else. They are brightest on the side facing the star and fade out into the night
 * side (new ones also land there more often), with a faint sheen where the light catches. How many are lit follows
 * how big the planet is on screen, so the planet keeps the same fine texture zoomed in or out.
 * The flash sprite is the only texture; the glitter is GL points. Nothing runs unless the player is in the same system,
 * and none of it is saved.
 */
public class PhenomenaFxPlugin extends BaseCustomEntityPlugin {

    private static final int POOL = 300;
    /** Diamond "fire": mostly white, with a few faint flashes of colour. */
    private static final Color[] FIRE = {
        new Color(255, 255, 255), new Color(255, 255, 255), new Color(255, 255, 255),
        new Color(200, 240, 255), new Color(225, 205, 255), new Color(255, 240, 200)
    };
    private static final Color SHEEN = new Color(190, 230, 255);

    private transient Random random;
    private transient SpriteAPI glow;
    private transient float time, checkTimer;
    private transient boolean diamondRain;

    // the glitter: position on the face (in planet radii), twinkle phase and speed, size class and colour
    private transient float[] gx, gy, phase, speed;
    private transient int[] big, hue;
    private transient int active = POOL;
    /** Direction to the star, kept from the last frame drawn, so new glitter favours the lit side. */
    private transient float lightX, lightY;

    private PlanetAPI getPlanet() {
        SectorEntityToken focus = entity == null ? null : entity.getOrbitFocus();
        return focus instanceof PlanetAPI ? (PlanetAPI) focus : null;
    }

    private void ensure() {
        if (random == null) random = new Random();
        if (glow == null) glow = Global.getSettings().getSprite("roguePlanets_fx", "flash");
        if (gx == null) {
            gx = new float[POOL];
            gy = new float[POOL];
            phase = new float[POOL];
            speed = new float[POOL];
            big = new int[POOL];
            hue = new int[POOL];
            for (int i = 0; i < POOL; i++) {
                place(i);
                phase[i] = random.nextFloat() * 6.2832f; // start spread out, so it doesn't all flash at once
            }
        }
    }

    private void place(int i) {
        // anywhere on the face, but three times as likely where the starlight falls
        for (int tries = 0; tries < 12; tries++) {
            float r = 0.96f * (float) Math.sqrt(random.nextFloat());
            float a = random.nextFloat() * 6.2832f;
            gx[i] = r * (float) Math.cos(a);
            gy[i] = r * (float) Math.sin(a);
            if (random.nextFloat() < 0.25f + 0.75f * Math.min(1f, lit(gx[i], gy[i]))) break;
        }
        speed[i] = 2f + random.nextFloat() * 3.5f;        // one twinkle every 1-3 seconds
        big[i] = random.nextFloat() < 0.12f ? 1 : 0;
        hue[i] = random.nextInt(FIRE.length);
    }

    /** How strongly the starlight falls on a point of the face (0 on the night side). */
    private float lit(float x, float y) {
        float z = (float) Math.sqrt(Math.max(0f, 1f - x * x - y * y));
        return Math.max(0f, x * lightX + y * lightY + 0.45f * z);
    }

    private static PlanetAPI starOf(PlanetAPI planet) {
        SectorEntityToken focus = planet.getOrbitFocus();
        while (focus instanceof PlanetAPI && !((PlanetAPI) focus).isStar()) focus = focus.getOrbitFocus();
        if (focus instanceof PlanetAPI) return (PlanetAPI) focus;
        if (planet.getContainingLocation() instanceof StarSystemAPI) {
            return ((StarSystemAPI) planet.getContainingLocation()).getStar();
        }
        return null;
    }

    @Override
    public void advance(float amount) {
        if (entity == null || !entity.isInCurrentLocation()) return;
        PlanetAPI planet = getPlanet();
        if (planet == null) return;
        PlanetAPI star = starOf(planet);
        if (star != null) {
            Vector2f d = Misc.normalise(Vector2f.sub(star.getLocation(), planet.getLocation(), new Vector2f()));
            lightX = d.x;
            lightY = d.y;
        }
        ensure();
        time += amount;

        checkTimer -= amount;
        if (checkTimer <= 0f) {
            checkTimer = 1f;
            diamondRain = Phenomena.has(planet, Phenomena.DIAMOND_RAIN);
        }
        if (!diamondRain) return;

        for (int i = 0; i < POOL; i++) {
            phase[i] += speed[i] * amount;
            if (phase[i] >= 6.2832f) {                     // a twinkle has finished: light up somewhere else
                phase[i] -= 6.2832f;
                place(i);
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
        if (!diamondRain || gx == null) return;
        PlanetAPI planet = getPlanet();
        if (planet == null) return;
        float alphaMult = viewport.getAlphaMult();
        if (alphaMult <= 0f) return;

        Vector2f c = planet.getLocation();
        float pr = planet.getRadius();

        float lx = lightX, ly = lightY;

        // keep the same density on screen at any zoom: about one glitter point per 1.4 screen pixels of radius
        // (thinned out on 10 Dec at the author's request: fewer points lit at a time)
        float screenR = pr / Math.max(0.01f, viewport.getViewMult());
        active = Math.max(25, Math.min(POOL, Math.round(screenR * 0.7f)));

        // faint sheen where the light catches the glitter
        float sheen = (0.045f + 0.02f * (float) Math.sin(time * 0.7f)) * alphaMult;
        glow.setAdditiveBlend();
        glow.setColor(SHEEN);
        glow.setAngle(0f);
        glow.setSize(pr * 1.2f, pr * 1.2f);
        glow.setAlphaMult(sheen);
        glow.renderAtCenter(c.x + lx * pr * 0.45f, c.y + ly * pr * 0.45f);

        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        GL11.glEnable(GL11.GL_POINT_SMOOTH);
        try {
            // soft halo first, then the sharp core; small and large points in separate batches
            for (int pass = 0; pass < 2; pass++) {
                for (int size = 0; size < 2; size++) {
                    boolean halo = pass == 0;
                    GL11.glPointSize(halo ? (size == 1 ? 5f : 3f) : (size == 1 ? 2.2f : 1.4f));
                    GL11.glBegin(GL11.GL_POINTS);
                    for (int i = 0; i < active; i++) {
                        if (big[i] != size) continue;
                        float s = (float) Math.sin(phase[i]);
                        if (s <= 0f) continue;
                        float tw = s * s * s * s * s * s;      // brief, sharp twinkle
                        float x = gx[i], y = gy[i];
                        float z = (float) Math.sqrt(Math.max(0f, 1f - x * x - y * y));
                        float lit = Math.max(0f, x * lx + y * ly + 0.45f * z);
                        float a = tw * (0.1f + 0.9f * Math.min(1f, lit)) * Math.min(1f, z * 3f) * 0.75f * alphaMult;
                        if (halo) a *= 0.3f;
                        if (a < 0.01f) continue;
                        Color col = FIRE[hue[i]];
                        GL11.glColor4f(col.getRed() / 255f, col.getGreen() / 255f, col.getBlue() / 255f, Math.min(1f, a));
                        GL11.glVertex2f(c.x + x * pr, c.y + y * pr);
                    }
                    GL11.glEnd();
                }
            }
        } finally {
            GL11.glPointSize(1f);
            GL11.glDisable(GL11.GL_POINT_SMOOTH);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        }
    }
}
