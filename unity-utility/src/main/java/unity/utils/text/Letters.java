package unity.utils.text;

/** The plain letters behind the fancy ones servers like to write with. */
public final class Letters {
    private static final String SMALL = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀѕᴛᴜᴠᴡхʏᴢ", PLAIN = "abcdefghijklmnopqrstuvwxyz";
    /** Others that stand for the same letters. */
    private static final String MORE = "ғꞯꜱᵎ", MEANT = "fqsi";

    private Letters() {}

    /** In lower case and without its style: small capitals, wide letters and circled ones become ordinary ones. */
    public static int plain(int c) {
        if (c < 128) return c >= 'A' && c <= 'Z' ? c + 32 : c;
        int i = SMALL.indexOf(c);
        if (i >= 0) return PLAIN.charAt(i);
        i = MORE.indexOf(c);
        if (i >= 0) return MEANT.charAt(i);
        if (c >= 0xFF01 && c <= 0xFF5E) return plain(c - 0xFF01 + '!');
        if (c >= 0x24B6 && c <= 0x24CF) return c - 0x24B6 + 'a';
        if (c >= 0x24D0 && c <= 0x24E9) return c - 0x24D0 + 'a';
        // Bold, italic, script and the other alphabets for mathematics, which repeat every 52 characters.
        if (c >= 0x1D400 && c < 0x1D6A4) return 'a' + (c - 0x1D400) % 26;
        if (c >= 0x1D7CE && c <= 0x1D7FF) return '0' + (c - 0x1D7CE) % 10;
        return Character.toLowerCase(c);
    }

    public static String plain(String text) {
        StringBuilder out = new StringBuilder(text.length());
        text.codePoints().forEach(c -> out.appendCodePoint(plain(c)));
        return out.toString();
    }

    /** Whether it can be part of a player's name. */
    public static boolean name(int c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_';
    }
}
