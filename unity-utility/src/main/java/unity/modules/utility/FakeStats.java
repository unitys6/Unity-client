package unity.modules.utility;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import unity.UnityClient;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.ActionSetting;
import unity.setting.BoolSetting;
import unity.setting.TextSetting;
import unity.utils.text.Stats;
import unity.utils.text.StyledText;

/** Other numbers in the sidebar on your own screen. Nobody else sees them, and they don't change anything on the server. */
@ModuleInfo(id = "fake-stats", name = "Fake Stats", category = Category.UTILITY, icon = "coins", since = "1.9", description = "Shows what you type in place of what the sidebar really says: money, a second currency, kills, deaths, playtime, team, key all, ping, players online, and any other words on it. Only on your own screen.")
public final class FakeStats extends Module {
    private final TextSetting money = add(new TextSetting("Money", "Such as $4.2B. Empty leaves the real one.", "", 40));
    private final TextSetting kills = add(new TextSetting("Kills", "Empty leaves the real ones.", "", 40));
    private final TextSetting deaths = add(new TextSetting("Deaths", "Empty leaves the real ones.", "", 40));
    private final TextSetting playtime = add(new TextSetting("Playtime", "Such as 128d 4h. Empty leaves the real one.", "", 40));
    private final TextSetting rank = add(new TextSetting("Rank", "Empty leaves the real one.", "", 40));
    private final TextSetting second = add(new TextSetting("Carrots", "The server's other money: carrots, shards, tokens, gems, points or credits. Empty leaves the real one.", "", 40));
    private final TextSetting team = add(new TextSetting("Team", "Also a clan, guild or faction. Empty leaves the real one.", "", 40));
    private final TextSetting keyAll = add(new TextSetting("Key all", "The time until the next one, such as 10:00. Empty leaves the real one.", "", 40));
    private final TextSetting ping = add(new TextSetting("Ping", "Only the number, also where it stands beside your name. Empty leaves the real one.", "", 10));
    private final TextSetting online = add(new TextSetting("Online", "How many players the sidebar says are on. Empty leaves the real number.", "", 20));
    private final TextSetting words = add(new TextSetting("Any words", "What's there, and what it should say: New Beginnings=Season 5, play.example.org=my.server. Works in the title as well. Your name is what Name Hider is for.", "", 400));
    private final BoolSetting cover = add(new BoolSetting("Cover the rest", "Dots in place of every value you haven't typed anything for.", false));
    private final TextSetting more = add(new TextSetting("Other lines", "What the line is called, and what it should say: Shards=250, Team=Midnight.", "", 400));

    {
        add(new ActionSetting("All at once", "Puts something into every field that's still empty.", "Fill in", () -> {
            fill(money, "$4.2B");
            fill(second, "1.5M");
            fill(kills, "2,481");
            fill(deaths, "12");
            fill(playtime, "128d 4h");
            fill(team, "Midnight");
            fill(keyAll, "10:00");
            fill(ping, "12");
            fill(online, "250");
        }));
    }

    private String from = "";
    private List<Stats.Stat> swaps = List.of();
    private List<Stats.Stat> stats = List.of();
    /** The stat whose name was just shown without a value, so that the number beside it is meant. */
    private static Stats.Stat beside;

    private List<Stats.Stat> stats() {
        String now = String.join("\n", money.get(), kills.get(), deaths.get(), playtime.get(), rank.get(), more.get(), second.get(), team.get(), keyAll.get(), ping.get(), online.get(), words.get());
        if (now.equals(from)) return stats;
        from = now;
        List<Stats.Stat> out = new ArrayList<>(Stats.parse(more.get()));
        add(out, money, "money", "balance", "bal", "coins", "cash");
        add(out, kills, "kills", "player kills");
        add(out, deaths, "deaths");
        add(out, playtime, "playtime", "play time", "time played", "played");
        add(out, rank, "rank");
        add(out, second, "carrots", "carrot", "shards", "tokens", "gems", "points", "credits", "crystals");
        add(out, team, "team", "clan", "guild", "faction");
        add(out, keyAll, "keyall", "key all", "key-all", "next keyall");
        String quick = ping.get().strip().replaceAll("(?i)\\s*ms$", "");
        if (!quick.isEmpty()) {
            out.add(new Stats.Stat(List.of("ping"), quick + "ms"));
            out.add(new Stats.Stat(List.of("ms"), quick));
        }
        add(out, online, "online", "players online", "players");
        swaps = Stats.parse(words.get());
        return stats = List.copyOf(out);
    }

    private static void add(List<Stats.Stat> to, TextSetting value, String... labels) {
        if (!value.get().isBlank()) to.add(new Stats.Stat(List.of(labels), value.get().strip()));
    }

    private static void fill(TextSetting field, String by) {
        if (field.get().isBlank()) field.set(by);
    }

    private static FakeStats on() {
        if (!UnityClient.ready()) return null;
        FakeStats me = UnityClient.get().modules.get(FakeStats.class);
        return me.isEnabled() && (!me.stats().isEmpty() || !me.swaps.isEmpty() || me.cover.get()) ? me : null;
    }

    /** What the sidebar shows for a line. */
    public static Component line(Component real) {
        beside = null;
        FakeStats me = on();
        if (me == null) return real;
        StyledText line = StyledText.of(real);
        String was = line.string();
        List<Stats.Stat> stats = me.stats();
        boolean swapped = Stats.swap(line, me.swaps);
        beside = Stats.apply(line, stats);
        if (me.cover.get() && !swapped && beside == null && line.string().equals(was)) Stats.cover(line);
        return line.string().equals(was) ? real : line.component();
    }

    /** What it shows above the lines. */
    public static Component title(Component real) {
        FakeStats me = on();
        if (me == null) return real;
        me.stats();
        StyledText line = StyledText.of(real);
        return Stats.swap(line, me.swaps) ? line.component() : real;
    }

    /** What it shows for the number to the right of the line that came before. */
    public static Component number(Component real) {
        Stats.Stat stat = beside;
        beside = null;
        // Without a number there, the server has hidden them.
        if (stat == null || real.getString().isBlank()) return real;
        return Component.literal(stat.value()).withStyle(StyledText.of(real).first());
    }
}
