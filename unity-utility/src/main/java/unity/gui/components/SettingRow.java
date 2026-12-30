package unity.gui.components;

import java.util.List;
import java.util.Locale;
import unity.UnityClient;
import unity.gui.themes.Theme;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.ActionSetting;
import unity.setting.BlocksSetting;
import unity.setting.BoolSetting;
import unity.setting.ChoiceSetting;
import unity.setting.ColorSetting;
import unity.setting.KeySetting;
import unity.setting.ModeSetting;
import unity.setting.MultiSetting;
import unity.setting.NumberSetting;
import unity.setting.PixelsSetting;
import unity.setting.Setting;
import unity.setting.TextSetting;
import unity.utils.Webhook;

/** One setting: its name, what it does and the control for its type. */
public final class SettingRow {
    private SettingRow() {}

    /** Draws settings one under the other, sliding those that appear or go. Returns the height used. */
    public static float all(Ui ui, String id, List<Setting<?>> settings, float x, float y, float w) {
        float at = y;
        for (Setting<?> setting : settings) {
            String key = id + "/" + setting.id;
            float open = ui.ease(key + "/open", setting.visible() ? 1 : 0, 16);
            if (open < 0.01f) continue;
            ui.c.pushAlpha(open);
            float h = draw(ui, key, setting, x, at, w) + 11;
            ui.c.popAlpha();
            at += h * open;
        }
        return at - y;
    }

    private static float draw(Ui ui, String id, Setting<?> setting, float x, float y, float w) {
        Canvas c = ui.c;
        float reserve = switch (setting) {
            case BoolSetting b -> 34;
            case NumberSetting n -> c.width(Face.MONO, 8.2f, n.display()) + 8;
            case ColorSetting p -> 32;
            case ActionSetting a -> 62;
            case KeySetting k -> 68;
            default -> 0;
        };
        float nameW = ui.labelWidth(Face.SEMIBOLD, 8.2f, setting.name);
        ui.label(Face.SEMIBOLD, 8.2f, ui.labelFit(Face.SEMIBOLD, 8.2f, setting.name, w - reserve - 12), x, y + 5, Theme.text());
        if (!setting.isDefault() && !(setting instanceof ActionSetting) && nameW < w - reserve - 14) {
            if (ui.icon(id + "/reset", "rotate-ccw", x + nameW + 9, y + 5, 7, Theme.disabled(), Theme.text(), "Back to the default")) {
                setting.reset();
                changed();
            }
        }
        float h = 12 + ui.c.wrapped(Face.REGULAR, 7.5f, setting.description, x, y + 11.5f, w - (reserve > 0 && !(setting instanceof NumberSetting) ? reserve : 0), 9.5f, Theme.text2());
        switch (setting) {
            case BoolSetting b -> {
                if (ui.moonSwitch(id, b.get(), x + w - 27, y + 2)) {
                    b.set(!b.get());
                    changed();
                }
            }
            case NumberSetting n -> {
                c.textRight(Face.MONO, 8.2f, n.display(), x + w, y + 5, Theme.accent2());
                float to = ui.slider(id, (float) ((n.get() - n.min) / (n.max - n.min)), x + 4, y + h + 6, w - 8);
                if (to >= 0) {
                    double value = n.min + to * (n.max - n.min);
                    if (Math.abs(value - n.get()) > n.step / 2) {
                        n.set(value);
                        changed();
                    }
                }
                h += 11;
            }
            case ModeSetting<?> m -> {
                List<String> labels = m.labels();
                float total = 0;
                for (String label : labels) total = Math.max(total, ui.labelWidth(Face.SEMIBOLD, 7.6f, label));
                if (total * labels.size() + labels.size() * 9 <= w) {
                    int now = ui.segmented(id, labels, m.index(), x, y + h + 3, w, 17);
                    if (now != m.index()) {
                        m.setIndex(now);
                        changed();
                    }
                } else {
                    ui.select(id, labels, m.index(), x, y + h + 3, w, 17, i -> {
                        m.setIndex(i);
                        changed();
                    });
                }
                h += 20;
            }
            case ChoiceSetting m -> {
                List<String> options = m.options();
                int now = options.indexOf(m.get());
                float room = m.play == null ? 0 : 20;
                if (m.missing()) options.set(now, m.get() + " (gone)");
                ui.select(id, options, now, x, y + h + 3, w - room, 17, i -> {
                    if (i != now) m.set(options.get(i));
                    changed();
                    if (m.play != null) m.play.accept(m.get());
                });
                if (m.play != null && ui.icon(id + "/play", "play", x + w - 8, y + h + 11.5f, 9, Theme.text2(), Theme.accent2(), "Hear it")) m.play.accept(m.get());
                h += 20;
            }
            case PixelsSetting p -> h += 7 + PixelEditor.draw(ui, id, p, x, y + h + 7, w, SettingRow::changed);
            case MultiSetting m -> {
                float cx = x, cy = y + h + 3;
                for (String option : m.options) {
                    String label = Character.toUpperCase(option.charAt(0)) + option.substring(1);
                    float cw = c.width(Face.REGULAR, 8, label) + 14;
                    if (cx > x && cx + cw > x + w) {
                        cx = x;
                        cy += 18;
                    }
                    cx += ui.chip(id + "/" + option, label, m.has(option), cx, cy, () -> {
                        m.toggle(option);
                        changed();
                    }) + 4;
                }
                h = cy + 15 - y;
            }
            case ColorSetting p -> ColorPicker.swatch(ui, id, p, x + w - 26, y);
            case TextSetting t -> {
                // Dots until you click into it.
                boolean dots = t.isSecret() && !ui.focused(id) && !t.get().isEmpty();
                String now = ui.textField(id, dots ? Webhook.masked(t.get()) : t.get(), "Empty", x, y + h + 3, w, 17, t.maxLength, t.isSecret() ? "lock" : null);
                if (!dots && !now.equals(t.get())) {
                    t.set(now);
                    changed();
                }
                h += 20;
            }
            case BlocksSetting b -> h += 3 + BlockPicker.draw(ui, id, b, x, y + h + 3, w, SettingRow::changed);
            case ActionSetting a -> {
                if (ui.button(id, a.button, x + w - 58, y, 58, 16)) a.action.run();
                h = Math.max(h, 17);
            }
            case KeySetting k -> {
                boolean waiting = ui.capturing(id);
                if (ui.button(id, waiting ? "Press a key" : k.label(), x + w - 64, y, 64, 16, waiting ? Theme.accent() : 0)) ui.capture(id, key -> {
                    k.set(key);
                    changed();
                });
                if (waiting && ui.over(x + w - 64, y, 64, 16)) ui.tooltip("Escape or Backspace clears it");
                h = Math.max(h, 17);
            }
            default -> {}
        }
        return h;
    }

    private static void changed() {
        UnityClient.get().config.markDirty();
    }

    static String hex(int argb) {
        return (argb >>> 24) == 0xFF ? String.format(Locale.ROOT, "#%06X", argb & 0xFFFFFF) : String.format(Locale.ROOT, "#%08X", argb);
    }
}
