/*
    Lobby.java
    THE FLOOR IS LAVA: the menu after logging in (single player or multiplayer),
    the multiplayer lobby (who's here, who's ready, the vote for the next world,
    Ready and Spectate), and the
    Menu button. The same screens as the browser client (web/game.js).
    Written by Kane Templeton, 2026
 */
package client.game.state;

import client.Main;
import client.Packet;
import client.game.World;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class Lobby {

    /** something clickable drawn this frame */
    static class Hit {
        final Rectangle r;
        final String type, data;

        Hit(int x, int y, int w, int h, String type, String data) {
            r = new Rectangle(x, y, w, h);
            this.type = type;
            this.data = data;
        }
    }

    private static final List<Hit> hits = new ArrayList<>();

    static void clearHits() {
        synchronized (hits) { hits.clear(); }
    }

    /** a click: true if it pressed something drawn here */
    public static boolean click(int x, int y) {
        Hit pressed = null;
        synchronized (hits) {
            for (Hit h : hits)
                if (h.r.contains(x, y))
                    pressed = h;
        }
        if (pressed == null)
            return false;
        Main.serverClient.outputHandler.sendMessage(pressed.type, pressed.data);
        return true;
    }

    static void button(Graphics2D g, String label, int x, int y, int w, int h, Color fill, Color text, String type, String data) {
        g.setColor(fill); g.fillRect(x, y, w, h);
        g.setColor(new Color(0, 0, 0, 128)); g.setStroke(new BasicStroke(2)); g.drawRect(x, y, w, h); g.setStroke(new BasicStroke(1));
        g.setColor(text);
        WorldArt.centeredIn(g, label, x + w / 2, y + h / 2 + 6, new Font(Font.DIALOG, Font.BOLD, 18), w - 10);
        synchronized (hits) { hits.add(new Hit(x, y, w, h, type, data)); }
    }

    /** after logging in: alone, or with everyone else */
    static void menu(Graphics2D g, long now) {
        for (int x = 0; x < 25; x++)
            Game.drawLava(g, x * 32, 460, x, 0, now);
        g.setPaint(new GradientPaint(0, 80, new Color(0xffe082), 0, 140, new Color(0xd50000)));
        Game.centered(g, "THE FLOOR IS LAVA", 130, new Font(Font.SANS_SERIF, Font.BOLD, 54));
        int lobby = World.menuLobby();
        String multi = World.menuRunning() ? "A game is on: you'll watch it, then play the next one."
                : lobby > 0 ? lobby + (lobby == 1 ? " player" : " players") + " in the lobby." : "Nobody in the lobby yet. Go in and wait.";
        card(g, 80, "Single player", "Pick one of six worlds and go for its record.", new Color(0xff9800), "SOLO");
        card(g, 410, "Multiplayer", multi, new Color(0xff5a1f), "MULTI");
    }

    private static void card(Graphics2D g, int cx, String title, String text, Color c, String mode) {
        int cy = 200, cw = 310, ch = 220;
        g.setColor(new Color(0x1a1a1a)); g.fillRect(cx, cy, cw, ch);
        g.setColor(c); g.setStroke(new BasicStroke(3)); g.drawRect(cx, cy, cw, ch); g.setStroke(new BasicStroke(1));
        WorldArt.centeredIn(g, title, cx + cw / 2, cy + 70, new Font(Font.DIALOG, Font.BOLD, 34), cw - 20);
        g.setColor(new Color(0xcfcfcf));
        wrap(g, text, cx + cw / 2, cy + 115, cw - 40, new Font(Font.DIALOG, Font.PLAIN, 16));
        g.setColor(c); g.fillRect(cx + 60, cy + ch - 56, cw - 120, 40);
        g.setColor(new Color(0x1a1a1a));
        WorldArt.centeredIn(g, "Play", cx + cw / 2, cy + ch - 29, new Font(Font.DIALOG, Font.BOLD, 20), cw - 140);
        synchronized (hits) { hits.add(new Hit(cx, cy, cw, ch, Packet.MODE, mode)); }
    }

    private static void wrap(Graphics2D g, String text, int x, int y, int maxW, Font f) {
        g.setFont(f);
        String line = "";
        for (String w : text.split(" ")) {
            String t = line.isEmpty() ? w : line + " " + w;
            if (g.getFontMetrics().stringWidth(t) > maxW && !line.isEmpty()) {
                g.drawString(line, x - g.getFontMetrics().stringWidth(line) / 2, y);
                y += f.getSize() * 1.3;
                line = w;
            } else
                line = t;
        }
        if (!line.isEmpty())
            g.drawString(line, x - g.getFontMetrics().stringWidth(line) / 2, y);
    }

    /** the multiplayer lobby: who's here, who's ready, and your buttons */
    static void lobby(Graphics2D g) {
        Map<Integer, Character> roster = World.roster();
        char mine = World.rosterOf(World.me());
        int bx = 90, bw = 620, bh = 280, by = Game.CHAT_Y - bh - 10;
        g.setColor(new Color(0, 0, 0, 217)); g.fillRect(bx, by, bw, bh);
        g.setColor(new Color(0xff5a1f)); g.setStroke(new BasicStroke(3)); g.drawRect(bx, by, bw, bh); g.setStroke(new BasicStroke(1));
        int playing = 0, ready = 0;
        for (char c : roster.values()) {
            if (c != 'S') playing++;
            if (c == 'R') ready++;
        }
        g.setColor(new Color(0xffd27a)); g.setFont(new Font(Font.DIALOG, Font.BOLD, 20));
        g.drawString("Multiplayer lobby", bx + 16, by + 30);
        String msg = World.phase().equals("LOBBY") ? "Everyone's ready. Starting in " + (World.msLeft() + 999) / 1000 + "..."
                : playing < 2 ? "Waiting for another player..." : ready + " of " + playing + " ready";
        g.setColor(new Color(0xcfcfcf)); g.setFont(new Font(Font.DIALOG, Font.PLAIN, 15));
        g.drawString(msg, bx + bw - 16 - g.getFontMetrics().stringWidth(msg), by + 30);
        int i = 0;
        for (Map.Entry<Integer, Character> e : roster.entrySet()) {
            if (i >= 8)
                break;
            int x = bx + 16 + (i % 2) * 300, y = by + 60 + (i / 2) * 22;
            char st = e.getValue();
            g.setColor(st == 'R' ? new Color(0x66bb6a) : st == 'S' ? new Color(0x4fc3f7) : new Color(0x9a9a9a));
            g.setFont(new Font(Font.DIALOG, Font.BOLD, 13));
            g.drawString(st == 'R' ? "Ready" : st == 'S' ? "Watching" : "Not ready", x, y);
            g.setColor(e.getKey() == World.me() ? Color.white : new Color(0xffe27a));
            g.setFont(new Font(Font.DIALOG, Font.PLAIN, 15));
            g.drawString(World.nameOf(e.getKey()), x + 92, y);
            i++;
        }
        if (roster.size() > 8) {
            g.setColor(Color.gray);
            g.drawString("and " + (roster.size() - 8) + " more", bx + 16, by + 60 + 4 * 22);
        }
        votes(g, bx + 16, by + 60 + 4 * 22 + 4, bw - 32, 66, mine != 'S');
        int y0 = by + bh - 50;
        if (mine != 'S')
            button(g, mine == 'R' ? "Not ready" : "Ready", bx + 16, y0, 200, 40, mine == 'R' ? new Color(0x9e9e9e) : new Color(0x66bb6a), new Color(0x1a1a1a), Packet.READY, mine == 'R' ? "0" : "1");
        button(g, mine == 'S' ? "Play instead" : "Spectate", bx + 230, y0, 200, 40, new Color(0x4fc3f7), new Color(0x1a1a1a), Packet.SPECTATE, mine == 'S' ? "0" : "1");
        if (mine == 'S') {
            g.setColor(Color.gray); g.setFont(new Font(Font.DIALOG, Font.PLAIN, 13));
            g.drawString("You're watching the next game.", bx + 16, y0 + 25);
        }
    }

    /** the vote for the next world: click a card to vote for it, again to take the vote back (or press 1 to 6) */
    private static void votes(Graphics2D g, int x0, int y0, int w, int h, boolean canVote) {
        Map<Integer, Character> roster = World.roster();
        int[] count = new int[7];
        int most = 0, mine = World.voteOf(World.me());
        for (Map.Entry<Integer, Integer> e : World.votes().entrySet()) {
            Character st = roster.get(e.getKey());
            if (st != null && st != 'S' && e.getValue() >= 1 && e.getValue() <= 6)
                most = Math.max(most, ++count[e.getValue()]);
        }
        g.setColor(new Color(0xcfcfcf)); g.setFont(new Font(Font.DIALOG, Font.PLAIN, 13));
        g.drawString(!canVote ? "The players are voting for a world:" : mine > 0 ? "Your vote is in. Click it again to take it back."
                : "Vote for a world: click one, or press 1 to 6.", x0, y0 + 12);
        int gap = 8, cw = (w - 5 * gap) / 6, cy = y0 + 20, ch = h - 20;
        for (int n = 1; n <= 6; n++) {
            int cx = x0 + (n - 1) * (cw + gap);
            boolean mineHere = mine == n, lead = most > 0 && count[n] == most;
            g.setColor(WorldArt.SKY[n - 1]); g.fillRect(cx, cy, cw, ch);
            g.setColor(new Color(0, 0, 0, 168)); g.fillRect(cx, cy, cw, ch);
            g.setColor(mineHere ? new Color(0xffd27a) : lead ? new Color(0xff5a1f) : new Color(0x555555));
            g.setStroke(new BasicStroke(mineHere ? 3 : lead ? 2 : 1.5f)); g.drawRect(cx, cy, cw, ch); g.setStroke(new BasicStroke(1));
            g.setColor(Color.white);
            WorldArt.centeredIn(g, n + ". " + World.WORLD_NAMES[n - 1], cx + cw / 2, cy + ch / 2 - 2, new Font(Font.DIALOG, Font.BOLD, 14), cw - 8);
            g.setColor(count[n] > 0 ? (lead ? new Color(0xffd27a) : new Color(0xcfcfcf)) : new Color(0x8a8a8a));
            WorldArt.centeredIn(g, count[n] > 0 ? count[n] + (count[n] == 1 ? " vote" : " votes") : "no votes", cx + cw / 2, cy + ch / 2 + 15, new Font(Font.DIALOG, Font.PLAIN, 12), cw - 8);
            String rt = World.recordText(n, true);            // the multiplayer record, and who holds it
            if (!rt.isEmpty()) {
                g.setColor(new Color(0xffd27a));
                WorldArt.centeredIn(g, rt, cx + cw / 2, cy + ch - 5, new Font(Font.DIALOG, Font.PLAIN, 10), cw - 6);
            }
            if (canVote)
                synchronized (hits) { hits.add(new Hit(cx, cy, cw, ch, Packet.PICK, "" + (mineHere ? 0 : n))); }
        }
    }

    /** a key 1 to 6 in the multiplayer lobby: vote for that world, or take the vote back */
    public static void voteKey(int n) {
        Main.serverClient.outputHandler.sendMessage(Packet.PICK, "" + (World.voteOf(World.me()) == n ? 0 : n));
    }

    /** back to the menu, from anywhere */
    static void menuButton(Graphics2D g) {
        button(g, "Menu", 700, Game.CHAT_Y + 8, 92, 32, new Color(0x444444), Color.white, Packet.MODE, "MENU");
    }
}
