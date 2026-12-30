package unity.core;

import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import unity.UnityClient;
import unity.config.Configs;
import unity.config.ProfileKind;
import unity.config.Profiles;
import unity.config.Ready;
import unity.gui.clickgui.UnityScreen;
import unity.gui.themes.Palette;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.hud.editor.HudEditorScreen;
import unity.modules.Module;
import unity.players.PlayerRecord;
import unity.setting.ColorSetting;
import unity.utils.Format;
import unity.world.waypoints.Waypoint;
import unity.world.waypoints.WaypointManager;

/**
 * Chat commands, which start with a prefix ("." unless changed) and never reach the server. Each knows
 * its arguments, so the same definition runs it, completes it and explains it.
 */
public final class CommandManager {
    /** A problem to show the player, in place of a result. */
    private static final class Problem extends RuntimeException {
        Problem(String message) {
            super(message, null, false, false);
        }
    }

    private interface Action {
        /** Runs with everything after the command's name; returns the line to print, or null for none. */
        String run(List<String> args);
    }

    private interface Completer {
        /** What could stand in place of the last of {@code args}, which is still being typed. */
        List<String> options(List<String> args);
    }

    private record Command(String name, List<String> aliases, String usage, String description, Action action, Completer completer) {}

    private final Map<String, Command> commands = new LinkedHashMap<>();
    private final Map<String, Command> byAlias = new LinkedHashMap<>();

    private void register(String name, List<String> aliases, String usage, String description, Action action, Completer completer) {
        Command command = new Command(name, aliases, usage, description, action, completer);
        commands.put(name, command);
        byAlias.put(name, command);
        for (String alias : aliases) if (byAlias.put(alias, command) != null) throw new IllegalStateException("Two commands are called " + alias);
    }

