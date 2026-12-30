package unity.gui.panels;

import java.util.List;
import unity.gui.components.Ui;
import unity.modules.Module;

/** What the search field found. */
public final class SearchPage extends Page {
    private String query = "";
    private List<Module> found = List.of();

    public SearchPage() {
        super("Search", "search");
    }

    public void query(Ui ui, String text) {
        if (!text.equals(query)) {
            ui.scrollTo("search/results", 0);
            if (query.isBlank() != text.isBlank()) ui.arrive();
        }
        query = text;
        found = text.isBlank() ? List.of() : client().modules.search(text);
    }

    @Override
    public boolean modules() {
        return true;
    }

    @Override
    public String about() {
        return found.size() + (found.size() == 1 ? " module for \"" : " modules for \"") + query.strip() + "\"";
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        if (found.isEmpty()) {
            empty(ui, "Nothing matches", "Search looks at names, descriptions, categories and settings.", x, y, w, h);
            return;
        }
        float at = ui.beginScroll("search/results", x - 4, y, w + 4, h);
        ui.endScroll(x - 4, y, w + 8, h, ModuleCards.draw(ui, found, x, at + 2, w - 5) + 4);
    }
}
