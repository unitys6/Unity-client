package unity.gui.panels;

import java.util.List;
import java.util.Locale;
import unity.gui.components.Ui;
import unity.modules.Category;
import unity.modules.Module;

/** The modules of one category. */
public final class CategoryPage extends Page {
    private static final List<String> FILTERS = List.of("All", "On", "Off", "Favourites");
    private static int filter;
    public final Category category;

    public CategoryPage(Category category) {
        super(category.label, category.icon, category.name().toLowerCase(Locale.ROOT));
        this.category = category;
    }

    @Override
    public boolean modules() {
        return true;
    }

    @Override
    public String about() {
        List<Module> all = client().modules.in(category);
        return all.stream().filter(Module::isEnabled).count() + " on  ·  " + all.size() + " modules";
    }

    private static boolean passes(Module m, int filter) {
        return switch (filter) {
            case 1 -> m.isEnabled();
            case 2 -> !m.isEnabled();
            case 3 -> client().layout.favourite(m);
            default -> true;
        };
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        List<Module> all = client().modules.in(category);
        int[] counts = new int[FILTERS.size()];
        for (int i = 0; i < counts.length; i++) {
            int f = i;
            counts[i] = (int) all.stream().filter(m -> passes(m, f)).count();
        }
        int next = ui.pills("filter", FILTERS, counts, filter, x, y, w - 5);
        if (next != filter) {
            filter = next;
            ui.arrive();
        }
        float top = 28;
        List<Module> shown = all.stream().filter(m -> passes(m, filter)).toList();
        float at = ui.beginScroll("modules/" + category, x - 4, y + top, w + 4, h - top);
        float used = ModuleCards.draw(ui, shown, x, at + 2, w - 5) + 4;
        ui.endScroll(x - 4, y + top, w + 4 + 4, h - top, used);
        if (shown.isEmpty()) empty(ui, filter == 1 ? "Nothing is on here" : filter == 2 ? "Everything is on here" : "No favourites here", filter == 3 ? "Point at a module and click its star." : "Choose All to see every module.", x, y + top, w, h - top);
    }
}
