package unity.modules.player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.Player;
import unity.UnityClient;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.players.PlayerRecord;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;

@ModuleInfo(id = "online-players", name = "Online Players", category = Category.PLAYER, icon = "users", description = "Who's on, from the server's player list: everyone, your friends, or the ones you've marked.")
public final class OnlinePlayers extends HudModule {
    public enum Who { EVERYONE, FRIENDS, MARKED, IN_VIEW }

    private static final float ROW = 12;

    /** @param distance blocks away, or -1 when the server isn't sending them */
    private record Line(PlayerInfo info, PlayerRecord record, double distance) {}

    private final ModeSetting<Who> who = add(new ModeSetting<>("Who", "Marked players are those with a note or their own colour on DeepScan's Players page.", Who.EVERYONE));
    private final NumberSetting most = add(new NumberSetting("At most", "Names in the list.", 8, 3, 30, 1, ""));
    private final BoolSetting ping = add(new BoolSetting("Ping", "Everyone's own round trip, as the server reports it.", true));
    private final List<Line> lines = new ArrayList<>();
    private int total;

    public OnlinePlayers() {
        super(1, 0.3496f);
    }

    @Override
    protected boolean growsDown() {
        return true;
    }

    @Override
    protected boolean hasContent() {
        return mc.getConnection() != null;
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        lines.clear();
        for (PlayerInfo info : mc.getConnection().getListedOnlinePlayers()) {
            PlayerRecord record = UnityClient.get().players.get(info.getProfile().id());
            Player near = mc.level.getPlayerByUUID(info.getProfile().id());
            boolean self = near == mc.player;
            boolean wanted = switch (who.get()) {
                case EVERYONE -> true;
                case FRIENDS -> record != null && record.friend;
                case MARKED -> record != null && (record.color != 0 || !record.note.isEmpty());
                case IN_VIEW -> near != null && !self;
            };
            if (wanted) lines.add(new Line(info, record, near == null || self ? -1 : near.distanceTo(mc.player)));
        }
        total = lines.size();
        lines.sort(Comparator.comparing((Line l) -> l.record == null || !l.record.friend).thenComparing(l -> l.distance < 0).thenComparingDouble(Line::distance).thenComparing(l -> l.info.getProfile().name(), String.CASE_INSENSITIVE_ORDER));
        if (lines.size() > most.i()) lines.subList(most.i(), lines.size()).clear();
        width = Math.max(104, pad() * 2 + headingWidth(c, title(), total + " online"));
        for (Line l : lines) width = Math.max(width, pad() * 2 + 22 + c.width(Face.SEMIBOLD, 7.8f, l.info.getProfile().name()) + side(c, l) + 6);
        height = HEADING + Math.max(1, lines.size()) * ROW + pad() - 2;
    }

    private String title() {
        return switch (who.get()) {
            case EVERYONE -> "Players";
            case FRIENDS -> "Friends";
            case MARKED -> "Marked";
            case IN_VIEW -> "In view";
        };
    }

    private static String badge(Line l) {
        return l.distance >= 0 ? Math.round(l.distance) + " M" : l.record != null && l.record.friend ? "FRIEND" : "";
    }

    private float side(Canvas c, Line l) {
        String badge = badge(l);
        return (badge.isEmpty() ? 0 : c.width(Face.SEMIBOLD, 5.8f, badge) + 9) + (ping.get() ? c.width(Face.REGULAR, 6.5f, l.info.getLatency() + "ms") + 4 : 0);
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        heading(c, "users", title(), total + " online");
        float y = HEADING;
        if (lines.isEmpty()) c.textMid(Face.REGULAR, 7.5f, "Nobody at the moment", pad() + 1, y + ROW / 2 - 1, label());
        for (Line l : lines) {
            float mid = y + ROW / 2 - 0.5f, x = pad() + 1;
            c.face(l.info.getSkin().body().texturePath(), x, mid - 4, 8);
            x += 11;
            boolean friend = l.record != null && l.record.friend;
            int color = l.record != null && l.record.color != 0 ? l.record.color : friend ? 0xFF5DE8D4 : accent.argb();
            if (friend) c.icon("star", x + 3, mid, 6.5f, color);
            else c.circle(x + 3, mid, 1.4f, l.distance >= 0 ? color : Theme.fade(label(), 0.6f));
            x += 9;
            c.textMid(Face.SEMIBOLD, 7.8f, l.info.getProfile().name(), x, mid, text());
            float right = width - pad() - 1;
            String badge = badge(l);
            if (!badge.isEmpty()) {
                float w = c.width(Face.SEMIBOLD, 5.8f, badge) + 6;
                c.rect(right - w, mid - 4, w, 8, 4, Theme.fade(color, 0.22f));
                c.textCentered(Face.SEMIBOLD, 5.8f, badge, right - w / 2, mid, Theme.mix(color, 0xFFFFFFFF, 0.35f));
                right -= w + 3;
            }
            if (ping.get()) c.textRight(Face.REGULAR, 6.5f, l.info.getLatency() + "ms", right, mid, label());
            y += ROW;
        }
    }

    @Override
    public String status() {
        return mc.getConnection() == null ? null : String.valueOf(mc.getConnection().getListedOnlinePlayers().size());
    }
}
