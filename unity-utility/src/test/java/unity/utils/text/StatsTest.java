package unity.utils.text;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class StatsTest {
    private static final List<Stats.Stat> STATS = List.of(new Stats.Stat(List.of("money", "balance"), "$4.2B"), new Stats.Stat(List.of("kills"), "999"), new Stats.Stat(List.of("playtime"), "128d 4h"), new Stats.Stat(List.of("rank"), "Legend"));

    private static String line(String text) {
        StyledText row = StyledText.of(Component.literal(text));
        Stats.apply(row, STATS);
        return row.string();
    }

    @Test
    void valuesAfterTheName() {
        assertEquals("Money: $4.2B", line("Money: $1,204.50"));
        assertEquals("$ ᴍᴏɴᴇʏ $4.2B", line("$ ᴍᴏɴᴇʏ $12K"));
        assertEquals("🗡 Kills » 999 ", line("🗡 Kills » 3 "));
        assertEquals("Playtime 128d 4h", line("Playtime 2h 5m"));
        assertEquals("Rank: Legend", line("Rank: [Member]"));
    }

    @Test
    void valuesInFront() {
        assertEquals("999 Kills", line("12 Kills"));
        assertEquals("$4.2B Balance", line("$1.5K Balance"));
    }

    @Test
    void leavesTheRest() {
        assertEquals("Killstreak: 5", line("Killstreak: 5"));
        assertEquals("play.example.net", line("play.example.net"));
        assertEquals("Players: 20", line("Players: 20"));
        assertEquals("", line(""));
    }

    @Test
    void saysWhenTheValueIsElsewhere() {
        StyledText row = StyledText.of(Component.literal("Kills"));
        assertEquals("999", Stats.apply(row, STATS).value());
        assertEquals("Kills", row.string());
    }

    @Test
    void keepsTheColours() {
        StyledText row = StyledText.of(Component.literal("Money: ").withStyle(ChatFormatting.GRAY).append(Component.literal("$12").withStyle(ChatFormatting.GREEN)));
        Stats.apply(row, STATS);
        Component out = row.component();
        assertEquals("$4.2B", out.getSiblings().get(1).getString());
        assertEquals(ChatFormatting.GREEN.getColor(), out.getSiblings().get(1).getStyle().getColor().getValue());
    }

    /** A sidebar in small capitals, with the ping beside the name and the players beside the address. */
    @Test
    void everyLineOfASidebar() {
        List<Stats.Stat> all = List.of(new Stats.Stat(List.of("money"), "$4.2B"), new Stats.Stat(List.of("carrots"), "1.5M"), new Stats.Stat(List.of("kills"), "2,481"), new Stats.Stat(List.of("deaths"), "12"), new Stats.Stat(List.of("playtime"), "128d 4h"),
            new Stats.Stat(List.of("team"), "Midnight"), new Stats.Stat(List.of("keyall"), "10:00"), new Stats.Stat(List.of("ping"), "12ms"), new Stats.Stat(List.of("ms"), "12"), new Stats.Stat(List.of("online", "players"), "250"));
        List<Stats.Stat> words = Stats.parse("New Beginnings=Season 5, play.example.org=my.server");
        String[][] rows = {{"ɴᴇᴡ ʙᴇɢɪɴɴɪɴɢs", "Season 5"}, {"🧰 someone_ 109ᴍs", "🧰 someone_ 12ᴍs"}, {"$ ᴍᴏɴᴇʏ: $987.61K", "$ ᴍᴏɴᴇʏ: $4.2B"}, {"✦ ᴄᴀʀʀᴏᴛs: 25", "✦ ᴄᴀʀʀᴏᴛs: 1.5M"}, {"⚔ ᴋɪʟʟs: 0", "⚔ ᴋɪʟʟs: 2,481"},
            {"☠ ᴅᴇᴀᴛʜs: 0", "☠ ᴅᴇᴀᴛʜs: 12"}, {"⌚ ᴘʟᴀʏᴛɪᴍᴇ: 14h 38m", "⌚ ᴘʟᴀʏᴛɪᴍᴇ: 128d 4h"}, {"⚑ ᴛᴇᴀᴍ: None", "⚑ ᴛᴇᴀᴍ: Midnight"}, {"🗝 ᴋᴇʏᴀʟʟ: 40:47", "🗝 ᴋᴇʏᴀʟʟ: 10:00"}, {"ᴘʟᴀʏ.ᴇxᴀᴍᴘʟᴇ.ᴏʀɢ • ● 21 ᴏɴʟɪɴᴇ", "my.server • ● 250 ᴏɴʟɪɴᴇ"}};
        for (String[] row : rows) {
            StyledText line = StyledText.of(Component.literal(row[0]));
            Stats.swap(line, words);
            Stats.apply(line, all);
            assertEquals(row[1], line.string());
        }
        StyledText other = StyledText.of(Component.literal("ʙᴀʟʟᴏᴏɴs: 7"));
        Stats.cover(other);
        assertEquals("ʙᴀʟʟᴏᴏɴs: •••", other.string());
    }

    @Test
    void ownLines() {
        List<Stats.Stat> own = Stats.parse("Shards=250, Team = Midnight,nonsense, =5");
        assertEquals(List.of("shards", "team"), own.stream().map(s -> s.labels().getFirst()).toList());
        assertEquals("Midnight", own.get(1).value());
    }
}
