package unity.hud;

import java.util.ArrayList;
import java.util.List;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.BoolSetting;

/** A HUD element made of lines of "label value". */
public abstract class TextHud extends HudModule {
    /** @param color the value's colour, or 0 for the element's text colour */
    public record Row(String label, String value, int color) {
        public Row(String label, String value) {
            this(label, value, 0);
        }
    }

    private static final float SIZE = 8.5f, LINE = 11;
    private final List<Row> rows = new ArrayList<>();

    private final BoolSetting title;

    protected TextHud(float x, float y) {
        this(x, y, false);
    }

    /** @param titled for panels of several lines: the module's name above them, unless it's switched off */
    protected TextHud(float x, float y, boolean titled) {
        super(x, y);
        title = titled ? add(new BoolSetting("Title", "The element's name above its lines.", true)) : null;
    }

    private boolean titled() {
        return title != null && title.get() && rows.size() > 1;
    }

    /** Fills in this frame's lines. */
    protected abstract void rows(List<Row> out, boolean preview);

    @Override
    protected void measure(Canvas c, boolean preview) {
        rows.clear();
        rows(rows, preview);
        float w = 0;
        for (Row row : rows) w = Math.max(w, (row.label.isEmpty() ? 0 : c.width(Face.REGULAR, SIZE, row.label) + pad()) + c.width(face(), SIZE, row.value));
        width = w + pad() * 2 + (titled() ? 2 : 0);
        height = rows.size() * LINE + (rows.size() - 1) * (pad() - 5) + pad() * 2 - 3;
        if (!titled()) return;
        width = Math.max(width, headingWidth(c, name, "") + pad() * 2 + 4);
        height += HEADING - pad() + 2;
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        float y = pad() - 1.5f + LINE / 2, inset = titled() ? 1 : 0;
        if (titled()) {
            heading(c, icon, name, "");
            y += HEADING - pad() + 2;
        }
        for (Row row : rows) {
            float x = pad() + inset;
            if (!row.label.isEmpty()) x += c.textMid(Face.REGULAR, SIZE, row.label, x, y, label()) + pad();
            if (rows.size() > 1) c.textRight(face(), SIZE, row.value, width - pad() - inset, y, row.color == 0 ? text() : row.color);
            else c.textMid(face(), SIZE, row.value, x, y, row.color == 0 ? text() : row.color);
            y += LINE + pad() - 5;
        }
    }
}
