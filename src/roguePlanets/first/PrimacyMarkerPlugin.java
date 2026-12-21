package roguePlanets.first;

import java.awt.Color;

import org.lwjgl.opengl.GL11;
import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignEngineLayers;
import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.impl.campaign.WarningBeaconEntityPlugin;

/**
 * The Primacy Marker: the vanilla warning beacon, plus a signal big enough to notice from anywhere in the system
 * while the marker is still waiting to be heard. Gold rings pulse outward across the system and two lighthouse beams
 * sweep around it. Once the player has listened to it (the story moves past the marker stage) it goes back to being
 * an ordinary beacon. Nothing here is saved.
 */
public class PrimacyMarkerPlugin extends WarningBeaconEntityPlugin {

    private static final Color GOLD = FirstStory.PATHFINDER_COLOR;
    private static final float WAVE_EVERY = 3.2f;   // seconds between rings
    private static final float WAVE_LIFE = 6.5f;    // how long one ring takes to fade out
    private static final float WAVE_REACH = 3200f;  // how far a ring travels
    private static final float BEAM_LENGTH = 2600f;
    private static final float BEAM_SPEED = 22f;    // degrees per second

    private transient float clock;
    private transient float stageCheck = -1f;
    private transient boolean calling;
    private transient SpriteAPI glowSprite;
    /** False after every save load: see render(). */
    private transient boolean beaconReady;

    @Override
    public void advance(float amount) {
        super.advance(amount);
        clock += amount;
        stageCheck -= amount;
        if (stageCheck <= 0f) {
            stageCheck = 1f;
            try {
                calling = FirstStory.getStage() == FirstStory.S_MARKER && FirstStory.getMarker() == entity;
            } catch (Throwable t) {
                calling = false;
            }
        }
    }

    @Override
    public float getRenderRange() {
        return calling ? WAVE_REACH + 400f : super.getRenderRange();
    }

    @Override
    public void render(CampaignEngineLayers layer, ViewportAPI viewport) {
        // Player crash report, 21 Dec: the vanilla beacon makes its sprites in init() and in readResolve(), but its
        // readResolve() is package-private, so the game never calls it for this subclass when a save is loaded. The
        // sprites were then missing and the beacon's own render() crashed. Re-running init() once after each load
        // makes them again (it only sets the entity, the detection range and the sprites).
        if (!beaconReady) {
            beaconReady = true;
            if (entity != null) super.init(entity, null);
        }
        if (calling && entity != null && entity.getContainingLocation() == Global.getSector().getPlayerFleet().getContainingLocation()) {
            float alphaMult = viewport.getAlphaMult() * entity.getSensorFaderBrightness() * entity.getSensorContactFaderBrightness();
            if (alphaMult > 0f) renderSignal(alphaMult);
        }
        super.render(layer, viewport);
    }

    private void renderSignal(float alphaMult) {
        Vector2f c = entity.getLocation();

        // A soft gold bloom under the beacon
        if (glowSprite == null) glowSprite = Global.getSettings().getSprite("roguePlanets_fx", "flash");
        if (glowSprite != null) {
            float pulse = 0.75f + 0.25f * (float) Math.sin(clock * 2.2f);
            glowSprite.setAdditiveBlend();
            glowSprite.setColor(GOLD);
            glowSprite.setAlphaMult(0.55f * pulse * alphaMult);
            glowSprite.setSize(520f * pulse, 520f * pulse);
            glowSprite.renderAtCenter(c.x, c.y);
        }

        GL11.glPushMatrix();
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);

        // Two sweeping lighthouse beams
        float base = clock * BEAM_SPEED;
        for (int k = 0; k < 2; k++) beam(c, base + k * 180f, alphaMult);

        // Rings racing outward
        int newest = (int) (clock / WAVE_EVERY);
        for (int n = newest; n >= 0 && n > newest - 4; n--) {
            float age = clock - n * WAVE_EVERY;
            if (age < 0f || age > WAVE_LIFE) continue;
            float f = age / WAVE_LIFE;
            float r = 40f + WAVE_REACH * (1f - (1f - f) * (1f - f));
            float a = (float) Math.pow(1f - f, 1.4f) * 0.6f * alphaMult;
            ring(c, r, 25f + r * 0.05f, a);
        }

        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glPopMatrix();
    }

    private static void color(float a) {
        GL11.glColor4f(GOLD.getRed() / 255f, GOLD.getGreen() / 255f, GOLD.getBlue() / 255f, Math.max(0f, Math.min(1f, a)));
    }

    /** A band that is brightest in the middle and fades to nothing at both edges. */
    private static void ring(Vector2f c, float r, float width, float a) {
        if (a <= 0.003f) return;
        int seg = 160;
        float in = Math.max(0f, r - width / 2f), out = r + width / 2f;
        for (int half = 0; half < 2; half++) {
            float r0 = half == 0 ? in : r, r1 = half == 0 ? r : out;
            float a0 = half == 0 ? 0f : a, a1 = half == 0 ? a : 0f;
            GL11.glBegin(GL11.GL_TRIANGLE_STRIP);
            for (int i = 0; i <= seg; i++) {
                double t = Math.PI * 2 * i / seg;
                float cos = (float) Math.cos(t), sin = (float) Math.sin(t);
                color(a0); GL11.glVertex2f(c.x + cos * r0, c.y + sin * r0);
                color(a1); GL11.glVertex2f(c.x + cos * r1, c.y + sin * r1);
            }
            GL11.glEnd();
        }
    }

    /** A long wedge of light, bright at the beacon and fading out along its length and to its sides. */
    private static void beam(Vector2f c, float angleDeg, float alphaMult) {
        float spread = 5f; // degrees each side
        int steps = 12;
        for (int side = -1; side <= 1; side += 2) {
            GL11.glBegin(GL11.GL_TRIANGLE_STRIP);
            for (int i = 0; i <= steps; i++) {
                float d = BEAM_LENGTH * i / steps;
                float fade = (float) Math.pow(1f - (float) i / steps, 1.6f);
                double centre = Math.toRadians(angleDeg);
                double edge = Math.toRadians(angleDeg + side * spread);
                color(0.5f * fade * alphaMult);
                GL11.glVertex2f(c.x + (float) Math.cos(centre) * d, c.y + (float) Math.sin(centre) * d);
                color(0f);
                GL11.glVertex2f(c.x + (float) Math.cos(edge) * d, c.y + (float) Math.sin(edge) * d);
            }
            GL11.glEnd();
        }
    }
}
