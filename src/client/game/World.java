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

    // THE FLOOR IS LAVA (the server's game/Lava.java)
    private static String phase = "IDLE";
    private static int round, alive, playing;
    private static long phaseEnds;
    private static java.util.HashSet<String> bubbling = new java.util.HashSet<>(), lava = new java.util.HashSet<>();
    private static final HashMap<Integer, Boolean> aliveMap = new HashMap<>();
    private static String[] over;          // {headline, record, "1" if you set the world record}
    private static long overAt, diedAt;

    public static synchronized void setPhase(String p, int r, long ms, int a, int n) {
        phase = p;
        round = r;
        phaseEnds = System.currentTimeMillis() + ms;
        alive = a;
        playing = n;
        if (p.equals("LOBBY"))
            over = null;
    }

    public static synchronized void setTiles(String kind, String list) {
        java.util.HashSet<String> s = new java.util.HashSet<>();
        if (list != null)
            for (String xy : list.split(";"))
                if (!xy.isEmpty())
                    s.add(xy);
        bubbling = kind.equals("BUBBLE") ? s : new java.util.HashSet<String>();
        lava = kind.equals("LAVA") ? s : new java.util.HashSet<String>();
    }

    public static synchronized void setAlive(int id, boolean a) {
        Boolean was = aliveMap.get(id);
        aliveMap.put(id, a);
        if (id == me && was != null && was && !a && inGame())
            diedAt = System.currentTimeMillis();
    }

    public static synchronized void setOver(String text) {
        over = (text + "||").split("\\|", -1);
        overAt = System.currentTimeMillis();
    }

    public static synchronized String phase() { return phase; }
    public static synchronized int round() { return round; }
    public static synchronized int aliveCount() { return alive; }
    public static synchronized int playing() { return playing; }
    public static synchronized long msLeft() { return Math.max(0, phaseEnds - System.currentTimeMillis()); }
    public static synchronized boolean bubbling(int x, int y) { return bubbling.contains(x + "," + y); }
    public static synchronized boolean lava(int x, int y) { return lava.contains(x + "," + y); }
    public static synchronized boolean isAlive(int id) { Boolean a = aliveMap.get(id); return a == null || a; }
    public static synchronized String[] over() { return over; }
    public static synchronized long overAt() { return overAt; }
    public static synchronized long diedAt() { return diedAt; }

    public static synchronized boolean inGame() {
        return phase.equals("READY") || phase.equals("BUBBLE") || phase.equals("CALM") || phase.equals("LAVA");
    }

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
        phase = "IDLE";
        bubbling.clear();
        lava.clear();
        aliveMap.clear();
        over = null;
        diedAt = 0;
    }
}
