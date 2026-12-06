/*
    Game.java
    The "Game" client state
    Written by Kane Templeton Jan 17, 2019

    2019: "This is not even remotely developed." It drew "render gameplay here".
    2026: it draws the world the server sends (game/World.java): the map, every
    player on it, and chat. Arrow keys walk, Enter starts and sends a chat line.
    And it is THE FLOOR IS LAVA: bubbling tiles, lava, ghosts, and the results,
    in eight worlds (WorldArt.java draws them).
 */
package client.game.state;

import client.Main;
import client.Packet;
import client.game.World;
import client.game.gfx.Assets;
import client.game.gfx.ButtonHandler;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.event.KeyEvent;
import java.util.List;

public class Game extends ClientState {

    public static final int TILE = 32, MAP_Y = 60, CHAT_Y = 508;

    private boolean chatting = false;
    private String chatText = "";
    private long lastStep = 0, lastFrame = System.currentTimeMillis();

    private static final Color ROCK = new Color(0x5b5b5b), ROCK_TOP = new Color(0x747474);
    private static final Color WATER = new Color(0x1d4fb8), WAVE = new Color(0x3f6fd6);
    private static final Color GRASS = new Color(0x2f7d32), BLADE = new Color(0x3d9140);
    private static final Color PATH = new Color(0x9c7a45), NAME = new Color(0xffe27a), NOTICE = new Color(0x8a8a8a), CHAT_NAME = new Color(0x7fd1ff);

    public Game() {
    }