    void registerAll() {
        register("help", List.of("h", "?"), "help [command]", "Lists the commands, or explains one", this::help, a -> a.size() == 1 ? List.copyOf(commands.keySet()) : List.of());
        register("toggle", List.of("t"), "toggle <module> [on|off]", "Switches a module", CommandManager::toggle, a -> a.size() == 1 ? modules() : a.size() == 2 ? List.of("on", "off") : List.of());
        register("bind", List.of("b"), "bind <module> [key|none] [hold]", "Sets, shows or clears a module's key", CommandManager::bind,
            a -> a.size() == 1 ? modules() : a.size() == 2 ? List.of("none", "g", "h", "f6", "mouse4", "mouse5", "left_alt") : a.size() == 3 ? List.of("hold") : List.of());
        register("config", List.of("profile", "cfg"), "config <list|load|save|new|rename|duplicate|delete|export|import|undo> [modules|hud|keybinds|theme] [name] [new name]", "Loads and saves whole configs by their name, or profiles of one kind. Export and import use the clipboard; put names with spaces in quotes", CommandManager::config, a -> switch (a.size()) {
            case 1 -> List.of("list", "load", "save", "new", "rename", "duplicate", "delete", "export", "import", "undo");
            case 2 -> Stream.of(Arrays.stream(ProfileKind.values()).map(k -> k.folder), UnityClient.get().config.configs.all().stream().map(Configs.Entry::name), Arrays.stream(Ready.values()).map(r -> r.title)).flatMap(s -> s).toList();
            case 3 -> ProfileKind.find(a.get(1)) == null ? List.of() : UnityClient.get().config.profiles().names(ProfileKind.find(a.get(1)));
            default -> List.of();
        });
        register("waypoint", List.of("wp"), "waypoint <add|delete|hide|show|rename|color> <name> [...]", "Adds or changes a waypoint. Put names with spaces in quotes", CommandManager::waypoint, a -> switch (a.size()) {
            case 1 -> List.of("add", "delete", "hide", "show", "rename", "color");
            case 2 -> a.getFirst().equals("add") ? List.of() : UnityClient.get().waypoints.all().stream().map(w -> w.name).toList();
            case 3, 4, 5 -> a.getFirst().equals("add") && UnityClient.mc().player != null ? List.of(String.valueOf(at(a.size() - 3))) : List.of();
            default -> List.of();
        });
        register("waypoints", List.of("wps"), "waypoints", "Lists your waypoints, nearest first", a -> waypoints(), a -> List.of());
        register("friend", List.of("f"), "friend <add|remove|list> [player]", "Marks players as friends", CommandManager::friend, a -> switch (a.size()) {
            case 1 -> List.of("add", "remove", "list");
            case 2 -> a.getFirst().equals("remove") ? UnityClient.get().players.friends().stream().map(r -> r.name).toList() : online();
            default -> List.of();
        });
        register("theme", List.of(), "theme [name | accent <#colour|reset>]", "Changes the colours", CommandManager::theme,
            a -> a.size() == 1 ? Stream.concat(Theme.ALL.stream().map(Palette::name), Stream.of("accent")).toList() : a.size() == 2 && a.getFirst().equalsIgnoreCase("accent") ? List.of("reset", "#2589FF") : List.of());
        register("hud", List.of(), "hud [edit | list | <element> [on|off|reset]]", "Opens the HUD editor or switches an element", CommandManager::hud, a -> switch (a.size()) {
            case 1 -> Stream.concat(Stream.of("edit", "list"), UnityClient.get().modules.hud().stream().map(m -> m.id)).toList();
            case 2 -> List.of("on", "off", "reset");
            default -> List.of();
        });
        register("menu", List.of("gui"), "menu [page]", "Opens Unity's window", a -> {
            String page = a.isEmpty() ? null : a.getFirst().toLowerCase(Locale.ROOT);
            if (page != null && !UnityScreen.pages().contains(page)) throw new Problem("There's no page called " + page + ". Pages: " + String.join(", ", UnityScreen.pages()));
            later(() -> UnityScreen.open(page));
            return null;
        }, a -> a.size() == 1 ? UnityScreen.pages() : List.of());
        register("reload", List.of(), "reload", "Reads every profile from disk again", a -> {
            List<String> problems = new ArrayList<>();
            for (ProfileKind kind : ProfileKind.values()) {
                String problem = UnityClient.get().config.use(kind, UnityClient.get().config.active(kind));
                if (problem != null) problems.add(kind.label + ": " + problem);
            }
            if (!problems.isEmpty()) throw new Problem(String.join("; ", problems));
            return "Reloaded all profiles";
        }, a -> List.of());
    }

    // ------------------------------------------------------------ running

    /** Whether a chat line is for Unity. "..." and the like are ordinary chat. */
    public boolean isCommand(String text) {
        String prefix = UnityClient.get().options.commandPrefix();
        return text.startsWith(prefix) && (text.length() == prefix.length() || Character.isLetter(text.charAt(prefix.length())) || text.charAt(prefix.length()) == '?');
    }

    public void run(String text) {
        List<String> words = split(text.substring(UnityClient.get().options.commandPrefix().length()).strip());
        String name = words.isEmpty() ? "help" : words.getFirst().toLowerCase(Locale.ROOT);
        Command command = byAlias.get(name);
        if (command == null) {
            String close = closest(name, byAlias.keySet());
            print(error("There's no command called " + name + "." + (close == null ? "" : " Did you mean " + close + "?") + " Try " + UnityClient.get().options.commandPrefix() + "help."));
            return;
        }
        try {
            String result = command.action.run(words.isEmpty() ? List.of() : words.subList(1, words.size()));
            if (result != null) for (String line : result.split("\n")) print(Component.literal(line));
        } catch (Problem problem) {
            print(error(problem.getMessage()));
        } catch (RuntimeException error) {
            UnityClient.LOG.error("Command failed: {}", text, error);
            print(error("That didn't work. The log has the details."));
        }
    }

    private static Component error(String text) {
        return Component.literal(text).withStyle(ChatFormatting.RED);
    }

