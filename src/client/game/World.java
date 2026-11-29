/*
    What the client knows about the world: the map, the players on it, and chat.
    Written by Kane Templeton, 2026

    Packets fill this in on the network thread and the game screen draws it on
    the render thread, so everything here is synchronized.
 */
package client.game;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public class World {

    /** One player on the map. dx, dy are where it is drawn, gliding toward x, y. */
    public static class Player {
        public final int id;
        public String name;
        public int x, y;
        public double dx, dy;

        Player(int id, String name, int x, int y) {
            this.id = id;
            this.name = name;
            this.x = x;
            this.y = y;
            dx = x;
            dy = y;
        }
    }

    private static String map = null;
    private static int width, height;
    private static final HashMap<Integer, Player> players = new HashMap<>();
    private static final ArrayList<String[]> chat = new ArrayList<>(); // {name, text}; name "" for notices
    private static int me = -1;

    public static synchronized void setMap(int w, int h, String tiles) {
        width = w;
        height = h;
        map = tiles;
    }

    public static synchronized char tile(int x, int y) {
        if (map == null || x < 0 || y < 0 || x >= width || y >= height)
            return ' ';
        return map.charAt(y * width + x);
    }

    public static synchronized int width() { return width; }
    public static synchronized int height() { return height; }
    public static synchronized boolean hasMap() { return map != null; }

    public static synchronized void setMe(int id) { me = id; }
    public static synchronized int me() { return me; }

    public static synchronized void playerAt(int id, String name, int x, int y) {
        Player p = players.get(id);
        if (p == null)
            players.put(id, new Player(id, name, x, y));
        else {
            p.x = x;
            p.y = y;
        }
    }

    public static synchronized void remove(int id) {
        players.remove(id);
    }

    /** A copy of the players, with you last so you are drawn on top. */
    public static synchronized List<Player> players() {
        List<Player> out = new ArrayList<>();
        Player mine = null;
        for (Player p : players.values()) {
            if (p.id == me)
                mine = p;
            else
                out.add(p);
        }
        if (mine != null)
            out.add(mine);
        return out;
    }

    public static synchronized Player myPlayer() { return players.get(me); }

    public static synchronized void say(String name, String text) {
        chat.add(new String[]{name, text});
        if (chat.size() > 40)
            chat.remove(0);
    }

    public static synchronized List<String[]> lastChat(int n) {
        return new ArrayList<>(chat.subList(Math.max(0, chat.size() - n), chat.size()));
    }

    /** Forget everything: called when leaving the game. */
    public static synchronized void clear() {
        map = null;
        players.clear();
        chat.clear();
        me = -1;
    }
}
