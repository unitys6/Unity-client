package unity.modules.render;

import org.joml.Matrix4f;
import unity.UnityClient;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;

@ModuleInfo(id = "aspect-ratio", name = "Aspect Ratio", category = Category.RENDER, icon = "ratio", shelved = true, description = "Stretches the world as if your screen had another shape. The interface stays as it is.", since = "1.2")
public final class AspectRatio extends Module {
    public enum Shape {
        _4_3(4 / 3f), _5_4(5 / 4f), _16_10(16 / 10f), _21_9(21 / 9f), SQUARE(1), CUSTOM(0);

        final float ratio;

        Shape(float ratio) {
            this.ratio = ratio;
        }
    }

    private final ModeSetting<Shape> shape = add(new ModeSetting<>("Shape", "Narrow ones make everything look wider, wide ones slimmer.", Shape._4_3));
    private final NumberSetting ratio = add(Setting.when(() -> shape.get() == Shape.CUSTOM, new NumberSetting("Width by height", "1.78 is a usual 16:9 screen.", 1.5, 0.5, 3.5, 0.05, "")));

    /** Changes the world's projection from the window's shape to the chosen one. */
    public static void apply(Matrix4f projection) {
        if (!UnityClient.ready()) return;
        AspectRatio module = UnityClient.get().modules.get(AspectRatio.class);
        if (!module.isEnabled()) return;
        float wanted = module.shape.get() == Shape.CUSTOM ? module.ratio.f() : module.shape.get().ratio;
        projection.m00(projection.m11() / wanted);
    }
}