    private static void print(Component line) {
        Minecraft mc = UnityClient.mc();
        mc.gui.getChat().addMessage(Component.literal("Unity ").withStyle(s -> s.withColor(Theme.accent() & 0xFFFFFF)).append(Component.empty().append(line).withStyle(s -> line.getStyle().getColor() == null ? s.withColor(0xD5DDEB) : s)));
    }

    /** A line in your own chat, with coordinates that are copied by a click. */
    public static void say(String before, String coords, String after) {
        print(Component.literal(before).append(Component.literal(coords).withStyle(s -> s.withColor(Theme.accent2() & 0xFFFFFF)
            .withClickEvent(new ClickEvent.CopyToClipboard(coords)).withHoverEvent(new HoverEvent.ShowText(Component.literal("Click to copy"))))).append(after));
    }

    public static void say(String text) {
        print(Component.literal(text));
    }

    /** After the chat screen has closed itself. */
    private static void later(Runnable action) {
        UnityClient.mc().schedule(action);
    }

    /** Splits on spaces, keeping "quoted words" together. */
    static List<String> split(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder word = new StringBuilder();
        boolean quoted = false, started = false;
        for (char ch : text.toCharArray()) {
            if (ch == '"') {
                quoted = !quoted;
                started = true;
            } else if (ch == ' ' && !quoted) {
                if (started) out.add(word.toString());
                word.setLength(0);
                started = false;
            } else {
                word.append(ch);
                started = true;
            }
        }
        if (started) out.add(word.toString());
        return out;
    }

    // ------------------------------------------------------------ completion

    public Suggestions suggest(String text, int cursor) {
        String typed = text.substring(0, Math.min(cursor, text.length()));
        int prefix = UnityClient.get().options.commandPrefix().length();
        if (typed.length() < prefix) return new Suggestions(StringRange.at(0), List.of());
        List<String> words = new ArrayList<>(split(typed.substring(prefix)));
        // Where the word being typed begins: after the last space that isn't inside quotes.
        int start = prefix;
        boolean quoted = false;
        for (int i = prefix; i < typed.length(); i++) {
            if (typed.charAt(i) == '"') quoted = !quoted;
            else if (typed.charAt(i) == ' ' && !quoted) start = i + 1;
        }
        if (start == typed.length()) words.add("");
        String partial = words.getLast().toLowerCase(Locale.ROOT);
        List<String> options;
        if (words.size() == 1) {
            options = List.copyOf(commands.keySet());
        } else {
            Command command = byAlias.get(words.getFirst().toLowerCase(Locale.ROOT));
            options = command == null ? List.of() : command.completer.options(words.subList(1, words.size()));
        }
        StringRange range = StringRange.between(start, typed.length());
        List<Suggestion> list = new ArrayList<>();
        for (String option : options) {
            if (option.toLowerCase(Locale.ROOT).startsWith(partial)) list.add(new Suggestion(range, option.contains(" ") ? '"' + option + '"' : option));
        }
        return new Suggestions(range, list);
    }

    private static List<String> modules() {
        return UnityClient.get().modules.all().stream().map(m -> m.id).toList();
    }

    private static List<String> online() {
        var connection = UnityClient.mc().getConnection();
        return connection == null ? List.of() : connection.getOnlinePlayers().stream().map(p -> p.getProfile().name()).toList();
    }

    private static int at(int axis) {
        BlockPos pos = UnityClient.mc().player.blockPosition();
        return axis == 0 ? pos.getX() : axis == 1 ? pos.getY() : pos.getZ();
    }

    // ------------------------------------------------------------ commands

