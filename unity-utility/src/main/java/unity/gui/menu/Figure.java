package unity.gui.menu;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import unity.UnityClient;
import unity.players.OwnSkin;

/** The player's own character on the title screen: breathes, looks at the mouse and waves now and then. */
final class Figure {
    private static PlayerModel wide, slim;
    private double time;
    private float turn, nod, wave, wait = 3;

    /** In Minecraft's GUI units. */
    void draw(GuiGraphics g, int left, int top, int right, int bottom, int mouseX, int mouseY, float dt) {
        if (wide == null) {
            var models = UnityClient.mc().getEntityModels();
            wide = new PlayerModel(models.bakeLayer(ModelLayers.PLAYER), false);
            slim = new PlayerModel(models.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        }
        PlayerSkin skin = OwnSkin.get();
        PlayerModel model = skin.model() == PlayerModelType.SLIM ? slim : wide;
        time += dt;
        int high = bottom - top;
        float eyeX = (left + right) / 2f, eyeY = top + high * 0.16f, ease = 1 - (float) Math.exp(-dt * 7);
        turn += ((float) Math.atan((mouseX - eyeX) / (high * 0.6f)) - turn) * ease;
        nod += ((float) Math.atan((mouseY - eyeY) / (high * 0.9f)) - nod) * ease;
        wait -= dt;
        if (wait < 0) {
            wait = 14;
            wave = 1;
        }
        wave = Math.max(0, wave - dt / 2.2f);
        float up = (float) Math.sin(Math.PI * Math.min(1, wave * 1.0f)), breath = (float) Math.sin(time * 1.9);
        up = Math.min(1, up * 1.8f);
        pose(model, breath, up);
        model.head.yRot = Math.clamp(turn, -0.9f, 0.9f) * 0.75f;
        model.head.xRot = Math.clamp(nod, -0.5f, 0.5f);
        g.submitSkinRenderState(model, skin.body().texturePath(), 0.94f * high / 2.125f, -2, (float) Math.toDegrees(turn) * 0.45f, -1.0625f, left, top, right, bottom);
    }

    private void pose(PlayerModel m, float breath, float up) {
        m.resetPose();
        m.rightArm.zRot = 0.07f + 0.03f * breath;
        m.leftArm.zRot = -0.07f - 0.03f * breath;
        m.rightArm.xRot = 0.04f * (float) Math.sin(time * 1.1);
        m.leftArm.xRot = -0.04f * (float) Math.sin(time * 1.1);
        m.rightLeg.zRot = 0.03f;
        m.leftLeg.zRot = -0.03f;
        if (up > 0) m.rightArm.zRot += up * (2.45f + 0.28f * (float) Math.sin(time * 11));
    }
}
