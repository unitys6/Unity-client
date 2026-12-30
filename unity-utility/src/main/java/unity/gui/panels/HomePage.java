package unity.gui.panels;

import java.util.List;
import unity.core.ClientOptions;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.modules.Module;
import unity.rendering.fonts.Face;

/** Favourites, what was used lately and what's running; or every module, when the categories are along the top. */
public final class HomePage extends Page {
    public HomePage() {
        super("Overview", "house", "home");
    }

    @Override
    public boolean modules() {
        return true;
    }

    private static List<Module> on() {
        return client().modules.all().stream().filter(Module::isEnabled).toList();
    }

    @Override
    public String title() {
        return everything() ? "All modules" : label;
    }

    @Override
    public String about() {
        return on().size() + " on  ·  " + client().modules.all().size() + " modules  ·  " + client().session.label();
    }

    private static boolean everything() {
        return client().options.navigation.get() == ClientOptions.Navigation.TOP;
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        List<Module> favourites = client().layout.favourites();
        float at = ui.beginScroll("home", x - 4, y, w + 4, h), start = at;
        at += 2;
        if (everything()) {
            // Favourites first, then by category, as the pills go.
            List<Module> rest = client().modules.all().stream().filter(m -> !favourites.contains(m)).sorted(java.util.Comparator.comparing((Module m) -> m.category)).toList();
            at += ModuleCards.draw(ui, favourites, x, at, w - 5);
            at += ModuleCards.draw(ui, rest, x, at, w - 5, favourites.size());
            ui.endScroll(x - 4, y, w + 8, h, at - start);
            return;
        }
        List<Module> on = on(), recent = client().layout.recent().stream().filter(m -> !favourites.contains(m)).limit(4).toList();
        at += caption(ui, "Favourites", x, at);
        if (favourites.isEmpty()) {
            ui.panel(x, at, w - 5, 30);
            ui.c.icon("star", x + 15, at + 15, 9, Theme.disabled());
            ui.c.textMid(Face.REGULAR, 8, "Point at a module and click its star to keep it here.", x + 28, at + 15, Theme.text2());
            at += 40;
        } else {
            at += ModuleCards.draw(ui, favourites, x, at, w - 5) + 5;
        }
        int before = favourites.size();
        if (!recent.isEmpty()) {
            at += caption(ui, "Recently used", x, at);
            at += ModuleCards.draw(ui, recent, x, at, w - 5, before) + 5;
            before += recent.size();
        }
        List<Module> rest = on.stream().filter(m -> !favourites.contains(m) && !recent.contains(m)).toList();
        if (!rest.isEmpty()) {
            at += caption(ui, "Also on", x, at);
            at += ModuleCards.draw(ui, rest, x, at, w - 5, before);
        }
        ui.endScroll(x - 4, y, w + 8, h, at - start);
    }
}