    private String help(List<String> args) {
        String prefix = UnityClient.get().options.commandPrefix();
        if (!args.isEmpty()) {
            Command c = byAlias.get(args.getFirst().toLowerCase(Locale.ROOT));
            if (c == null) throw new Problem("There's no command called " + args.getFirst() + ".");
            return c.description + ".\nUsage: " + prefix + c.usage + (c.aliases.isEmpty() ? "" : "\nAlso: " + String.join(", ", c.aliases));
        }
        StringBuilder out = new StringBuilder("Commands (press Tab to complete):");
        for (Command c : commands.values()) out.append('\n').append(prefix).append(c.name).append("  ").append(c.description);
        return out.toString();
    }

    private static Module module(List<String> args, String usage) {
        if (args.isEmpty()) throw new Problem("Which module? " + usage);
        Module module = UnityClient.get().modules.find(args.getFirst());
        if (module != null) return module;
        String close = closest(args.getFirst(), modules());
        throw new Problem("There's no module called " + args.getFirst() + "." + (close == null ? "" : " Did you mean " + close + "?"));
    }

    private static Boolean onOff(List<String> args, int index) {
        if (args.size() <= index) return null;
        return switch (args.get(index).toLowerCase(Locale.ROOT)) {
            case "on" -> true;
            case "off" -> false;
            default -> throw new Problem("Expected on or off, not " + args.get(index) + ".");
        };
    }

    private static String toggle(List<String> args) {
        Module module = module(args, "Usage: toggle <module> [on|off]");
        Boolean wanted = onOff(args, 1);
        if (wanted == null || wanted != module.isEnabled()) module.toggle();
        return module.name + " is " + (module.isEnabled() ? "on" : "off");
    }

    private static String bind(List<String> args) {
        Module module = module(args, "Usage: bind <module> [key|none] [hold]");
        if (args.size() == 1) return module.name + " is on " + module.bind.label() + (module.bind.isSet() && module.bind.hold ? ", while held" : "");
        if (args.get(1).equalsIgnoreCase("none")) {
            module.bind.clear();
        } else {
            Integer key = Keybind.parse(args.get(1));
            if (key == null) throw new Problem("There's no key called " + args.get(1) + ". Try a letter, f1 to f12, left_alt or mouse4.");
            module.bind.key = key;
            module.bind.hold = args.size() > 2 && args.get(2).equalsIgnoreCase("hold");
        }
        UnityClient.get().config.markDirty();
        Module clash = UnityClient.get().keybinds.clash(module);
        return module.name + " is now on " + module.bind.label() + (module.bind.hold ? ", while held" : "") + (clash == null ? "" : ". " + clash.name + " uses that key too");
    }

    /** A whole config, by its name alone. */
    private static String whole(String what, List<String> args) {
        Configs configs = UnityClient.get().config.configs;
        if (what.equals("undo")) {
            String problem = configs.undo();
            if (problem != null) throw new Problem(problem);
            return "Everything is back as it was";
        }
        if (!List.of("load", "use", "save", "new", "create", "delete", "export", "import").contains(what)) throw new Problem("Which kind of profile? Choose modules, hud, keybinds or theme.");
        List<String> names = configs.all().stream().map(Configs.Entry::name).toList();
        String given = String.join(" ", args.subList(Math.min(1, args.size()), args.size())), known = configs.find(given), name = known == null ? given : known;
        if (given.isEmpty()) throw new Problem("Which config? There's " + String.join(", ", Stream.concat(names.stream(), Arrays.stream(Ready.values()).map(r -> r.title)).toList()) + ".");
        Ready ready = known == null ? Ready.find(given) : null;
        boolean loads = what.equals("load") || what.equals("use");
        if (known == null && (loads && ready == null || what.equals("delete") || what.equals("export"))) throw new Problem("There's no config called " + given + ".");
        String problem = switch (what) {
            case "load", "use" -> ready != null ? ready.use() : configs.load(name, EnumSet.allOf(ProfileKind.class)).problem();
            case "delete" -> configs.delete(name);
            case "import" -> configs.add(name, UnityClient.mc().keyboardHandler.getClipboard());
            case "export" -> {
                String text = configs.share(name);
                if (text != null) UnityClient.mc().keyboardHandler.setClipboard(text);
                yield text == null ? "Couldn't read that config" : null;
            }
            case "save" -> Profiles.validName(name) ? configs.replace(name) : "Use 1 to 32 letters, numbers, spaces, - or _";
            default -> configs.create(name);
        };
        if (problem != null) throw new Problem(problem);
        return "Config " + (ready != null ? ready.title : name) + switch (what) {
            case "load", "use" -> " loaded. config undo brings your old setup back";
            case "delete" -> " deleted";
            case "import" -> " added. Load it to use it";
            case "export" -> " is on the clipboard";
            default -> " saved";
        };
    }