    @Override
    public void renderDetails(Graphics g) {
        long now = System.currentTimeMillis();
        double dt = Math.min(0.1, (now - lastFrame) / 1000.0);
        lastFrame = now;
        Lobby.clearHits();
        if (World.mode().equals("MENU")) {   // after logging in: single player or multiplayer
            Lobby.menu((Graphics2D) g, now);
            drawChat(g, now);
            return;
        }

        // top bar: the game on the left, you on the right
        g.setColor(new Color(0x111111));
        g.fillRect(0, 0, 800, MAP_Y);
        int wn = World.worldN();
        if (wn == 6)
            WorldArt.space((Graphics2D) g);
        World.Player mine = World.myPlayer();
        List<World.Player> players = World.players();
        String phase = World.phase();
        boolean myAlive = World.isAlive(World.me());
        boolean showing = World.inGame() || phase.equals("OVER");
        g.setColor(LAVA_TEXT);
        g.setFont(new Font(Font.DIALOG, Font.BOLD, 18));
        g.drawString("THE FLOOR IS LAVA", 14, 24);
        String[] st = status(phase, myAlive);
        g.setColor(new Color(Integer.parseInt(st[1], 16)));
        g.setFont(new Font(Font.DIALOG, Font.BOLD, 16));
        g.drawString(st[0], 14, 47);
        g.setFont(new Font(Font.DIALOG, Font.PLAIN, 15));
        String wname = World.WORLD_NAMES[wn - 1];
        String info = showing ? wname + "   Round " + World.round() + "   " + World.aliveCount() + "/" + World.playing() + " alive" : wname + "   " + players.size() + " online";
        g.setColor(Color.white);
        g.drawString(info, 685 - g.getFontMetrics().stringWidth(info), 24);
        if (mine != null) {
            String me = mine.name + "  (" + mine.x + ", " + mine.y + ")";
            g.setFont(new Font(Font.DIALOG, Font.PLAIN, 13));
            g.setColor(NOTICE);
            g.drawString(me, 685 - g.getFontMetrics().stringWidth(me), 47);
        }

        // map (in Chaos, sometimes mirrored, players and all)
        java.awt.geom.AffineTransform unmirrored = ((Graphics2D) g).getTransform();
        boolean mirrored = wn == 8 && now < World.mirrorUntil();
        if (mirrored) { ((Graphics2D) g).translate(800, 0); ((Graphics2D) g).scale(-1, 1); }
        if (World.hasMap()) {
            for (int y = 0; y < World.height(); y++) {
                for (int x = 0; x < World.width(); x++) {
                    int px = x * TILE, py = MAP_Y + y * TILE;
                    WorldArt.tile((Graphics2D) g, wn, World.tile(x, y), x, y, px, py, now);
                    if (World.lava(x, y) || World.freshHot(x, y))
                        drawLava(g, px, py, x, y, now);                        // fresh eruption lava is bright...
                    else if (World.hot(x, y))
                        WorldArt.river((Graphics2D) g, x, y, px, py, now);     // ...then it crusts over
                    else if (World.stone(x, y))
                        WorldArt.stone((Graphics2D) g, x, y, px, py);
                    else if (World.bubbling(x, y))
                        drawBubbles(g, px, py, x, y, now);
                }
            }
        }

        // a volcano's warning glow spills over its neighbours: draw rumbling volcanoes again on top
        for (World.Fx f : World.effects())
            if (f.kind.equals("RUMBLE") && f.until > now) {
                WorldArt.volcano((Graphics2D) g, f.x, f.y, f.x * TILE, MAP_Y + f.y * TILE, now);
                WorldArt.landing((Graphics2D) g, f, now);
            }
        WorldArt.slams((Graphics2D) g, now);
        WorldArt.lasers((Graphics2D) g, now);
        WorldArt.npcs((Graphics2D) g, dt, now);

        // players: the dead and the spectators are ghosts
        Graphics2D g2 = (Graphics2D) g;
        g.setFont(new Font(Font.DIALOG, Font.PLAIN, 11));
        for (World.Player p : players) {
            double speed = Math.max(4.4, 1000.0 / World.stepMs()) * 1.1 + (World.worldN() == 2 ? 3 : 0);
            p.dx = glide(p.dx, p.x, dt, speed);
            p.dy = glide(p.dy, p.y, dt, speed);
            int px = (int) Math.round(p.dx * TILE), py = MAP_Y + (int) Math.round(p.dy * TILE);
            boolean ghost = showing && !World.isAlive(p.id) || World.rosterOf(p.id) == 'S';
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, ghost ? 0.35f : 1f));
            if (World.worldN() == 7)
                WorldArt.ghost(g2, p, px, py, now);
            else {
                if (World.worldN() == 8) {                    // Chaos: a halo that never settles on a colour
                    g.setColor(Color.getHSBColor((float) (((now / 4.0 + p.dx * 40) % 360) / 360), 1f, 1f));
                    g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, ghost ? 0.15f : 0.45f));
                    int r = (int) (17 + 3 * Math.sin(now / 120.0));
                    g.fillOval(px + 16 - r, py + 16 - r, r * 2, r * 2);
                    g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, ghost ? 0.35f : 1f));
                }
                if (Assets.alien != null)
                    g.drawImage(Assets.alien, px, py, TILE, TILE, null);
                else {
                    g.setColor(Color.blue);
                    g.fillRect(px + 6, py + 6, 20, 20);
                }
            }
            int w = g.getFontMetrics().stringWidth(p.name);
            g.setColor(Color.black);
            g.drawString(p.name, px + TILE / 2 - w / 2 + 1, py - 2);
            g.setColor(p.id == World.me() ? Color.white : NAME);
            g.drawString(p.name, px + TILE / 2 - w / 2, py - 3);
            g2.setComposite(AlphaComposite.SrcOver);
        }

        if (World.hasMap() && wn == 8)
            WorldArt.drips(g2, now);
        g2.setTransform(unmirrored);
        if (World.hasMap()) {
            WorldArt.skies(g2, now);   // the moon: UFOs and their beams, shots, your blaster
            WorldArt.moonHud(g2, now);
            WorldArt.waterHud(g2, now);
            WorldArt.chaosHud(g2, now);
        }

        // you fell in
        long died = World.diedAt();
        String[] over = World.over();
        if (died > 0 && now - died < 2200 && !(over != null && phase.equals("OVER"))) {
            float a = 1f - (now - died) / 2200f;
            g.setColor(new Color(1f, 0.15f, 0f, 0.35f * a));
            g.fillRect(0, MAP_Y, 800, CHAT_Y - MAP_Y);
            g.setColor(new Color(1f, 1f, 1f, a));
            centered(g, deathText(World.deathCause()), 300, new Font(Font.DIALOG, Font.BOLD, 44));
        }

        if (over != null && phase.equals("OVER"))
            drawOver(g, over, now);
        if (phase.equals("PICK"))
            WorldArt.picker((Graphics2D) g, now);

        if (World.mode().equals("MULTI") && (phase.equals("WAIT") || phase.equals("LOBBY") || phase.equals("IDLE")))
            Lobby.lobby((Graphics2D) g);
        drawChat(g, now);
        Lobby.menuButton((Graphics2D) g);
    }

    private void drawChat(Graphics g, long now) {
        // chat
        g.setColor(new Color(0x0b0b0b));
        g.fillRect(0, CHAT_Y, 800, 600 - CHAT_Y);
        g.setFont(new Font(Font.DIALOG, Font.PLAIN, 13));
        List<String[]> lines = World.lastChat(4);
        for (int i = 0; i < lines.size(); i++) {
            String name = lines.get(i)[0], text = lines.get(i)[1];
            int y = CHAT_Y + 18 + i * 17;
            String label = name.isEmpty() ? "" : name + ": ";
            g.setColor(name.isEmpty() ? NOTICE : CHAT_NAME);
            g.drawString(label, 10, y);
            g.setColor(name.isEmpty() ? NOTICE : Color.white);
            g.drawString(text, 10 + g.getFontMetrics().stringWidth(label), y);
        }
        g.setColor(chatting ? Color.white : Color.gray);
        g.drawString(chatting ? "> " + chatText + ((now / 500) % 2 == 0 ? "|" : "") : "Press Enter to chat", 10, 592);
    }

    private static final Color LAVA_TEXT = new Color(0xff5a1f);
    public static volatile boolean repeat;   // the key just pressed was already down (set by KeyManager)

    private static String deathText(String cause) {
        switch (cause) {
            case "ERUPTION": return "CAUGHT IN THE ERUPTION";
            case "CAR": return "CRUSHED BY A CAR";
            case "SNAKE": return "BITTEN BY A SNAKE";
            case "ALIEN": return "SLICED BY AN ALIEN";
            case "LASER": return "ZAPPED BY A LASER";
            case "CRATER": return "YOU FELL INTO A CRATER";
            case "UFO": return "ABDUCTED BY A UFO";
            case "BOSS": return "TORN APART BY THE OVERLORD";
            case "SLAM": return "FLATTENED BY THE OVERLORD";
            case "THIRST": return "YOU DIED OF THIRST";
            case "MUGGER": return "STABBED BY A MUGGER";
            case "PACMAN": return "CAUGHT BY PAC-MAN";
            case "ENTITY": return "TAKEN BY AN ENTITY";
            case "DOPPEL": return "YOU MET YOUR DOPPELGANGER";
            default: return "YOU FELL IN THE LAVA";
        }
    }

    private static String[] status(String phase, boolean alive) {
        long secs = (World.msLeft() + 999) / 1000;
        switch (phase) {
            case "PICK": return new String[]{"Pick a world", "ffd27a"};
            case "WAIT":
                char r = World.rosterOf(World.me());
                return r == 'S' ? new String[]{"Spectating", "4fc3f7"} : new String[]{r == 'R' ? "Ready. Waiting for the others..." : World.voteOf(World.me()) > 0 ? "Click Ready when you are" : "Vote for a world, then Ready", "ffd27a"};
            case "LOBBY": return new String[]{"Next game in " + secs + "...", "ffd27a"};
            case "READY": return alive ? new String[]{"Watch the floor...", "ffffff"} : new String[]{"Spectating", "9a9a9a"};
            case "BUBBLE": return alive ? new String[]{"Remember the bubbling tiles!", "ffb347"} : new String[]{"Spectating", "9a9a9a"};
            case "CALM": return alive ? new String[]{"Get off them! " + secs, "ff7043"} : new String[]{"Spectating", "9a9a9a"};
            case "LAVA": return alive ? new String[]{"THE FLOOR IS LAVA!", "ff3d00"} : new String[]{"Spectating", "9a9a9a"};
            case "OVER": return new String[]{"Game over", "ffd27a"};
            default: return new String[]{"Waiting for players", "9a9a9a"};
        }
    }

    // a tile about to turn: the tile stays as it is, with little bubbles rising out of it and popping
    private static void drawBubbles(Graphics g, int px, int py, int x, int y, long now) {
        Graphics2D g2 = (Graphics2D) g;
        g2.setStroke(new BasicStroke(1.5f));
        for (int i = 0; i < 4; i++) {
            double ph = ((now / 900.0) + i / 4.0 + ((x * 7 + y * 3) % 10) / 10.0) % 1;
            double bx = px + 5 + ((i * 13 + x * 5 + y * 3) % 22), by = py + TILE - 5 - ph * (TILE - 12);
            double r = 2 + 3 * ph;
            float a = (float) (ph < 0.85 ? 0.9 : (1 - ph) / 0.15 * 0.9);
            if (ph > 0.85)
                r += (ph - 0.85) * 20;   // the pop
            java.awt.geom.Ellipse2D.Double e = new java.awt.geom.Ellipse2D.Double(bx - r, by - r, r * 2, r * 2);
            Color bc = World.worldN() == 2 ? new Color(38, 50, 56) : Color.white;   // white bubbles vanish on snow
            g2.setColor(new Color(bc.getRed(), bc.getGreen(), bc.getBlue(), (int) (255 * 0.25f * a)));
            g2.fill(e);
            g2.setColor(new Color(bc.getRed(), bc.getGreen(), bc.getBlue(), (int) (255 * a)));
            g2.draw(e);
            if (ph < 0.85)
                g2.fill(new java.awt.geom.Rectangle2D.Double(bx - r * 0.5, by - r * 0.6, 1.5, 1.5));
        }
        g2.setStroke(new BasicStroke(1));
    }

    // lava: hot, moving, bright
    static void drawLava(Graphics g, int px, int py, int x, int y, long now) {
        Graphics2D g2 = (Graphics2D) g;
        float mid = (float) (0.5 + 0.3 * Math.sin(now / 250.0 + x + y));
        g2.setPaint(new LinearGradientPaint(px, py, px + TILE, py + TILE, new float[]{0f, mid, 1f},
                new Color[]{new Color(0xff3d00), new Color(0xffab00), new Color(0xd50000)}));
        g2.fillRect(px, py, TILE, TILE);
        g.setColor(new Color(1f, 0.96f, 0.62f, 0.8f));
        int o = (int) ((now / 90 + x * 9 + y * 5) % TILE);
        g.fillRect(px + (o % 20) + 4, py + 8, 6, 3);
        g.fillRect(px + ((o + 13) % 22) + 3, py + 21, 8, 3);
    }

    // the results, and a celebration if you just set the world record
    private static void drawOver(Graphics g, String[] over, long now) {
        boolean record = over[2].equals("1");
        int bw = 700, bh = record ? 250 : 180, bx = 50, by = MAP_Y + (CHAT_Y - MAP_Y - bh) / 2;
        g.setColor(new Color(0f, 0f, 0f, 0.8f));
        g.fillRect(bx, by, bw, bh);
        Graphics2D g2 = (Graphics2D) g;
        g2.setStroke(new BasicStroke(record ? 6 : 3));
        g.setColor(record ? Color.getHSBColor((now / 6 % 360) / 360f, 0.9f, 1f) : LAVA_TEXT);
        g.drawRect(bx, by, bw, bh);
        g2.setStroke(new BasicStroke(1));
        int y = by + 58;
        if (record) {
            g.setColor(Color.getHSBColor((now / 4 % 360) / 360f, 0.8f, 1f));
            centered(g, "CONGRATULATIONS!", y, new Font(Font.DIALOG, Font.BOLD, 40));
            g.setColor(Color.white);
            centered(g, "NEW WORLD RECORD", y + 44, new Font(Font.DIALOG, Font.BOLD, 26));
            y += 96;
        }
        g.setColor(new Color(0xffd27a));
        centered(g, over[0], y, new Font(Font.DIALOG, Font.BOLD, 30));
        g.setColor(Color.white);
        centered(g, over[1], y + 42, new Font(Font.DIALOG, Font.PLAIN, 17));
        g.setColor(NOTICE);
        centered(g, "Next game in " + (World.msLeft() + 999) / 1000 + "...", by + bh - 18, new Font(Font.DIALOG, Font.PLAIN, 14));
    }

    // centre text on the 800-wide screen, shrinking it until it fits
    static void centered(Graphics g, String text, int y, Font f) {
        Font font = f;
        while (g.getFontMetrics(font).stringWidth(text) > 650 && font.getSize() > 10)
            font = font.deriveFont((float) font.getSize() - 2);
        g.setFont(font);
        g.drawString(text, 400 - g.getFontMetrics().stringWidth(text) / 2, y);
    }

    // glide a drawn coordinate toward the real one at this many tiles a second
    static double glide(double drawn, int real, double dt, double speed) {
        double d = real - drawn, step = dt * speed;
        if (Math.abs(d) > 2 || Math.abs(d) <= step)
            return real;
        return drawn + (d > 0 ? step : -step);
    }

    /* keyPressed(code):
        arrow keys walk; Enter starts a chat line, and sends it.
        called by KeyManager while this state is showing.
    */
    public void keyPressed(int code) {
        if (chatting) {
            if (code == KeyEvent.VK_ENTER) {
                String t = chatText.trim();
                if (!t.isEmpty())
                    Main.serverClient.outputHandler.sendMessage(Packet.CHAT, t);
                chatText = "";
                chatting = false;
            } else if (code == KeyEvent.VK_ESCAPE) {
                chatText = "";
                chatting = false;
            } else if (code == KeyEvent.VK_BACK_SPACE && chatText.length() > 0) {
                chatText = chatText.substring(0, chatText.length() - 1);
            }
            return;
        }
        String dir = null;
        switch (code) {
            case KeyEvent.VK_UP: dir = "N"; break;
            case KeyEvent.VK_DOWN: dir = "S"; break;
            case KeyEvent.VK_LEFT: dir = "W"; break;
            case KeyEvent.VK_RIGHT: dir = "E"; break;
            case KeyEvent.VK_ENTER: chatting = true; return;
            case KeyEvent.VK_SPACE:   // the moon: fire your blaster, or, caught in a UFO's beam, one press toward breaking free
                if (World.beam(World.me()) != null) {
                    if (!repeat)
                        Main.serverClient.outputHandler.sendMessage(Packet.MASH, "");
                } else if (World.ammo() > 0 && World.isAlive(World.me()))
                    Main.serverClient.outputHandler.sendMessage(Packet.FIRE, "");
                return;
            case KeyEvent.VK_ESCAPE:
                if (!World.mode().equals("MENU"))
                    Main.serverClient.outputHandler.sendMessage(Packet.MODE, "MENU");
                return;
            default:
                if (code >= KeyEvent.VK_1 && code <= KeyEvent.VK_8 && World.phase().equals("PICK")) {
                    Main.serverClient.outputHandler.sendMessage(Packet.PICK, "" + (code - KeyEvent.VK_0));
                    return;
                }
                if (code >= KeyEvent.VK_1 && code <= KeyEvent.VK_8 && World.mode().equals("MULTI")
                        && (World.phase().equals("WAIT") || World.phase().equals("LOBBY"))
                        && World.rosterOf(World.me()) != ' ' && World.rosterOf(World.me()) != 'S') {
                    Lobby.voteKey(code - KeyEvent.VK_0);
                    return;
                }
        }
        long now = System.currentTimeMillis();
        if (dir != null && now - lastStep >= World.stepMs() + 10) { // holding a key repeats it; the server allows a step every 110 ms (240 on the moon)
            lastStep = now;
            World.setFacing(dir);   // the server aims your blaster the way you last walked
            Main.serverClient.outputHandler.sendMessage(Packet.MOVE, dir);
        }
    }

    /* click(x, y): picking a world */
    public void click(int x, int y) {
        if (Lobby.click(x, y))
            return;
        int n = WorldArt.cardAt(x, y);
        if (n > 0 && World.phase().equals("PICK"))
            Main.serverClient.outputHandler.sendMessage(Packet.PICK, "" + n);
    }

    /* keyTyped(c): a printable character while typing a chat line */
    public void keyTyped(char c) {
        if (!chatting || c < 32 || c == 127 || c == '[' || c == ']' || c == '%' || chatText.length() >= 80)
            return;
        chatText += c;
    }

    @Override
    public int[] buttons_to_activate() {
        return new int[]{ButtonHandler.LOGOUT};
    }

    /* logout():
        disconnect from game and return to the login state.
    */
    public void logout() {
        hide(ButtonHandler.LOGOUT); // otherwise it stays on the login screen
        World.clear();
        Main.gameClient.activateLoginState();
    }
}
