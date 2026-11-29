/*
    Game.java
    The "Game" client state
    Written by Kane Templeton Jan 17, 2019

    2019: "This is not even remotely developed." It drew "render gameplay here".
    2026: it draws the world the server sends (game/World.java): the map, every
    player on it, and chat. Arrow keys walk, Enter starts and sends a chat line.
 */
package client.game.state;

import client.Main;
import client.Packet;
import client.game.World;
import client.game.gfx.Assets;
import client.game.gfx.ButtonHandler;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.event.KeyEvent;
import java.util.List;

public class Game extends ClientState {

    public static final int TILE = 32, MAP_Y = 60, CHAT_Y = 508;
    private static final long STEP_MS = 120;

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

        // top bar
        g.setColor(new Color(0x111111));
        g.fillRect(0, 0, 800, MAP_Y);
        g.setFont(new Font(Font.DIALOG, Font.PLAIN, 14));
        World.Player mine = World.myPlayer();
        List<World.Player> players = World.players();
        g.setColor(Color.white);
        if (mine != null)
            g.drawString(mine.name + "    x " + mine.x + "   y " + mine.y, 14, 26);
        g.setColor(NOTICE);
        g.drawString(players.size() + (players.size() == 1 ? " player" : " players") + " in the world", 14, 46);

        // map
        if (World.hasMap()) {
            for (int y = 0; y < World.height(); y++) {
                for (int x = 0; x < World.width(); x++) {
                    int px = x * TILE, py = MAP_Y + y * TILE;
                    switch (World.tile(x, y)) {
                        case '#':
                            g.setColor(ROCK); g.fillRect(px, py, TILE, TILE);
                            g.setColor(ROCK_TOP); g.fillRect(px + 3, py + 3, TILE - 10, TILE - 12);
                            break;
                        case '~':
                            g.setColor(WATER); g.fillRect(px, py, TILE, TILE);
                            g.setColor(WAVE); g.fillRect(px + 6, py + 10, 12, 2); g.fillRect(px + 16, py + 21, 10, 2);
                            break;
                        case '=':
                            g.setColor(PATH); g.fillRect(px, py, TILE, TILE);
                            break;
                        default:
                            g.setColor(GRASS); g.fillRect(px, py, TILE, TILE);
                            if ((x * 7 + y * 13) % 5 == 0) { g.setColor(BLADE); g.fillRect(px + 12, py + 14, 3, 6); }
                    }
                }
            }
        }

        // players
        g.setFont(new Font(Font.DIALOG, Font.PLAIN, 11));
        for (World.Player p : players) {
            p.dx = glide(p.dx, p.x, dt);
            p.dy = glide(p.dy, p.y, dt);
            int px = (int) Math.round(p.dx * TILE), py = MAP_Y + (int) Math.round(p.dy * TILE);
            if (Assets.alien != null)
                g.drawImage(Assets.alien, px, py, TILE, TILE, null);
            else {
                g.setColor(Color.blue);
                g.fillRect(px + 6, py + 6, 20, 20);
            }
            int w = g.getFontMetrics().stringWidth(p.name);
            g.setColor(Color.black);
            g.drawString(p.name, px + TILE / 2 - w / 2 + 1, py - 2);
            g.setColor(p.id == World.me() ? Color.white : NAME);
            g.drawString(p.name, px + TILE / 2 - w / 2, py - 3);
        }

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

    // glide a drawn coordinate toward the real one; a step takes about 110 ms
    private static double glide(double drawn, int real, double dt) {
        double d = real - drawn, step = dt * 10;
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
        }
        long now = System.currentTimeMillis();
        if (dir != null && now - lastStep >= STEP_MS) { // holding a key repeats it; the server allows a step every 110 ms
            lastStep = now;
            Main.serverClient.outputHandler.sendMessage(Packet.MOVE, dir);
        }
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