    private static String config(List<String> args) {
        ConfigManager config = UnityClient.get().config;
        String what = args.isEmpty() ? "list" : args.getFirst().toLowerCase(Locale.ROOT);
        if (what.equals("list")) {
            StringBuilder out = new StringBuilder("Configs:  ");
            out.append(String.join(", ", config.configs.all().stream().map(e -> e.name().equals(config.configs.current()) ? "[" + e.name() + "]" : e.name()).toList()));
            out.append("\nReady to go:  ").append(String.join(", ", Arrays.stream(Ready.values()).map(r -> r.title).toList())).append("\nProfiles:");
            for (ProfileKind kind : ProfileKind.values()) {
                out.append('\n').append(kind.label).append(":  ");
                out.append(String.join(", ", config.profiles().names(kind).stream().map(n -> n.equalsIgnoreCase(config.active(kind)) ? "[" + n + "]" : n).toList()));
            }
            return out.toString();
        }
        if (what.equals("save") && (args.size() < 2 || args.size() < 3 && ProfileKind.find(args.get(1)) != null)) {
            config.save(false);
            return "Saved";
        }
        ProfileKind kind = args.size() < 2 ? null : ProfileKind.find(args.get(1));
        if (kind == null) return whole(what, args);
        if (args.size() < 3) throw new Problem("Which profile? There's " + String.join(", ", config.profiles().names(kind)) + ".");
        if (what.equals("rename")) {
            if (args.size() != 4) throw new Problem("Give the old and the new name. Put names with spaces in quotes.");
            String problem = config.rename(kind, known(kind, args.get(2)), args.get(3));
            if (problem != null) throw new Problem(problem);
            return kind.label + " profile " + args.get(2) + " is now called " + args.get(3);
        }
        String name = String.join(" ", args.subList(2, args.size()));
        String problem = switch (what) {
            case "load", "use" -> config.use(kind, name);
            case "save", "new", "create" -> config.create(kind, name);
            case "delete" -> config.delete(kind, name);
            case "duplicate", "copy" -> {
                if (name.equalsIgnoreCase(config.active(kind))) config.save(true);
                yield config.profiles().duplicate(kind, known(kind, name));
            }
            case "export" -> {
                if (name.equalsIgnoreCase(config.active(kind))) config.save(true);
                String text = config.profiles().exportText(kind, known(kind, name));
                if (text != null) UnityClient.mc().keyboardHandler.setClipboard(text);
                yield text == null ? "Couldn't read that profile" : null;
            }
            case "import" -> config.profiles().importText(kind, name, UnityClient.mc().keyboardHandler.getClipboard());
            default -> throw new Problem("Expected list, load, save, new, rename, duplicate, delete, export or import, not " + what + ".");
        };
        if (problem != null) throw new Problem(problem);
        return kind.label + " profile " + name + switch (what) {
            case "delete" -> " deleted";
            case "load", "use" -> " loaded";
            case "duplicate", "copy" -> " copied";
            case "export" -> " is on the clipboard";
            case "import" -> " added. Load it to use it";
            default -> " created";
        };
    }

    /** A profile's name as it's spelled on disk. */
    private static String known(ProfileKind kind, String name) {
        List<String> names = UnityClient.get().config.profiles().names(kind);
        return names.stream().filter(n -> n.equalsIgnoreCase(name)).findFirst().orElseThrow(() -> new Problem("There's no profile called " + name + ". There's " + String.join(", ", names) + "."));
    }

