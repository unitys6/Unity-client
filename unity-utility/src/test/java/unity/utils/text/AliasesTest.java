package unity.utils.text;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class AliasesTest {
    private static final Aliases NAMES = new Aliases(Map.of("Steve_99", "You", "Steve", "Friend 1", "play.example.net", "***"));

    private static String styled(Component text) {
        return StyledText.of(NAMES.in(text.getVisualOrderText())).string();
    }

    @Test
    void wholeNamesInAnyCase() {
        assertEquals("You joined the game", NAMES.in("Steve_99 joined the game"));
        assertEquals("<You> hi Friend 1!", NAMES.in("<sTEVE_99> hi STEVE!"));
        assertEquals("You", NAMES.in("Steve_99"));
        // Part of another name.
        assertEquals("Steve_991 xSteve Stevens", NAMES.in("Steve_991 xSteve Stevens"));
        String same = "nobody here";
        assertSame(same, NAMES.in(same));
    }

    @Test
    void codesAndOtherSigns() {
        assertEquals("§aYou§r: §lFriend 1", NAMES.in("§aSteve_99§r: §lSteve"));
        assertEquals("on ***:25565", NAMES.in("on play.example.net:25565"));
        assertEquals("Friend 1 ᴀ", NAMES.in("ѕᴛᴇᴠᴇ ᴀ"));
    }

    @Test
    void namesInSeveralColours() {
        // Each letter with a colour of its own, as servers write names of players who paid for it.
        Component name = Component.literal("St").withStyle(ChatFormatting.RED).append(Component.literal("eve").withStyle(ChatFormatting.BLUE)).append(Component.literal(" died").withStyle(ChatFormatting.GRAY));
        assertEquals("Friend 1 died", styled(name));
        StyledText row = StyledText.of(NAMES.in(name.getVisualOrderText()));
        assertEquals(ChatFormatting.RED.getColor(), row.component().getSiblings().getFirst().getStyle().getColor().getValue());
        assertEquals(3, row.component().getSiblings().size());
        assertEquals("Friend 1 died", row.component().getString());
    }

    @Test
    void nothingToHide() {
        assertTrue(new Aliases(Map.of("Steve", "steve", " ", "x")).isEmpty());
        assertFalse(NAMES.isEmpty());
    }
}
