/*
    WorldArt.java
    How the six worlds of THE FLOOR IS LAVA look, and what lives in them:
    tiles, cars, snakes, aliens, volcano and burrow warnings, lasers, and the
    world picker. The same drawings as the browser client (web/game.js).
    Written by Kane Templeton, 2026
 */
package client.game.state;

import client.game.World;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;

public class WorldArt {

    static final int TILE = Game.TILE, MAP_Y = Game.MAP_Y;
    static final Color[] SKY = {c(0x2f7d32), c(0xe8eef5), c(0xe2c27d), c(0x3b3330), c(0x9e9e9e), c(0x8d8d8d)};
    static final Color[] CAR_COLORS = {c(0xe53935), c(0x1e88e5), c(0xfdd835), c(0x43a047), c(0xfb8c00), c(0x8e24aa), c(0xffffff), c(0x00acc1)};

    static Color c(int rgb) { return new Color(rgb); }
    static Color c(int rgb, double a) { return new Color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, (int) Math.max(0, Math.min(255, a * 255))); }

    static int hash(int x, int y) { return ((x * 73856093) ^ (y * 19349663)) & 0x7fffffff; }

    // ------------------------------------------------------------ tiles

    /** one tile of world n (1 to 6), the way that world looks */
    static void tile(Graphics2D g, int n, char t, int x, int y, int px, int py, long now) {
        int h = hash(x, y);
        if (n == 1) {                                         // the meadow: as it was
            switch (t) {
                case '#': g.setColor(c(0x5b5b5b)); g.fillRect(px, py, TILE, TILE); g.setColor(c(0x747474)); g.fillRect(px + 3, py + 3, TILE - 10, TILE - 12); break;
                case '~': g.setColor(c(0x1d4fb8)); g.fillRect(px, py, TILE, TILE); g.setColor(c(0x3f6fd6)); g.fillRect(px + 6, py + 10, 12, 2); g.fillRect(px + 16, py + 21, 10, 2); break;
                case '=': g.setColor(c(0x9c7a45)); g.fillRect(px, py, TILE, TILE); break;
                default: g.setColor(c(0x2f7d32)); g.fillRect(px, py, TILE, TILE); if ((x * 7 + y * 13) % 5 == 0) { g.setColor(c(0x3d9140)); g.fillRect(px + 12, py + 14, 3, 6); }
            }
            return;
        }
        g.setColor(SKY[n - 1]);
        g.fillRect(px, py, TILE, TILE);
        switch (t) {
            case '.':
                if (n == 2 && h % 3 == 0) { g.setColor(Color.white); g.fillRect(px + h % 24 + 3, py + (h >> 3) % 24 + 3, 2, 2); }
                else if (n == 3) { g.setColor(c(0xd4ae62)); g.setStroke(new BasicStroke(1.5f)); Path2D p = new Path2D.Double(); p.moveTo(px + 4, py + 12 + h % 8); p.quadTo(px + 16, py + 6 + h % 8, px + 28, py + 12 + h % 8); g.draw(p); }
                else if (n == 4) { g.setColor(c(0x4a403b)); g.fillRect(px + h % 26 + 2, py + (h >> 4) % 26 + 2, 3, 3); g.fillRect(px + (h >> 7) % 26 + 2, py + (h >> 2) % 26 + 2, 2, 2); }
                else if (n == 5) { g.setColor(c(0x8f8f8f)); g.setStroke(new BasicStroke(1)); g.drawRect(px, py, TILE - 1, TILE - 1); g.drawLine(px + 16, py, px + 16, py + TILE); }
                else if (n == 6 && h % 4 == 0) { g.setColor(c(0x7a7a7a)); g.setStroke(new BasicStroke(1.5f)); int r = 3 + h % 3; g.drawOval(px + 8 + h % 16 - r, py + 8 + (h >> 5) % 16 - r, r * 2, r * 2); }
                break;
            case '=':
                if (n == 5) {                                // a road with a dashed line along it
                    g.setColor(c(0x3a3a3a)); g.fillRect(px, py, TILE, TILE);
                    boolean horiz = World.tile(x - 1, y) == '=' || World.tile(x + 1, y) == '=', vert = World.tile(x, y - 1) == '=' || World.tile(x, y + 1) == '=';
                    g.setColor(c(0xf2c94c));
                    if (horiz && !vert) g.fillRect(px + 4, py + 15, 12, 2);
                    else if (vert && !horiz) g.fillRect(px + 15, py + 4, 2, 12);
                } else {
                    g.setColor(n == 2 ? c(0xc9d3de) : n == 3 ? c(0xc9a15e) : n == 4 ? c(0x5a4a40) : c(0x7c7c7c));
                    g.fillRect(px, py, TILE, TILE);
                }
                break;
            case '_':                                         // ice
                g.setColor(c(0x9fd3ee)); g.fillRect(px, py, TILE, TILE);
                g.setColor(c(0xffffff, 0.8)); g.setStroke(new BasicStroke(2));
                g.drawLine(px + 5 + h % 6, py + 24, px + 14 + h % 6, py + 15);
                g.drawLine(px + 16 + h % 5, py + 12, px + 22 + h % 5, py + 6);
                break;
            case '~':                                         // an oasis, a fountain
                g.setColor(n == 5 ? c(0x4fc3f7) : c(0x2a8fbf)); g.fillRect(px, py, TILE, TILE);
                g.setColor(c(0xffffff, 0.6)); int o = (int) ((now / 120 + x * 5) % 18);
                g.fillRect(px + 4 + o, py + 10, 8, 2); g.fillRect(px + 20 - o / 2, py + 22, 7, 2);
                break;
            case '#':
                if (n == 5) {                                // a building
                    int[] roofs = {0x6d4c41, 0x546e7a, 0x8d6e63, 0x455a64};
                    g.setColor(c(roofs[(x / 3 + y / 3) % 4])); g.fillRect(px, py, TILE, TILE);
                    g.setColor(h % 5 == 0 ? c(0xffe082) : c(0x263238)); g.fillRect(px + 6, py + 6, 7, 7);
                    g.setColor(h % 7 == 0 ? c(0xffe082) : c(0x263238)); g.fillRect(px + 19, py + 6, 7, 7);
                    g.setColor(c(0x263238)); g.fillRect(px + 6, py + 19, 7, 7); g.fillRect(px + 19, py + 19, 7, 7);
                } else {
                    int[][] rock = {{}, {0x7b8794, 0xf4f8fb}, {0xb5763d, 0xc98d55}, {0x1e1b1a, 0x2c2725}, {}, {0x5e5e5e, 0x737373}};
                    g.setColor(c(rock[n - 1][0])); g.fillRect(px + 1, py + 3, TILE - 2, TILE - 4);
                    g.setColor(c(rock[n - 1][1])); g.fillRect(px + 4, py + 4, TILE - 12, n == 2 ? 6 : TILE - 14);
                    if (n == 4 && h % 2 == 1) { g.setColor(c(0xff5722)); g.setStroke(new BasicStroke(1.5f)); g.drawPolyline(new int[]{px + 8, px + 14, px + 12}, new int[]{py + 26, py + 18, py + 12}, 3); }
                }
                break;
            case 'T':
                if (n == 3) {                                // a cactus
                    g.setColor(c(0x2e7d32)); g.fillRect(px + 13, py + 4, 7, 26); g.fillRect(px + 6, py + 12, 5, 4); g.fillRect(px + 6, py + 8, 4, 8); g.fillRect(px + 21, py + 15, 6, 4); g.fillRect(px + 23, py + 10, 4, 9);
                } else if (n == 5) {                         // a park tree
                    g.setColor(c(0x4c8c3a)); g.fillRect(px, py, TILE, TILE);
                    g.setColor(c(0x2e6b26)); g.fillOval(px + 4, py + 3, 24, 24);
                    g.setColor(c(0x3d8b30)); g.fillOval(px + 7, py + 6, 12, 12);
                } else {                                     // a pine with snow on it
                    g.setColor(c(0x5d4037)); g.fillRect(px + 14, py + 24, 4, 6);
                    g.setColor(c(0x1b5e20)); g.fillPolygon(new int[]{px + 16, px + 28, px + 4}, new int[]{py + 2, py + 25, py + 25}, 3);
                    g.setColor(Color.white); g.fillPolygon(new int[]{px + 16, px + 21, px + 11}, new int[]{py + 2, py + 11, py + 11}, 3);
                }
                break;
            case 'L':                                         // a lava river: darker and crusted, so the round's lava stands out
                river(g, x, y, px, py, now);
                break;
            case '<': case '>': case '^': case 'v': case '+':
                lane(g, t, x, y, px, py);
                break;
            case 'V':
                volcano(g, x, y, px, py, now);
                break;
            case 'o': {                                       // a snake's burrow
                World.Fx r = World.effectAt("RATTLE", x, y);
                int jx = r != null ? (int) Math.round(Math.sin(now / 30.0) * 2) : 0;
                g.setColor(c(0x5d4126)); g.fill(new Ellipse2D.Double(px + 5 + jx, py + 11, 22, 14));
                g.setColor(c(0x1a1209)); g.fill(new Ellipse2D.Double(px + 8 + jx, py + 14.5, 16, 9));
                if (r != null) {
                    g.setColor((now / 150) % 2 == 0 ? c(0xffea00) : c(0xff1744));
                    g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 20));
                    g.drawString("!", px + 13, py + 8);
                }
                break;
            }
            case 'O':                                         // a crater
                g.setColor(c(0x6f6f6f)); g.fillOval(px + 2, py + 2, 28, 28);
                g.setColor(c(0x4a4a4a)); g.fillOval(px + 7, py + 7, 20, 20);
                break;
            default:
        }
        g.setStroke(new BasicStroke(1));
    }

    static void river(Graphics2D g, int x, int y, int px, int py, long now) {
        int h = hash(x, y);
        g.setColor(c(0x8a1c00)); g.fillRect(px, py, TILE, TILE);
        int f = (int) ((now / 60 + y * 11) % TILE);
        g.setColor(c(0xe65100)); g.fillRect(px, py + (f + 4) % TILE, TILE, 3); g.fillRect(px, py + (f + 19) % TILE, TILE, 2);
        g.setColor(c(0x3e1000)); g.fillRect(px + h % 16, py + (h >> 3) % 18, 11, 7); g.fillRect(px + (h >> 5) % 18, py + (h >> 9) % 20 + 6, 8, 5);
        g.setColor(c(0xffab00, 0.5 + 0.4 * Math.sin(now / 300.0 + h))); g.fillRect(px + (h >> 2) % 24 + 2, py + (h >> 6) % 24 + 2, 3, 3);
    }

    /** eruption lava that has hardened: a lump of dark stone nobody can walk through */
    static void stone(Graphics2D g, int x, int y, int px, int py) {
        int h = hash(x, y);
        g.setColor(c(0x1c1a19)); g.fillRect(px, py, TILE, TILE);
        g.setColor(c(0x3d3936)); g.fillPolygon(new int[]{px + 3, px + 6 + h % 4, px + 20, px + 29, px + 28}, new int[]{py + 28, py + 6, py + 3, py + 10 + h % 5, py + 28}, 5);
        g.setColor(c(0x57514d)); g.fillRect(px + 9, py + 8, 9, 4);
        g.setColor(c(0x120f0e)); g.setStroke(new BasicStroke(1.5f)); g.drawPolyline(new int[]{px + 10, px + 15, px + 22}, new int[]{py + 27, py + 17, py + 15}, 3); g.setStroke(new BasicStroke(1));
    }

    /** a city road: asphalt, a double yellow line between its lanes, and arrows the way each lane goes */
    static void lane(Graphics2D g, char t, int x, int y, int px, int py) {
        g.setColor(c(0x3a3a3a)); g.fillRect(px, py, TILE, TILE);
        g.setColor(c(0xf2c94c));
        if (t == '<') g.fillRect(px, py + 30, TILE, 2);
        else if (t == '>') g.fillRect(px, py, TILE, 2);
        else if (t == 'v') g.fillRect(px + 30, py, 2, TILE);
        else if (t == '^') g.fillRect(px, py, 2, TILE);
        if (t != '+' && (x + y) % 3 == 0) {
            double ang = t == '>' ? 0 : t == 'v' ? Math.PI / 2 : t == '<' ? Math.PI : -Math.PI / 2;
            AffineTransform saved = g.getTransform();
            g.translate(px + 16, py + 16);
            g.rotate(ang);
            g.setColor(c(0xffffff, 0.55)); g.setStroke(new BasicStroke(2));
            g.drawLine(-6, 0, 6, 0); g.drawLine(2, -4, 6, 0); g.drawLine(6, 0, 2, 4);
            g.setStroke(new BasicStroke(1));
            g.setTransform(saved);
        }
    }

    /* a volcano; when it's about to erupt it shakes, glows and smokes */
    static void volcano(Graphics2D g, int x, int y, int px, int py, long now) {
        World.Fx r = World.effectAt("RUMBLE", x, y);
        int sx = r != null ? (int) Math.round(Math.sin(now / 25.0) * 2.5) : 0;
        if (r != null) {
            double k = 1 - (double) (r.until - now) / Math.max(1, r.until - r.at);
            g.setColor(c(0xff5000, 0.3 + 0.3 * k)); g.fillRect(px - 4, py - 4, TILE + 8, TILE + 8);
        }
        g.setColor(c(0x5d4037)); g.fillPolygon(new int[]{px - 2 + sx, px + 11 + sx, px + 21 + sx, px + 34 + sx}, new int[]{py + 32, py + 3, py + 3, py + 32}, 4);
        g.setColor(c(0x3e2723)); g.fillPolygon(new int[]{px + 16 + sx, px + 21 + sx, px + 34 + sx}, new int[]{py + 32, py + 3, py + 32}, 3);
        g.setColor(r != null ? Color.getHSBColor((float) ((10 + 20 * Math.sin(now / 60.0)) / 360), 1f, 1f) : c(0xff6d00));
        g.fillRect(px + 11 + sx, py + 2, 10, 4);
        g.setColor(c(0xff6d00)); g.fillRect(px + 13 + sx, py + 6, 3, 7); g.fillRect(px + 18 + sx, py + 6, 2, 4);
        if (r != null)
            for (int i = 0; i < 4; i++) {
                double sp = ((now / 600.0) + i / 4.0) % 1;
                g.setColor(c(0x5a5a5a, 0.7 * (1 - sp)));
                double rr = 4 + sp * 8;
                g.fill(new Ellipse2D.Double(px + 16 + Math.sin(i * 2 + now / 300.0) * 6 - rr, py + 4 - sp * 30 - rr, rr * 2, rr * 2));
            }
    }

    /** where a rumbling volcano's lava is about to land: a pulsing red square, and a shadow that grows as it falls */
    static void landing(Graphics2D g, World.Fx r, long now) {
        double k = Math.min(1, (double) (now - r.at) / Math.max(1, r.until - r.at));
        for (int[] t : r.targets) {
            int tx = t[0] * TILE, ty = MAP_Y + t[1] * TILE;
            g.setColor(c(0xff3d00, 0.18 + 0.22 * k + 0.1 * Math.sin(now / 70.0))); g.fillRect(tx, ty, TILE, TILE);
            g.setColor(c(0xffd200, 0.6 + 0.4 * Math.sin(now / 70.0))); g.setStroke(new BasicStroke(2)); g.drawRect(tx + 1, ty + 1, TILE - 2, TILE - 2); g.setStroke(new BasicStroke(1));
            g.setColor(c(0x1e0000, 0.25 + 0.35 * k));
            double rx = 4 + 9 * k, ry = 2 + 5 * k;
            g.fill(new Ellipse2D.Double(tx + 16 - rx, ty + 18 - ry, rx * 2, ry * 2));
        }
    }

    /** the moon has a black sky with stars and the Earth behind the top bar */
    static void space(Graphics2D g) {
        g.setColor(c(0x05060f)); g.fillRect(0, 0, 800, MAP_Y);
        for (int i = 0; i < 40; i++) {
            g.setColor(c(0xffffff, 0.3 + 0.7 * ((i * 37) % 10) / 10.0));
            g.fillRect((i * 97) % 800, (i * 53) % MAP_Y, 2, 2);
        }
        g.setColor(c(0x1e88e5)); g.fillOval(357, 15, 30, 30);
        g.setColor(c(0x43a047)); g.fillOval(360, 20, 12, 12); g.fillOval(374, 31, 8, 8);
    }

    // ------------------------------------------------------------ creatures

    static double speed(String kind) { return kind.equals("CAR") ? 4.2 : kind.equals("SNAKE") ? 2.8 : 1.8; }

    static void npcs(Graphics2D g, double dt, long now) {
        for (World.Npc n : World.npcs()) {
            n.dx = Game.glide(n.dx, n.x, dt, speed(n.kind));
            n.dy = Game.glide(n.dy, n.y, dt, speed(n.kind));
            double cx = n.dx * TILE + 16, cy = MAP_Y + n.dy * TILE + 16;
            double ang = n.dir == null ? 0 : n.dir.equals("N") ? -Math.PI / 2 : n.dir.equals("S") ? Math.PI / 2 : n.dir.equals("W") ? Math.PI : 0;
            AffineTransform saved = g.getTransform();
            g.translate(cx, cy);
            if (n.kind.equals("CAR")) {
                g.rotate(ang);
                g.setColor(new Color(0, 0, 0, 90)); g.fillRect(-14, -9, 30, 20);
                g.setColor(CAR_COLORS[n.id % CAR_COLORS.length]); g.fillRect(-15, -10, 30, 20);
                g.setColor(c(0x263238)); g.fillRect(2, -8, 7, 16); g.fillRect(-11, -8, 5, 16);
                g.setColor(c(0xfff59d)); g.fillRect(13, -9, 3, 4); g.fillRect(13, 5, 3, 4);
                g.setColor(c(0xb71c1c)); g.fillRect(-16, -9, 2, 4); g.fillRect(-16, 5, 2, 4);
            } else if (n.kind.equals("SNAKE")) {
                g.rotate(ang);
                g.setColor(c(0x558b2f)); g.setStroke(new BasicStroke(6, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                Path2D body = new Path2D.Double();
                for (int i = 0; i <= 10; i++) {
                    double sx = -14 + i * 2.6, sy = Math.sin(i * 0.9 - now / 90.0) * 4;
                    if (i == 0) body.moveTo(sx, sy); else body.lineTo(sx, sy);
                }
                g.draw(body);
                g.setStroke(new BasicStroke(1));
                g.setColor(c(0x33691e)); g.fill(new Ellipse2D.Double(7, -4.5, 12, 9));
                g.setColor(c(0xffeb3b)); g.fillRect(14, -3, 2, 2); g.fillRect(14, 1, 2, 2);
                if ((now / 200) % 2 == 1) { g.setColor(c(0xe53935)); g.drawLine(18, 0, 23, 0); g.drawLine(23, 0, 25, -2); g.drawLine(23, 0, 25, 2); }
            } else {                                          // an alien: green, big black eyes; it glows red when it aims
                if (World.effectAt("AIM", n.x, n.y) != null) { g.setColor(c(0xff1e1e, 0.3 + 0.3 * Math.sin(now / 50.0))); g.fillOval(-17, -17, 34, 34); }
                g.setColor(c(0x76ff03)); g.setStroke(new BasicStroke(2)); g.drawLine(-5, -10, -9, -16); g.drawLine(5, -10, 9, -16); g.setStroke(new BasicStroke(1));
                g.setColor(c(0xff1744)); g.fillOval(-11, -18, 4, 4); g.fillOval(7, -18, 4, 4);
                g.setColor(c(0x64dd17)); g.fill(new Ellipse2D.Double(-10, -12, 20, 18)); g.fillRect(-6, 4, 12, 9);
                g.setColor(Color.black);
                g.fill(AffineTransform.getRotateInstance(-0.4, -4, -4).createTransformedShape(new Ellipse2D.Double(-7.5, -9, 7, 10)));
                g.fill(AffineTransform.getRotateInstance(0.4, 4, -4).createTransformedShape(new Ellipse2D.Double(0.5, -9, 7, 10)));
                g.setColor(c(0x9e9e9e)); g.fillRect(6, 6, 9, 3);
            }
            g.setTransform(saved);
        }
    }

    /** an alien taking aim (a dashed red line down its row or column), then the beam */
    static void lasers(Graphics2D g, long now) {
        for (World.Fx f : World.effects()) {
            if (!f.kind.equals("AIM") && !f.kind.equals("ZAP"))
                continue;
            int vx = f.dir.equals("E") ? 1 : f.dir.equals("W") ? -1 : 0, vy = f.dir.equals("S") ? 1 : f.dir.equals("N") ? -1 : 0;
            int x0 = f.x * TILE + 16, y0 = MAP_Y + f.y * TILE + 16;
            if (f.kind.equals("AIM") && f.until > now) {
                g.setColor(c(0xff1744, 0.4 + 0.4 * Math.sin(now / 60.0)));
                g.setStroke(new BasicStroke(3, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10, new float[]{8, 6}, 0));
                g.drawLine(x0, y0, (f.x + vx * f.len) * TILE + 16, MAP_Y + (f.y + vy * f.len) * TILE + 16);
            } else if (f.kind.equals("ZAP") && f.until > now) {
                double k = (f.until - now) / 350.0;
                int x1 = (int) ((f.x + vx * (f.len + 0.5)) * TILE + 16), y1 = (int) (MAP_Y + (f.y + vy * (f.len + 0.5)) * TILE + 16);
                g.setColor(c(0xff1744, k)); g.setStroke(new BasicStroke(12)); g.drawLine(x0, y0, x1, y1);
                g.setColor(c(0xffffff, k)); g.setStroke(new BasicStroke(4)); g.drawLine(x0, y0, x1, y1);
            }
        }
        g.setStroke(new BasicStroke(1));
    }

    // ------------------------------------------------------------ the world picker

    static final List<Rectangle> cards = new ArrayList<>();

    /** alone between games: pick a world. Click a card, or press 1 to 6. */
    static void picker(Graphics2D g, long now) {
        int bx = 70, by = MAP_Y + 34, bw = 660, bh = 380;
        g.setColor(new Color(0, 0, 0, 210)); g.fillRect(bx, by, bw, bh);
        g.setColor(c(0xff5a1f)); g.setStroke(new BasicStroke(3)); g.drawRect(bx, by, bw, bh); g.setStroke(new BasicStroke(1));
        g.setColor(c(0xffd27a)); Game.centered(g, "Pick a world", by + 44, new Font(Font.DIALOG, Font.BOLD, 30));
        g.setColor(c(0x9a9a9a)); Game.centered(g, "Click one, or press 1 to 6.", by + 72, new Font(Font.DIALOG, Font.PLAIN, 15));
        synchronized (cards) {
            cards.clear();
            for (int i = 0; i < 6; i++) {
                int cx = bx + 30 + (i % 3) * 205, cy = by + 96 + (i / 3) * 135, cw = 190, ch = 120;
                cards.add(new Rectangle(cx, cy, cw, ch));
                g.setColor(SKY[i]); g.fillRect(cx, cy, cw, ch);
                preview(g, i + 1, cx, cy, cw, now);
                g.setColor(new Color(0, 0, 0, 158)); g.fillRect(cx, cy + ch - 46, cw, 46);
                boolean sel = World.worldN() == i + 1;
                g.setColor(sel ? c(0xffd27a) : c(0x555555)); g.setStroke(new BasicStroke(sel ? 3 : 1.5f)); g.drawRect(cx, cy, cw, ch); g.setStroke(new BasicStroke(1));
                g.setColor(Color.white); centeredIn(g, (i + 1) + ". " + World.WORLD_NAMES[i], cx + cw / 2, cy + ch - 26, new Font(Font.DIALOG, Font.BOLD, 18), cw - 10);
                g.setColor(c(0xcfcfcf)); centeredIn(g, World.WORLD_BLURBS[i], cx + cw / 2, cy + ch - 8, new Font(Font.DIALOG, Font.PLAIN, 13), cw - 10);
            }
        }
    }

    /** the card under a click, 1 to 6, or 0 */
    public static int cardAt(int x, int y) {
        synchronized (cards) {
            for (int i = 0; i < cards.size(); i++)
                if (cards.get(i).contains(x, y))
                    return i + 1;
        }
        return 0;
    }

    static void preview(Graphics2D g, int n, int cx, int cy, int cw, long now) {
        String sample = new String[]{"", "..~~=..#....", ".._T..__....", "..T.o.=.....", "..LV..#.....", "<<<<<<>>>>>>", "..O.#......."}[n];
        Shape clip = g.getClip();
        g.clipRect(cx, cy, cw, 74);
        for (int i = 0; i < sample.length(); i++) {
            char t = sample.charAt(i);
            int tx = cx + 4 + (i % 6) * 31, ty = cy + 4 + (i / 6) * 34;
            if (t == 'V') { g.setColor(SKY[3]); g.fillRect(tx, ty, TILE, TILE); volcano(g, -9, -9, tx, ty, now); }
            else tile(g, n, t, 100 + i, 100 + i / 6, tx, ty, now);
        }
        g.setClip(clip);
    }

    static void centeredIn(Graphics2D g, String text, int x, int y, Font f, int maxW) {
        Font font = f;
        while (g.getFontMetrics(font).stringWidth(text) > maxW && font.getSize() > 9)
            font = font.deriveFont((float) font.getSize() - 1);
        g.setFont(font);
        g.drawString(text, x - g.getFontMetrics().stringWidth(text) / 2, y);
    }
}