    private static String waypoint(List<String> args) {
        if (args.isEmpty()) return waypoints();
        WaypointManager waypoints = UnityClient.get().waypoints;
        String what = args.getFirst().toLowerCase(Locale.ROOT);
        if (UnityClient.mc().player == null) throw new Problem("Join a world first.");
        if (what.equals("add")) {
            String name = args.size() < 2 ? "Waypoint" : args.get(1);
            BlockPos pos = UnityClient.mc().player.blockPosition();
            if (args.size() >= 5) pos = new BlockPos(coordinate(args.get(2), 0), coordinate(args.get(3), 1), coordinate(args.get(4), 2));
            else if (args.size() > 2) throw new Problem("Give all three coordinates, or none for where you are. A name with spaces needs quotes.");
            Waypoint w = waypoints.add(name, "General", pos, UnityClient.get().session.dimension(), Waypoint.COLORS[waypoints.all().size() % Waypoint.COLORS.length]);
            return "Saved " + w.name + " at " + w.x + ", " + w.y + ", " + w.z;
        }
        if (args.size() < 2) throw new Problem("Which waypoint?");
        Waypoint w = waypoints.find(args.get(1));
        if (w == null) {
            String close = closest(args.get(1), waypoints.all().stream().map(o -> o.name).toList());
            throw new Problem("There's no waypoint called " + args.get(1) + "." + (close == null ? "" : " Did you mean " + close + "?"));
        }
        String result = switch (what) {
            case "delete", "remove" -> {
                waypoints.remove(w);
                yield "Deleted " + w.name;
            }
            case "hide", "show" -> {
                w.visible = what.equals("show");
                yield w.name + (w.visible ? " is shown" : " is hidden");
            }
            case "rename" -> {
                if (args.size() < 3) throw new Problem("What should it be called?");
                String old = w.name;
                w.name = String.join(" ", args.subList(2, args.size()));
                yield old + " is now " + w.name;
            }
            case "color", "colour" -> {
                Integer color = args.size() < 3 ? null : ColorSetting.parse(args.get(2));
                if (color == null) throw new Problem("Give a colour such as #3DD68C.");
                w.color = color | 0xFF000000;
                yield "Changed the colour of " + w.name;
            }
            default -> throw new Problem("Expected add, delete, hide, show, rename or color, not " + what + ".");
        };
        waypoints.changed();
        return result;
    }

    /** A number, or ~ and ~5 relative to the player. */
    private static int coordinate(String text, int axis) {
        try {
            if (text.startsWith("~")) return at(axis) + (text.length() == 1 ? 0 : Integer.parseInt(text.substring(1)));
            return Integer.parseInt(text);
        } catch (NumberFormatException error) {
            throw new Problem(text + " isn't a coordinate.");
        }
    }

    private static String waypoints() {
        List<Waypoint> all = new ArrayList<>(UnityClient.get().waypoints.all());
        if (all.isEmpty()) return "No waypoints here yet. " + UnityClient.get().options.commandPrefix() + "waypoint add <name> saves this spot.";
        all.sort(java.util.Comparator.comparingDouble(w -> WaypointManager.distance(w) < 0 ? Double.MAX_VALUE : WaypointManager.distance(w)));
        StringBuilder out = new StringBuilder(all.size() + (all.size() == 1 ? " waypoint:" : " waypoints:"));
        for (Waypoint w : all.subList(0, Math.min(12, all.size()))) {
            out.append('\n').append(w.name).append("  ").append(w.x).append(", ").append(w.y).append(", ").append(w.z).append("  ");
            out.append(WaypointManager.distance(w) < 0 ? Session.dimensionName(w.dimension) : Format.distance(WaypointManager.distance(w)));
        }
        if (all.size() > 12) out.append("\nand ").append(all.size() - 12).append(" more on the Waypoints page");
        return out.toString();
    }

