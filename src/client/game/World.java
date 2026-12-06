/*
    What the client knows about the world: the map, the players on it, and chat,
    the game (THE FLOOR IS LAVA), and which of the six worlds it is, with its
    cars, snakes, volcanoes and aliens.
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
        public String face = "S";   // the way they last moved: where a Pac-Man ghost looks

        public Player(int id, String name, int x, int y) {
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
    private static String deathCause = "LAVA";

    // the six worlds and what lives in them (the server's Worlds.java and Hazards.java)
    public static final String[] WORLD_NAMES = {"Meadow", "Winter", "Desert", "Volcano", "City", "Moon", "Pac-Man", "Chaos"};
    public static final String[] WORLD_BLURBS = {"Just the floor.", "Ice: you slide.", "Snakes. Thirst: drink!", "Eruptions, lava rivers.", "Cars, muggers.", "Slow. Aliens, UFOs, blasters.", "You're the ghost.", "Good luck."};
    private static int worldN = 1;
    private static long stepMs = 110;

    /** a car, a snake or an alien. dx, dy are where it is drawn, gliding toward x, y. */
    public static class Npc {
        public final int id;
        public String kind, dir;
        public int x, y;
        public double dx, dy;
        public int shots, hp, max = 1;   // a blaster's shots; an alien's or the Overlord's health
        public String name = "";         // a doppelganger's (borrowed) name

        Npc(int id, String kind, int x, int y) {
            this.id = id;
            this.kind = kind;
            this.x = x;
            this.y = y;
            dx = x;
            dy = y;
        }
    }

    /** a volcano about to erupt, a burrow about to let out a snake, an alien aiming or firing */
    public static class Fx {
        public final String kind, dir;
        public final int x, y, len;
        public final long at, until;
        public int[][] targets = new int[0][];   // a volcano: where its lava will land

        Fx(String kind, int x, int y, String dir, int len, long ms) {
            this.kind = kind;
            this.x = x;
            this.y = y;
            this.dir = dir;
            this.len = len;
            at = System.currentTimeMillis();
            until = at + ms;
        }
    }

    private static final HashMap<Integer, Npc> npcs = new HashMap<>();
    private static final ArrayList<Fx> effects = new ArrayList<>();
    private static java.util.HashSet<String> hot = new java.util.HashSet<>();

    // single player, multiplayer, or the menu (the server's Rooms.java)
    private static String mode = "MENU";
    private static int menuLobby;
    private static boolean menuRunning;
    private static final java.util.LinkedHashMap<Integer, Character> roster = new java.util.LinkedHashMap<>();   // R ready, N not, S spectating
    private static final java.util.HashMap<Integer, Integer> votes = new java.util.HashMap<>();   // player id -> the world (1 to 8) they voted for

    /** "MENU <in the lobby> <1 if a game is on>", "SOLO" or "MULTI": whichever it is, the old world is gone */
    public static synchronized void setMode(String[] m) {
        mode = m[0];
        if (mode.equals("MENU")) {
            menuLobby = m.length > 1 ? Integer.parseInt(m[1]) : 0;
            menuRunning = m.length > 2 && m[2].equals("1");
        }
        map = null;
        players.clear();
        me = -1;
        phase = "IDLE";
        bubbling.clear();
        lava.clear();
        aliveMap.clear();
        over = null;
        diedAt = 0;
        npcs.clear();
        effects.clear();
        hot.clear();
        stone.clear();
        hotSince.clear();
        roster.clear();
        votes.clear();
        beams.clear();
        ammo = 0;
    }

    public static synchronized void setRoster(String list) {
        roster.clear();
        if (!list.equals("NONE"))
            for (String e : list.split(";")) {
                String[] kv = e.split(":");
                if (kv.length == 2)
                    roster.put(Integer.parseInt(kv[0]), kv[1].charAt(0));
            }
    }

    public static synchronized void setVotes(String list) {
        votes.clear();
        if (!list.equals("NONE"))
            for (String e : list.split(";")) {
                String[] kv = e.split(":");
                if (kv.length == 2)
                    votes.put(Integer.parseInt(kv[0]), Integer.parseInt(kv[1]));
            }
    }

    public static synchronized java.util.Map<Integer, Integer> votes() { return new java.util.HashMap<>(votes); }
    public static synchronized int voteOf(int id) { Integer v = votes.get(id); return v == null ? 0 : v; }

    public static synchronized String mode() { return mode; }
    public static synchronized int menuLobby() { return menuLobby; }
    public static synchronized boolean menuRunning() { return menuRunning; }
    public static synchronized java.util.Map<Integer, Character> roster() { return new java.util.LinkedHashMap<>(roster); }
    public static synchronized char rosterOf(int id) { Character c = roster.get(id); return c == null ? ' ' : c; }
    public static synchronized String nameOf(int id) { Player p = players.get(id); return p == null ? "?" : p.name; }

    public static synchronized void setWorld(int n, long step) {
        worldN = n;
        stepMs = step;
        water = 100;
        dots.clear();
        pellets.clear();
        scaredUntil = invertUntil = mirrorUntil = waveUntil = 0;
        drips.clear();
        slowed.clear();
        npcs.clear();
        effects.clear();
        beams.clear();
        hot.clear();
        stone.clear();
        hotSince.clear();
    }

    public static synchronized int worldN() { return worldN; }
    public static synchronized long stepMs() { return stepMs; }

    public static synchronized void npc(int id, String kind, int x, int y, String dir) {
        Npc n = npcs.get(id);
        if (n == null)
            npcs.put(id, n = new Npc(id, kind, x, y));
        n.x = x;
        n.y = y;
        n.dir = dir;
    }

    public static synchronized void npcGone(int id) { npcs.remove(id); }

    /** the rest of an NPC line: a blaster's shots, or the Overlord's health and its most */
    public static synchronized void npcExtra(int id, String[] m) {
        Npc n = npcs.get(id);
        if (n == null)
            return;
        try {
            if (n.kind.equals("BLASTER") && m.length > 5)
                n.shots = Integer.parseInt(m[5]);
            if (n.kind.equals("PACMAN") && m.length > 5)
                n.hp = Integer.parseInt(m[5]);           // 1: he's hunting
            if (n.kind.equals("PORTAL") && m.length > 5)
                n.shots = Integer.parseInt(m[5]);        // which pair it's in
            if (n.kind.equals("DOPPEL") && m.length > 5)
                n.name = m[5];                           // whose doppelganger it is
            if ((n.kind.equals("BOSS") || n.kind.equals("ALIEN")) && m.length > 6) {
                n.hp = Integer.parseInt(m[5]);
                n.max = Math.max(1, Integer.parseInt(m[6]));
            }
        } catch (NumberFormatException e) { /* an older server */ }
    }

    // ------------------------------------------------------------ the moon (2026-12)

    /** a UFO beaming a player up: {ufo id, until, presses needed, presses so far} */
    private static final HashMap<Integer, long[]> beams = new HashMap<>();
    private static int ammo;
    private static String facing = "S";   // the way you last walked: the server aims your blaster that way

    public static synchronized void setAmmo(int n) { ammo = n; }

    // ------------------------------------------------------------ Pac-Man and Chaos (2026-12)

    private static final java.util.Set<String> dots = new java.util.HashSet<>(), pellets = new java.util.HashSet<>();
    private static long scaredUntil, invertUntil, mirrorUntil, waveUntil;
    private static String waveDir = "E";
    private static final List<long[]> drips = new ArrayList<>();                 // {x, y, from, lands at}
    private static final HashMap<Integer, Long> slowed = new HashMap<>();       // player id -> until

    public static synchronized long mirrorUntil() { return mirrorUntil; }
    public static synchronized long waveUntil() { return waveUntil; }
    public static synchronized String waveDir() { return waveDir; }
    public static synchronized long slowUntil(int player) { Long t = slowed.get(player); return t == null ? 0 : t; }
    public static synchronized List<long[]> drips() {
        long now = System.currentTimeMillis();
        drips.removeIf(d -> d[3] < now - 300);
        return new ArrayList<>(drips);
    }

    /** "<dots> <pellets>", each x,y;... or NONE */
    public static synchronized void setDots(String line) {
        String[] w = line.split(" ");
        dots.clear();
        pellets.clear();
        if (!w[0].equals("NONE"))
            dots.addAll(java.util.Arrays.asList(w[0].split(";")));
        if (w.length > 1 && !w[1].equals("NONE"))
            pellets.addAll(java.util.Arrays.asList(w[1].split(";")));
    }

    public static synchronized boolean dot(int x, int y) { return dots.contains(x + "," + y); }
    public static synchronized boolean pellet(int x, int y) { return pellets.contains(x + "," + y); }
    public static synchronized long scaredUntil() { return scaredUntil; }
    public static synchronized long invertUntil() { return invertUntil; }

    // ------------------------------------------------------------ the desert's thirst, and the records (2026-12)

    private static int water = 100;
    private static final HashMap<Integer, String[]> records = new HashMap<>();   // world -> {solo, holder, multi, holders}

    public static synchronized void setWater(int n) { water = n; }
    public static synchronized int water() { return water; }

    /** "<world>,<solo>,<holder>,<multi>,<holders>;..." */
    public static synchronized void setRecords(String line) {
        records.clear();
        for (String e : line.split(";")) {
            String[] f = e.split(",");
            if (f.length >= 5)
                try { records.put(Integer.parseInt(f[0]), new String[]{f[1], f[2], f[3], f[4].replace("/", " & ")}); }
                catch (NumberFormatException ex) { /* skip it */ }
        }
    }

    /** "Record: 12 by Kane" for a world card, solo or multiplayer; "" if the server hasn't said */
    public static synchronized String recordText(int world, boolean multi) {
        String[] r = records.get(world);
        if (r == null)
            return "";
        String rounds = multi ? r[2] : r[0], who = multi ? r[3] : r[1];
        if (rounds.equals("0") || who.equals("-"))
            return "No record yet";
        return "Record: " + rounds + " by " + who;
    }
    public static synchronized int ammo() { return ammo; }
    public static synchronized void setFacing(String d) { facing = d; }
    public static synchronized String facing() { return facing; }
    public static synchronized long[] beam(int player) { long[] b = beams.get(player); return b == null ? null : b.clone(); }
    public static synchronized java.util.Map<Integer, long[]> beams() { return new HashMap<>(beams); }
    public static synchronized List<Npc> npcs() { return new ArrayList<>(npcs.values()); }

    /** "RUMBLE x y ms", "RATTLE x y ms", "AIM x y dir len ms", "ZAP x y dir len" */
    public static synchronized void fx(String[] m) {
        long t0 = System.currentTimeMillis();
        switch (m[0]) {   // the UFO's beam: about a player, not a place
            case "BEAM":   // <player id> <ufo id> <ms> <presses>
                beams.put(Integer.parseInt(m[1]), new long[]{Long.parseLong(m[2]), t0 + Long.parseLong(m[3]), m.length > 4 ? Long.parseLong(m[4]) : 50, 0});
                return;
            case "MASH": {
                long[] b = beams.get(Integer.parseInt(m[1]));
                if (b != null)
                    b[3] = Long.parseLong(m[2]);
                return;
            }
            case "FREE":
                beams.remove(Integer.parseInt(m[1]));
                return;
            case "SCARED": {   // <ms>: the ghosts are blue (0: not any more)
                long ms = Long.parseLong(m[1]);
                scaredUntil = ms > 0 ? t0 + ms : 0;
                return;
            }
            case "INVERT":     // <ms>: Chaos reversed everyone's controls
                invertUntil = t0 + Long.parseLong(m[1]);
                return;
            case "WAVE":       // <dir>: a wave of reality shoves everyone that way
                waveDir = m[1];
                waveUntil = t0 + 1400;
                return;
            case "DRIP":       // <x> <y> <ms>: lava lands there in ms
                drips.add(new long[]{Long.parseLong(m[1]), Long.parseLong(m[2]), t0, t0 + Long.parseLong(m[3])});
                return;
            case "MIRROR":     // <ms>: the world is drawn mirrored
                mirrorUntil = t0 + Long.parseLong(m[1]);
                return;
            case "SLOW":       // <player id> <ms>: time drags for them
                slowed.put(Integer.parseInt(m[1]), t0 + Long.parseLong(m[2]));
                return;
            case "EAT":        // <x> <y>: Pac-Man ate the dot there
                dots.remove(m[1] + "," + m[2]);
                pellets.remove(m[1] + "," + m[2]);
                return;
            default:
        }
        int x = Integer.parseInt(m[1]), y = Integer.parseInt(m[2]);
        switch (m[0]) {
            case "RUMBLE": {
                Fx f = new Fx(m[0], x, y, "", 0, Long.parseLong(m[3]));
                if (m.length > 4 && !m[4].equals("NONE")) {
                    String[] t = m[4].split(";");
                    f.targets = new int[t.length][];
                    for (int i = 0; i < t.length; i++) {
                        String[] xy = t[i].split(",");
                        f.targets[i] = new int[]{Integer.parseInt(xy[0]), Integer.parseInt(xy[1])};
                    }
                }
                effects.add(f);
                break;
            }
            case "RATTLE":
                effects.add(new Fx(m[0], x, y, "", 0, Long.parseLong(m[3])));
                break;
            case "AIM":
                effects.add(new Fx(m[0], x, y, m[3], Integer.parseInt(m[4]), Long.parseLong(m[5])));
                break;
            case "ZAP":
                effects.removeIf(f -> f.kind.equals("AIM") && f.x == x && f.y == y && f.dir.equals(m[3]));   // the Overlord aims four ways at once
                effects.add(new Fx(m[0], x, y, m[3], Integer.parseInt(m[4]), 350));
                break;
            case "SHOT":   // a player's blaster shot
                effects.add(new Fx(m[0], x, y, m[3], Integer.parseInt(m[4]), 260));
                break;
            case "HIT":
                effects.add(new Fx(m[0], x, y, "", 0, 600));
                break;
            case "SLAM":   // the Overlord's slam: radius (in len), lands in ms
                effects.add(new Fx(m[0], x, y, "", Integer.parseInt(m[3]), Long.parseLong(m[4])));
                break;
            case "BOOM":
                effects.removeIf(f -> f.kind.equals("SLAM") && f.x == x && f.y == y);
                effects.add(new Fx(m[0], x, y, "", Integer.parseInt(m[3]), 700));
                break;
            default:
        }
    }

    /** the effects still showing */
    public static synchronized List<Fx> effects() {
        long now = System.currentTimeMillis();
        effects.removeIf(f -> f.until < now - 100);
        return new ArrayList<>(effects);
    }

    public static synchronized Fx effectAt(String kind, int x, int y) {
        long now = System.currentTimeMillis();
        for (Fx f : effects)
            if (f.kind.equals(kind) && f.x == x && f.y == y && f.until > now)
                return f;
        return null;
    }

    private static java.util.HashSet<String> stone = new java.util.HashSet<>();
    private static final HashMap<String, Long> hotSince = new HashMap<>();

    /** "<eruption lava> <stone>", each x,y;x,y;... or NONE */
    public static synchronized void setHot(String data) {
        String[] m = data.split(" ");
        hot = tiles(m[0]);
        stone = tiles(m.length > 1 ? m[1] : "NONE");
        long now = System.currentTimeMillis();
        for (String k : hot)
            hotSince.putIfAbsent(k, now);
        hotSince.keySet().retainAll(hot);
    }

    private static java.util.HashSet<String> tiles(String list) {
        java.util.HashSet<String> s = new java.util.HashSet<>();
        if (!list.equals("NONE"))
            for (String xy : list.split(";"))
                if (!xy.isEmpty())
                    s.add(xy);
        return s;
    }

    public static synchronized boolean hot(int x, int y) { return hot.contains(x + "," + y); }
    /** eruption lava that landed in the last moment and a half: still bright */
    public static synchronized boolean freshHot(int x, int y) { Long t = hotSince.get(x + "," + y); return t != null && System.currentTimeMillis() - t < 1500; }
    public static synchronized boolean stone(int x, int y) { return stone.contains(x + "," + y); }
    public static synchronized String deathCause() { return deathCause; }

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

    public static synchronized void setAlive(int id, boolean a, String cause) {
        Boolean was = aliveMap.get(id);
        aliveMap.put(id, a);
        if (id == me && was != null && was && !a && inGame()) {
            diedAt = System.currentTimeMillis();
            deathCause = cause == null ? "LAVA" : cause;
        }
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
            if (x != p.x || y != p.y)
                p.face = Math.abs(x - p.x) > Math.abs(y - p.y) ? (x > p.x ? "E" : "W") : (y > p.y ? "S" : "N");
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
        worldN = 1;
        stepMs = 110;
        npcs.clear();
        effects.clear();
        hot.clear();
        stone.clear();
        hotSince.clear();
        mode = "MENU";
        roster.clear();
    }
}
