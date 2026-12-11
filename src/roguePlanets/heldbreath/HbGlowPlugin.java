package roguePlanets.heldbreath;

import org.lwjgl.util.vector.Vector2f;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignEngineLayers;
import com.fs.starfarer.api.campaign.CustomEntitySpecAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.impl.campaign.BaseCustomEntityPlugin;

/**
 * The held gate's glow: an invisible entity sitting on the gate draws the game's own gate glow sprites in ice white,
 * plus a soft bloom big enough to notice on entering the system. It breathes: one slow swell every fourteen seconds,
 * slow enough that you only notice it if you sit and watch. Nothing here is saved.
 */
public class HbGlowPlugin extends BaseCustomEntityPlugin {

    private static final float BREATH_SECONDS = 14f;

    private transient float clock;
    private transient float check = -1f;
    private transient boolean on;
    private transient boolean scaled;
    private transient SpriteAPI bloom, ring, concentric, whirl;

    @Override
    public void advance(float amount) {
        clock += amount;
        check -= amount;
        if (check <= 0f) {
            check = 1f;
            try { on = HbStory.glowOn(); } catch (Throwable t) { on = false; }
        }
    }

    @Override
    public float getRenderRange() { return 2500f; }

    private SectorEntityToken gate() {
        return entity == null ? null : entity.getOrbitFocus();
    }

    private void ensureSprites() {
        if (bloom == null) bloom = Global.getSettings().getSprite("roguePlanets_fx", "flash");
        if (ring == null) ring = Global.getSettings().getSprite("gates", "glow_ring_active");
        if (concentric == null) concentric = Global.getSettings().getSprite("gates", "glow_concentric");
        if (whirl == null) whirl = Global.getSettings().getSprite("gates", "glow_whirl1");
        if (scaled) return;
        // the same scaling the vanilla gate uses for its own glows
        SectorEntityToken g = gate();
        CustomEntitySpecAPI spec = g == null ? null : g.getCustomEntitySpec();
        if (spec == null) return;
        float scale = spec.getSpriteWidth() / Global.getSettings().getSprite(spec.getSpriteName()).getWidth();
        ring.setSize(ring.getWidth() * scale, ring.getHeight() * scale);
        concentric.setSize(concentric.getWidth() * scale, concentric.getHeight() * scale);
        whirl.setSize(whirl.getWidth() * scale, whirl.getHeight() * scale);
        scaled = true;
    }

    @Override
    public void render(CampaignEngineLayers layer, ViewportAPI viewport) {
        if (!on || entity == null) return;
        if (entity.getContainingLocation() != Global.getSector().getPlayerFleet().getContainingLocation()) return;
        SectorEntityToken g = gate();
        if (g == null) return;
        float alphaMult = viewport.getAlphaMult() * g.getSensorFaderBrightness() * g.getSensorContactFaderBrightness();
        if (alphaMult <= 0f) return;
        ensureSprites();
        Vector2f c = g.getLocation();
        float breath = 0.5f - 0.5f * (float) Math.cos(clock * Math.PI * 2.0 / BREATH_SECONDS);

        if (bloom != null) {
            float size = 620f + 260f * breath;
            bloom.setAdditiveBlend();
            bloom.setColor(HbStory.GLOW_COLOR);
            bloom.setAlphaMult((0.22f + 0.22f * breath) * alphaMult);
            bloom.setSize(size, size);
            bloom.renderAtCenter(c.x, c.y);
        }
        if (concentric != null) {
            concentric.setAdditiveBlend();
            concentric.setColor(HbStory.GLOW_COLOR);
            concentric.setAlphaMult((0.12f + 0.28f * breath) * alphaMult);
            concentric.renderAtCenter(c.x + 1.5f, c.y);
        }
        if (whirl != null) {
            whirl.setAdditiveBlend();
            whirl.setColor(HbStory.GLOW_COLOR);
            whirl.setAngle(-clock * 1.2f);   // barely turning: a held breath, not a working gate
            whirl.setAlphaMult((0.12f + 0.18f * breath) * alphaMult);
            whirl.renderAtCenter(c.x + 1.5f, c.y);
        }
        if (ring != null) {
            ring.setAdditiveBlend();
            ring.setColor(HbStory.GLOW_COLOR);
            ring.setAlphaMult((0.35f + 0.45f * breath) * alphaMult);
            ring.renderAtCenter(c.x, c.y);
        }
    }
}