    private static String friend(List<String> args) {
        String what = args.isEmpty() ? "list" : args.getFirst().toLowerCase(Locale.ROOT);
        var players = UnityClient.get().players;
        if (what.equals("list")) {
            List<String> names = players.friends().stream().map(r -> r.name).toList();
            return names.isEmpty() ? "No friends marked on this server yet" : "Friends: " + String.join(", ", names);
        }
        if (!what.equals("add") && !what.equals("remove")) throw new Problem("Expected add, remove or list, not " + what + ".");
        if (args.size() < 2) throw new Problem("Which player?");
        PlayerRecord record = players.find(args.get(1));
        if (record == null && UnityClient.mc().getConnection() != null) {
            for (var info : UnityClient.mc().getConnection().getOnlinePlayers()) {
                if (info.getProfile().name().equalsIgnoreCase(args.get(1))) record = players.remember(info.getProfile().id(), info.getProfile().name());
            }
        }
        if (record == null) throw new Problem(args.get(1) + " isn't online and hasn't been seen here.");
        record.friend = what.equals("add");
        players.changed();
        return record.name + (record.friend ? " is now a friend" : " is no longer a friend");
    }

    private static String theme(List<String> args) {
        if (args.isEmpty()) return "The theme is " + Theme.palette().name() + ". There's " + String.join(", ", Theme.ALL.stream().map(Palette::name).toList()) + ".";
        if (args.getFirst().equalsIgnoreCase("accent")) {
            if (args.size() < 2) throw new Problem("Give a colour such as #2589FF, or reset.");
            Integer color = args.get(1).equalsIgnoreCase("reset") ? Integer.valueOf(0) : ColorSetting.parse(args.get(1));
            if (color == null) throw new Problem(args.get(1) + " isn't a colour. Try one such as #2589FF.");
            Theme.customAccent(color == 0 ? 0 : color | 0xFF000000);
            UnityClient.get().config.markDirty();
            return color == 0 ? "The accent is the theme's own again" : "Changed the accent";
        }
        Palette palette = Theme.find(args.getFirst());
        if (palette == null) throw new Problem("There's no theme called " + args.getFirst() + ".");
        Theme.use(palette);
        UnityClient.get().config.markDirty();
        return "The theme is now " + palette.name();
    }

    private static String hud(List<String> args) {
        if (args.isEmpty() || args.getFirst().equalsIgnoreCase("edit")) {
            if (UnityClient.mc().player == null) throw new Problem("Join a world first.");
            later(() -> UnityClient.mc().setScreen(new HudEditorScreen(null)));
            return null;
        }
        if (args.getFirst().equalsIgnoreCase("list")) return "HUD elements: " + String.join(", ", UnityClient.get().modules.hud().stream().map(m -> m.isEnabled() ? "[" + m.name + "]" : m.name).toList());
        if (!(module(args, "Usage: hud <element>") instanceof HudModule element)) throw new Problem(args.getFirst() + " isn't a HUD element. Use toggle for modules.");
        if (args.size() > 1 && args.get(1).equalsIgnoreCase("reset")) {
            element.resetPlacement();
            return element.name + " is back in its place";
        }
        return toggle(args);
    }

    /** The option closest to a mistyped word, or null when nothing's near. */
    static String closest(String word, Iterable<String> options) {
        String best = null;
        int top = Math.max(1, word.length() / 3) + 1;
        for (String option : options) {
            int d = distance(word.toLowerCase(Locale.ROOT), option.toLowerCase(Locale.ROOT));
            if (d < top) {
                top = d;
                best = option;
            }
        }
        return best;
    }

    private static int distance(String a, String b) {
        int[] row = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) row[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int diagonal = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int above = row[j];
                row[j] = Math.min(Math.min(row[j], row[j - 1]) + 1, diagonal + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                diagonal = above;
            }
        }
        return row[b.length()];
    }
}
