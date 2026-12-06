/*
    WorldArt.java
    How the eight worlds of THE FLOOR IS LAVA look, and what lives in them:
    tiles, cars, snakes, aliens, volcano and burrow warnings, lasers, and the
    world picker. The same drawings as the browser client (web/game.js).
    Written by Kane Templeton, 2026
 */
package client.game.state;

import client.game.World;
import client.game.gfx.Assets;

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
    static final Color[] SKY = {c(0x2f7d32), c(0xe8eef5), c(0xe2c27d), c(0x3b3330), c(0x9e9e9e), c(0x8d8d8d), c(0x000000), c(0x5b00c9)};
    static final Color[] GHOSTS = {c(0xff0000), c(0xffb8ff), c(0x00ffff), c(0xffb852), c(0x7cff4f), c(0xc48bff)};
    static final Color[] CAR_COLORS = {c(0xe53935), c(0x1e88e5), c(0xfdd835), c(0x43a047), c(0xfb8c00), c(0x8e24aa), c(0xffffff), c(0x00acc1)};

    static Color c(int rgb) { return new Color(rgb); }
    static Color c(int rgb, double a) { return new Color((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, (int) Math.max(0, Math.min(255, a * 255))); }

    static int hash(int x, int y) { return ((x * 73856093) ^ (y * 19349663)) & 0x7fffffff; }

    // ------------------------------------------------------------ tiles

    /** one tile of world n (1 to 8), the way that world looks */
    static void tile(Graphics2D g, int n, char t, int x, int y, int px, int py, long now) {
        int h = hash(x, y);
        if (n == 7) { pacTile(g, t, x, y, px, py, now); return; }
        if (n == 8) { chaosTile(g, t, x, y, px, py, now); return; }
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
            case 'O':                                         // a crater: a deep pit now (walk in and you fall in)
                g.setColor(c(0xbdbdbd)); g.fillOval(px, py, 30, 30);
                g.setColor(c(0x5a5a5a)); g.fillOval(px + 3, py + 3, 26, 26);
                g.setPaint(new java.awt.RadialGradientPaint(px + 17f, py + 18f, 11f, new float[]{0f, 0.7f, 1f}, new Color[]{Color.black, c(0x111111), c(0x3a3a3a)}));
                g.fillOval(px + 5, py + 6, 22, 22);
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

    // ------------------------------------------------------------ Pac-Man and Chaos (2026-12)

    static Color hsl(double hue, double sat, double light) {
        float h = (float) (((hue % 360) + 360) % 360 / 360.0);
        Color base = Color.getHSBColor(h, (float) sat, 1f);
        double l = light;   // a simple HSL-ish: mix the pure colour toward black or white
        int r = base.getRed(), gg = base.getGreen(), b = base.getBlue();
        if (l < 0.5) { r *= l * 2; gg *= l * 2; b *= l * 2; }
        else { r += (255 - r) * (l - 0.5) * 2; gg += (255 - gg) * (l - 0.5) * 2; b += (255 - b) * (l - 0.5) * 2; }
        return new Color(Math.min(255, r), Math.min(255, gg), Math.min(255, b));
    }

    /** Pac-Man: black floor, blue maze walls, the ghost house's pink door, the dots and blinking power pellets */
    static void pacTile(Graphics2D g, char t, int x, int y, int px, int py, long now) {
        g.setColor(Color.black); g.fillRect(px, py, TILE, TILE);
        if (t == '#') {
            int cx = px + 16, cy = py + 16;
            boolean any = false;
            g.setColor(c(0x2121de)); g.setStroke(new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int[][] dirs = {{0, -1}, {0, 1}, {-1, 0}, {1, 0}};
            for (int[] v : dirs) {
                int nx = x + v[0], ny = y + v[1];
                if (nx >= 0 && ny >= 0 && nx < World.width() && ny < World.height() && World.tile(nx, ny) == '#') {
                    g.drawLine(cx, cy, cx + v[0] * 16, cy + v[1] * 16);
                    any = true;
                }
            }
            if (!any) g.drawLine(cx - 6, cy, cx + 6, cy);
            g.setStroke(new BasicStroke(1));
        } else if (t == '-') {
            g.setColor(c(0xffb8de)); g.fillRect(px, py + 14, TILE, 4);
        } else if (t == 'H') {
            g.setColor(c(0x0a0a1a)); g.fillRect(px, py, TILE, TILE);
        }
        if (World.dot(x, y)) { g.setColor(c(0xffb8ae)); g.fillRect(px + 14, py + 14, 4, 4); }
        if (World.pellet(x, y) && (now / 250) % 2 == 1) { g.setColor(c(0xffb8ae)); g.fillOval(px + 9, py + 9, 14, 14); }
    }

    /** Chaos: the floor breathes through every colour; the walls are writhing dark shapes edged in neon */
    static void chaosTile(Graphics2D g, char t, int x, int y, int px, int py, long now) {
        double hue = x * 23 + y * 37 + now / 9.0 + 40 * Math.sin(now / 900.0 + x * 0.4);
        if (t == '#') {
            g.setColor(hsl(hue + 180, 0.7, 0.09)); g.fillRect(px, py, TILE, TILE);
            double r = 9 + 5 * Math.sin(now / 300.0 + x * 1.3 + y * 0.7);
            Path2D blob = new Path2D.Double();
            for (int i = 0; i <= 12; i++) {
                double a = i / 12.0 * Math.PI * 2, rr = r + 3 * Math.sin(a * 3 + now / 160.0);
                if (i == 0) blob.moveTo(px + 16 + Math.cos(a) * rr, py + 16 + Math.sin(a) * rr);
                else blob.lineTo(px + 16 + Math.cos(a) * rr, py + 16 + Math.sin(a) * rr);
            }
            g.setColor(hsl(hue, 1, 0.6)); g.setStroke(new BasicStroke(2)); g.draw(blob); g.setStroke(new BasicStroke(1));
            return;
        }
        g.setColor(hsl(hue, 0.85, (38 + 14 * Math.sin(now / 400.0 + (x + y) * 0.6)) / 100)); g.fillRect(px, py, TILE, TILE);
        double wob = 4 * Math.sin(now / 250.0 + x * 0.9 - y * 0.5), rr = 6 + 4 * Math.sin(now / 200.0 + x);
        g.setColor(hsl(hue + 120, 1, 0.75)); g.setStroke(new BasicStroke(1.5f));
        g.draw(new Ellipse2D.Double(px + 16 + wob - rr, py + 16 - wob - rr, rr * 2, rr * 2));
        g.setStroke(new BasicStroke(1));
    }

    /** Pac-Man: a player is a ghost in their own colour; blue and frightened (flashing white near the end) after a power pellet */
    static void ghost(Graphics2D g, World.Player p, int px, int py, long now) {
        long until = World.scaredUntil();
        boolean scared = now < until, ending = scared && until - now < 2000 && (now / 200) % 2 == 1;
        g.setColor(scared ? (ending ? Color.white : c(0x2121ff)) : GHOSTS[Math.abs(p.id) % GHOSTS.length]);
        int cx = px + 16, top = py + 4;
        boolean wave = (now / 150) % 2 == 1;
        Path2D body = new Path2D.Double();
        body.moveTo(cx - 11, top + 11);
        body.append(new java.awt.geom.Arc2D.Double(cx - 11, top, 22, 22, 180, -180, java.awt.geom.Arc2D.OPEN), true);
        body.lineTo(cx + 11, py + 28);
        for (int i = 0; i < 4; i++) {
            body.lineTo(cx + 11 - (i * 2 + 1) * 2.75, py + ((i % 2 == 1) == wave ? 24 : 28));
            body.lineTo(cx + 11 - (i + 1) * 5.5, py + 28);
        }
        body.closePath();
        g.fill(body);
        if (scared) {
            g.setColor(ending ? Color.red : c(0xffb8ae));
            g.fillRect(cx - 5, top + 8, 3, 3); g.fillRect(cx + 2, top + 8, 3, 3);
            for (int k = 0; k < 6; k++)
                g.drawLine((int) (cx - 7 + k * 2.33), top + 16 + (k % 2 == 1 ? -2 : 0), (int) (cx - 7 + (k + 1) * 2.33), top + 16 + (k % 2 == 0 ? -2 : 0));
        } else {
            int vx = p.face.equals("E") ? 2 : p.face.equals("W") ? -2 : 0, vy = p.face.equals("S") ? 2 : p.face.equals("N") ? -2 : 0;
            g.setColor(Color.white); g.fill(new Ellipse2D.Double(cx - 7.5, top + 5.5, 7, 9)); g.fill(new Ellipse2D.Double(cx + 0.5, top + 5.5, 7, 9));
            g.setColor(c(0x2121de)); g.fillOval(cx - 6 + vx, top + 8 + vy, 4, 4); g.fillOval(cx + 2 + vx, top + 8 + vy, 4, 4);
        }
    }

    /** Chaos: lava raining down. A shadow grows where it'll land, and the drop falls into it. */
    static void drips(Graphics2D g, long now) {
        for (long[] d : World.drips()) {
            double k = Math.min(1, (now - d[2]) / (double) Math.max(1, d[3] - d[2]));
            int cx = (int) d[0] * TILE + 16, cy = MAP_Y + (int) d[1] * TILE + 16;
            g.setColor(new Color(0, 0, 0, (int) (255 * (0.2 + 0.4 * k))));
            g.fill(new Ellipse2D.Double(cx - 4 - 10 * k, cy + 6 - 2 - 5 * k, 8 + 20 * k, 4 + 10 * k));
            g.setColor(c(0xff5000, 0.5 + 0.5 * Math.sin(now / 50.0))); g.setStroke(new BasicStroke(2)); g.drawRect(cx - 15, cy - 15, 30, 30); g.setStroke(new BasicStroke(1));
            if (k < 1) {
                int fy = (int) (cy - (1 - k) * 90);
                g.setColor(c(0xff6d00)); g.fillOval(cx - 6, fy - 6, 12, 12);
                g.setColor(c(0xffd600)); g.fillOval(cx - 4, fy - 4, 5, 5);
            }
        }
    }

    /** Chaos: the whole screen breathes, and when your controls flip you're told, back to front */
    static void chaosHud(Graphics2D g, long now) {
        if (World.worldN() != 8)
            return;
        float pulse = (float) (0.08 + 0.06 * Math.sin(now / 350.0));
        Color edge = hsl(now / 7.0 + 150, 1, 0.5);
        java.awt.RadialGradientPaint paint = new java.awt.RadialGradientPaint(400f, (float) (MAP_Y + 224 + 60 * Math.sin(now / 700.0)), 520f,
                new float[]{0f, 1f}, new Color[]{new Color(0, 0, 0, 0), new Color(edge.getRed(), edge.getGreen(), edge.getBlue(), (int) (pulse * 255))});
        java.awt.Paint old = g.getPaint();
        g.setPaint(paint); g.fillRect(0, MAP_Y, 800, Game.CHAT_Y - MAP_Y); g.setPaint(old);
        if (now < World.waveUntil()) {                       // a wave of reality: arrows the way it's pushing
            String d = World.waveDir();
            int vx = d.equals("E") ? 1 : d.equals("W") ? -1 : 0, vy = d.equals("S") ? 1 : d.equals("N") ? -1 : 0;
            double t = (now / 6.0) % 80;
            g.setColor(hsl(now / 3.0, 1, 0.7)); g.setStroke(new BasicStroke(4));
            for (int i = 0; i < 6; i++)
                for (int j = 0; j < 4; j++) {
                    int ax = (int) (60 + i * 140 + vx * t), ay = (int) (MAP_Y + 50 + j * 110 + vy * t);
                    g.drawLine(ax - vx * 18 - vy * 12, ay - vy * 18 - vx * 12, ax, ay);
                    g.drawLine(ax, ay, ax - vx * 18 + vy * 12, ay - vy * 18 + vx * 12);
                }
            g.setStroke(new BasicStroke(1));
        }
        if (World.slowUntil(World.me()) > now) {             // time drags for you
            g.setColor(new Color(120, 80, 255, (int) (255 * (0.12 + 0.06 * Math.sin(now / 300.0))))); g.fillRect(0, MAP_Y, 800, Game.CHAT_Y - MAP_Y);
            g.setColor(new Color(0, 0, 0, 140)); g.fillRect(250, Game.CHAT_Y - 52, 300, 34);
            g.setColor(c(0xd1c4ff)); centeredIn(g, "T I M E   D R A G S", 400, Game.CHAT_Y - 28, new Font(Font.DIALOG, Font.BOLD, 20), 290);
        }
        if (now < World.invertUntil()) {
            AffineTransform saved = g.getTransform();
            double s = 1 + 0.08 * Math.sin(now / 60.0);
            g.translate(400, MAP_Y + 40); g.scale(-s, s);        // the words are back to front too
            g.setColor(new Color(0, 0, 0, 140)); g.fillRect(-250, -26, 500, 40);
            g.setColor(hsl(now / 2.0, 1, 0.65));
            centeredIn(g, "CONTROLS REVERSED", 0, 6, new Font(Font.DIALOG, Font.BOLD, 26), 480);
            g.setTransform(saved);
        }
    }

    static double speed(String kind) { return kind.equals("CAR") ? 4.2 : kind.equals("SNAKE") ? 2.8 : kind.equals("UFO") ? 2.8 : kind.equals("BOSS") ? 2.6 : kind.equals("MUGGER") ? 3.2 : kind.equals("PACMAN") ? 9 : kind.equals("ENTITY") ? 4.5 : kind.equals("DOPPEL") ? 4 : 1.8; }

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
            } else if (n.kind.equals("BLASTER")) {          // a blaster lying on the ground: walk over it to pick it up
                double pulse = 0.5 + 0.5 * Math.sin(now / 180.0 + n.id);
                g.setColor(c(0xffd54f, 0.18 + 0.22 * pulse)); g.fill(new Ellipse2D.Double(-12 - 2 * pulse, -12 - 2 * pulse, 24 + 4 * pulse, 24 + 4 * pulse));
                gun(g, 0, 1, "E", 1.15);
                g.setColor(c(0xffd54f)); g.fillOval(4, -16, 12, 12);
                g.setColor(c(0x1a1200)); g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 9));
                String t = "" + n.shots; g.drawString(t, 10 - g.getFontMetrics().stringWidth(t) / 2, -7);
            } else if (n.kind.equals("UFO")) {
                // drawn above the players (skies)
            } else if (n.kind.equals("BOSS")) {
                overlord(g, n, now);
            } else if (n.kind.equals("ALIEN")) {              // an alien: green, big black eyes; it glows red when it aims
                if (World.effectAt("AIM", n.x, n.y) != null) { g.setColor(c(0xff1e1e, 0.3 + 0.3 * Math.sin(now / 50.0))); g.fillOval(-17, -17, 34, 34); }
                g.setColor(c(0x76ff03)); g.setStroke(new BasicStroke(2)); g.drawLine(-5, -10, -9, -16); g.drawLine(5, -10, 9, -16); g.setStroke(new BasicStroke(1));
                g.setColor(c(0xff1744)); g.fillOval(-11, -18, 4, 4); g.fillOval(7, -18, 4, 4);
                g.setColor(c(0x64dd17)); g.fill(new Ellipse2D.Double(-10, -12, 20, 18)); g.fillRect(-6, 4, 12, 9);
                g.setColor(Color.black);
                g.fill(AffineTransform.getRotateInstance(-0.4, -4, -4).createTransformedShape(new Ellipse2D.Double(-7.5, -9, 7, 10)));
                g.fill(AffineTransform.getRotateInstance(0.4, 4, -4).createTransformedShape(new Ellipse2D.Double(0.5, -9, 7, 10)));
                g.setColor(c(0x9e9e9e)); g.fillRect(6, 6, 9, 3);
                if (n.max > 1 && n.hp < n.max) {              // hurt: how many more shots it takes
                    g.setColor(new Color(0, 0, 0, 180)); g.fillRect(-12, -24, 24, 5);
                    g.setColor(c(0x76ff03)); g.fillRect(-11, -23, (int) Math.round(22.0 * n.hp / n.max), 3);
                }
            } else if (n.kind.equals("PACMAN")) {             // Pac-Man: chomping, facing the way he's going
                double mouth = 0.25 + 0.25 * Math.abs(Math.sin(now / 70.0));
                g.rotate(ang);
                g.setColor(c(0xffff00));
                g.fill(new java.awt.geom.Arc2D.Double(-13, -13, 26, 26, mouth * 180, 360 - mouth * 360, java.awt.geom.Arc2D.PIE));
                if (n.hp == 1) { g.setColor(c(0xff3c00, 0.5 + 0.5 * Math.sin(now / 60.0))); g.setStroke(new BasicStroke(2)); g.drawOval(-15, -15, 30, 30); g.setStroke(new BasicStroke(1)); }
            } else if (n.kind.equals("ENTITY")) {             // an entity: a spinning, flickering many-pointed thing with one eye
                java.awt.Composite oldC = g.getComposite();
                g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, (float) (0.55 + 0.45 * Math.abs(Math.sin(now / 130.0 + n.id)))));
                AffineTransform spin = g.getTransform();
                g.rotate(now / 400.0 + n.id);
                for (int ring = 2; ring >= 0; ring--) {
                    int pts = 5 + ring * 2;
                    double R = 7 + ring * 5;
                    Path2D star = new Path2D.Double();
                    for (int k = 0; k <= pts * 2; k++) {
                        double a = k * Math.PI / pts, rr = k % 2 == 1 ? R * 0.45 : R;
                        if (k == 0) star.moveTo(Math.cos(a) * rr, Math.sin(a) * rr); else star.lineTo(Math.cos(a) * rr, Math.sin(a) * rr);
                    }
                    g.setColor(hsl(now / 5.0 + ring * 90 + n.id * 40, 1, 0.55 + ring * 0.05));
                    g.fill(star);
                }
                g.setTransform(spin);
                g.setColor(Color.white); g.fill(new Ellipse2D.Double(-5, -3.5, 10, 7));
                g.setColor(Color.black); g.fill(new Ellipse2D.Double(Math.sin(now / 300.0) * 2 - 2, -2, 4, 4));
                g.setComposite(oldC);
            } else if (n.kind.equals("DOPPEL")) {             // a doppelganger: a player, nearly. Its colours don't quite line up.
                int jit = (int) (Math.sin(now / 37.0 + n.id) * 2);
                g.setColor(c(0xff00ff, 0.5)); g.fillRect(-16 + jit, -16, TILE, TILE);
                if (Assets.alien != null) g.drawImage(Assets.alien, -16 - jit / 2, -16, TILE, TILE, null);
                g.setColor(c(0x00ffff, 0.35)); g.fillRect(-16 - jit, -16, TILE, TILE);
                g.setFont(new Font(Font.DIALOG, Font.PLAIN, 11));
                int w = g.getFontMetrics().stringWidth(n.name);
                g.setColor(Color.black); g.drawString(n.name, -w / 2 + 1, -18);
                g.setColor(c(0xffe27a)); g.drawString(n.name, -w / 2, -19);
            } else if (n.kind.equals("PORTAL")) {             // a portal: a swirl, cyan for one pair, magenta for the other
                int col = n.shots == 1 ? 0xff40ff : 0x00e5ff;
                for (int sp = 0; sp < 3; sp++) {
                    double r = 13 - sp * 4, start = Math.toDegrees(now / (150.0 - sp * 30) + sp);
                    g.setColor(c(col, 0.9 - sp * 0.25)); g.setStroke(new BasicStroke(2.5f));
                    g.draw(new java.awt.geom.Arc2D.Double(-r, -r, r * 2, r * 2, -start, -252, java.awt.geom.Arc2D.OPEN));
                }
                g.setStroke(new BasicStroke(1));
                g.setColor(c(col, 0.35)); g.fillOval(-5, -5, 10, 10);
            } else if (n.kind.equals("MUGGER")) {             // a mugger: dark hoodie, a knife out the way he's going
                int flip = "W".equals(n.dir) ? -1 : 1;
                double bob = Math.sin(now / 90.0 + n.id) * 1.2;
                g.setColor(new Color(0, 0, 0, 77)); g.fill(new Ellipse2D.Double(-9, 10, 18, 6));
                g.setColor(c(0x1c1c22)); g.fill(new java.awt.geom.Rectangle2D.Double(-4, 6 + bob, 3, 8)); g.fill(new java.awt.geom.Rectangle2D.Double(1, 6 - bob, 3, 8));
                g.setColor(c(0x37373f)); g.fillRect(-7, -4, 14, 12); g.fillOval(-7, -15, 14, 14);
                g.setColor(c(0xd7a77e)); g.fillRect(-3 + flip, -9, 6, 5);
                g.setColor(c(0x111111)); g.fillRect(-1 + flip * 2, -8, 2, 2); g.fillRect(2 + flip * 2, -8, 2, 2); g.fillRect(-3 + flip, -5, 6, 2);
                AffineTransform hand = g.getTransform();
                g.scale(flip, 1);
                g.setColor(c(0x5d4037)); g.fillRect(6, 0, 4, 3);
                g.setColor(c(0xe0e0e0)); g.fillPolygon(new int[]{10, 17, 10}, new int[]{0, 1, 3}, 3);
                g.setTransform(hand);
            }
            g.setTransform(saved);
        }
    }

    // ------------------------------------------------------------ the moon (2026-12)

    /** a ray gun: the blasters on the ground, and the one in your hand */
    static void gun(Graphics2D g, double x, double y, String dir, double k) {
        AffineTransform saved = g.getTransform();
        g.translate(x, y);
        g.rotate(dir.equals("N") ? -Math.PI / 2 : dir.equals("S") ? Math.PI / 2 : dir.equals("W") ? Math.PI : 0);
        g.scale(k, k);
        g.setColor(c(0x455a64)); g.fillRect(-6, 1, 4, 7);
        g.setColor(c(0xcfd8dc)); g.fillRect(-8, -3, 12, 6);
        g.setColor(c(0x90a4ae)); g.fillRect(4, -2, 6, 4);
        g.setColor(c(0xff1744)); g.fillRect(9, -3, 3, 6);
        g.setColor(c(0x80deea)); g.fillRect(-5, -2, 2, 4); g.fillRect(-1, -2, 2, 4);
        g.setTransform(saved);
    }

    /** the Overlord: a big purple alien in a crown, its health over its head */
    static void overlord(Graphics2D g, World.Npc n, long now) {
        boolean mad = World.effectAt("AIM", n.x, n.y) != null || World.effectAt("SLAM", n.x, n.y) != null;
        g.setColor(c(0xaa00ff, 0.18 + 0.12 * Math.sin(now / 160.0))); g.fillOval(-25, -25, 50, 50);
        if (mad) { g.setColor(c(0xff1744, 0.3 + 0.3 * Math.sin(now / 45.0))); g.fillOval(-23, -23, 46, 46); }
        AffineTransform saved = g.getTransform();
        g.scale(1.55, 1.55);
        g.setColor(c(0x7b1fa2)); g.fill(new Ellipse2D.Double(-11, -13, 22, 20)); g.fillRect(-7, 4, 14, 10);
        g.setColor(c(0xffca28)); g.fillPolygon(new int[]{-8, -8, -4, 0, 4, 8, 8}, new int[]{-10, -17, -13, -19, -13, -17, -10}, 7);
        g.setColor(mad ? c(0xff1744) : c(0xff5252));
        g.fill(AffineTransform.getRotateInstance(-0.4, -4, -4).createTransformedShape(new Ellipse2D.Double(-7.5, -8.5, 7, 9)));
        g.fill(AffineTransform.getRotateInstance(0.4, 4, -4).createTransformedShape(new Ellipse2D.Double(0.5, -8.5, 7, 9)));
        g.setColor(Color.black); g.fillRect(-4, 6, 8, 2);
        g.setTransform(saved);
        int w = 46;
        double k = Math.max(0, (double) n.hp / n.max);
        g.setColor(new Color(0, 0, 0, 180)); g.fillRect(-w / 2 - 1, -40, w + 2, 8);
        g.setColor(k > 0.5 ? c(0x76ff03) : k > 0.25 ? c(0xffd600) : c(0xff1744)); g.fillRect(-w / 2, -39, (int) (w * k), 6);
        g.setColor(c(0xe1bee7)); g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 9));
        String t = "OVERLORD " + n.hp + "/" + n.max; g.drawString(t, -g.getFontMetrics().stringWidth(t) / 2, -43);
    }

    /** under the players: where the Overlord's slam is about to land */
    static void slams(Graphics2D g, long now) {
        for (World.Fx f : World.effects()) {
            if (!f.kind.equals("SLAM") || f.until <= now)
                continue;
            double k = Math.min(1, (double) (now - f.at) / Math.max(1, f.until - f.at));
            g.setColor(c(0xff1744, Math.min(1, 0.15 + 0.3 * k + 0.1 * Math.sin(now / 50.0))));
            for (int dy = -f.len; dy <= f.len; dy++)
                for (int dx = -f.len; dx <= f.len; dx++)
                    if (Math.abs(dx) + Math.abs(dy) <= f.len)
                        g.fillRect((f.x + dx) * TILE, MAP_Y + (f.y + dy) * TILE, TILE, TILE);
            double r = (f.len + 0.5) * TILE * (1 - k * 0.85);
            g.setColor(c(0xffd200, 0.9)); g.setStroke(new BasicStroke(3));
            g.draw(new Ellipse2D.Double(f.x * TILE + 16 - r, MAP_Y + f.y * TILE + 16 - r, 2 * r, 2 * r));
            g.setStroke(new BasicStroke(1));
        }
    }

    /** above the players: shots, hits, the slam's shockwave, UFOs and their beams, and your blaster */
    static void skies(Graphics2D g, long now) {
        for (World.Fx f : World.effects()) {
            if (f.until <= now)
                continue;
            int cx = f.x * TILE + 16, cy = MAP_Y + f.y * TILE + 16;
            if (f.kind.equals("SHOT")) {
                double k = (f.until - now) / 260.0;
                int vx = f.dir.equals("E") ? 1 : f.dir.equals("W") ? -1 : 0, vy = f.dir.equals("S") ? 1 : f.dir.equals("N") ? -1 : 0;
                int x1 = (f.x + vx * f.len) * TILE + 16, y1 = MAP_Y + (f.y + vy * f.len) * TILE + 16;
                g.setColor(c(0xffd54f, k)); g.setStroke(new BasicStroke(7)); g.drawLine(cx + vx * 12, cy + vy * 12, x1, y1);
                g.setColor(c(0xffffff, k)); g.setStroke(new BasicStroke(2)); g.drawLine(cx + vx * 12, cy + vy * 12, x1, y1);
                g.setStroke(new BasicStroke(1));
            } else if (f.kind.equals("HIT")) {
                double k = 1 - (f.until - now) / 600.0;
                double r = 6 + 18 * k;
                g.setColor(c(0xff9100, 1 - k)); g.fill(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r));
                r = 3 + 9 * k;
                g.setColor(c(0xffffa0, 1 - k)); g.fill(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r));
                g.setColor(c(0x76ff03, 1 - k));
                for (int i = 0; i < 8; i++)
                    g.fillRect((int) (cx + Math.cos(i * Math.PI / 4) * 26 * k) - 2, (int) (cy + Math.sin(i * Math.PI / 4) * 26 * k) - 2, 4, 4);
            } else if (f.kind.equals("BOOM")) {
                double k = 1 - (f.until - now) / 700.0, r = (f.len + 0.7) * TILE * k;
                g.setColor(c(0xff5000, 0.4 * (1 - k))); g.fill(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r));
                g.setColor(c(0xffffff, 1 - k)); g.setStroke(new BasicStroke(6)); g.draw(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r));
                g.setStroke(new BasicStroke(1));
            }
        }
        java.util.Map<Integer, long[]> beams = World.beams();
        java.util.Map<Integer, World.Player> byId = new java.util.HashMap<>();
        for (World.Player p : World.players())
            byId.put(p.id, p);
        for (World.Npc n : World.npcs()) {
            if (!n.kind.equals("UFO"))
                continue;
            World.Player victim = null;
            for (java.util.Map.Entry<Integer, long[]> e : beams.entrySet())
                if (e.getValue()[0] == n.id)
                    victim = byId.get(e.getKey());
            // beaming someone up it hangs well above them, so you can see them in the beam
            double cx = n.dx * TILE + 16, cy = MAP_Y + n.dy * TILE + (victim != null ? -26 : 6) + Math.sin(now / 250.0 + n.id) * 3;
            if (victim != null) {
                double vx = victim.dx * TILE + 16, vy = MAP_Y + victim.dy * TILE + 30;
                g.setPaint(new java.awt.GradientPaint(0f, (float) cy, c(0xb2ff59, 0.75), 0f, (float) vy, c(0xb2ff59, 0.15)));
                Path2D cone = new Path2D.Double();
                cone.moveTo(cx - 8, cy + 4); cone.lineTo(cx + 8, cy + 4); cone.lineTo(vx + 18, vy); cone.lineTo(vx - 18, vy); cone.closePath();
                g.fill(cone);
                for (int i = 0; i < 6; i++) {
                    double t = ((now / 600.0) + i / 6.0) % 1;
                    g.setColor(c(0xffffff, 1 - t)); g.fillRect((int) (vx - 12 + (i * 37) % 24), (int) (vy - t * (vy - cy)), 2, 2);
                }
            } else {
                g.setColor(new Color(0, 0, 0, 76)); g.fill(new Ellipse2D.Double(n.dx * TILE + 4, MAP_Y + n.dy * TILE + 22, 24, 8));
            }
            AffineTransform saved = g.getTransform();
            g.translate(cx, cy);
            g.scale(1.25, 1.25);
            g.setColor(c(0x80deea)); g.fill(new java.awt.geom.Arc2D.Double(-8, -11, 16, 14, 0, 180, java.awt.geom.Arc2D.PIE));
            g.setColor(c(0x90a4ae)); g.fill(new Ellipse2D.Double(-19, -6, 38, 12));
            g.setColor(c(0x546e7a)); g.fill(new java.awt.geom.Arc2D.Double(-19, -1, 38, 6, 180, 180, java.awt.geom.Arc2D.PIE));
            int[] lights = {0xff1744, 0xffea00, 0x00e676, 0x2979ff, 0xff4081};
            for (int j = 0; j < 5; j++) {
                g.setColor(c(lights[(int) ((j + now / 160) % 5)]));
                g.fillRect(-14 + j * 7, -1, 3, 3);
            }
            g.setTransform(saved);
        }
        // a bar over anyone (else) being beamed up: how close they are to breaking free
        for (java.util.Map.Entry<Integer, long[]> e : beams.entrySet()) {
            World.Player p = byId.get(e.getKey());
            if (p == null || p.id == World.me())
                continue;
            long[] b = e.getValue();
            int x = (int) (p.dx * TILE) + 16, y = MAP_Y + (int) (p.dy * TILE) - 14;
            g.setColor(new Color(0, 0, 0, 180)); g.fillRect(x - 21, y - 4, 42, 7);
            g.setColor(c(0x4fc3f7)); g.fillRect(x - 20, y - 3, (int) (40 * Math.min(1, (double) b[3] / b[2])), 5);
        }
        // your blaster, pointing the way it will fire
        World.Player mine = World.myPlayer();
        if (mine != null && World.ammo() > 0 && World.isAlive(World.me()) && World.beam(World.me()) == null) {
            String d = World.facing();
            // held in a hand at its side, never between its legs
            int hx = d.equals("E") ? 17 : d.equals("W") ? -17 : d.equals("N") ? -13 : 13;
            int hy = d.equals("E") || d.equals("W") ? -1 : d.equals("N") ? -3 : 7;
            gun(g, mine.dx * TILE + 16 + hx, MAP_Y + mine.dy * TILE + 16 + hy, d, 0.9);
        }
    }

    /** the desert: how much water you have left; low, it flashes */
    static void waterHud(Graphics2D g, long now) {
        String ph = World.phase();
        if (World.worldN() != 3 || World.myPlayer() == null || !World.isAlive(World.me())
                || !(ph.equals("READY") || ph.equals("BUBBLE") || ph.equals("CALM") || ph.equals("LAVA")))
            return;
        int water = World.water(), x = 6, y = Game.CHAT_Y - 34, w = 220;
        boolean low = water < 30;
        g.setColor(new Color(0, 0, 0, 166)); g.fillRect(x, y, w, 28);
        g.setColor(c(0x4fc3f7));
        Path2D drop = new Path2D.Double();
        drop.moveTo(x + 18, y + 5); drop.quadTo(x + 27, y + 17, x + 18, y + 23); drop.quadTo(x + 9, y + 17, x + 18, y + 5);
        g.fill(drop);
        g.setColor(c(0x222222)); g.fillRect(x + 34, y + 8, w - 44, 12);
        g.setColor(low ? ((now / 250) % 2 == 1 ? c(0xff5252) : c(0xffab40)) : c(0x29b6f6));
        g.fillRect(x + 34, y + 8, (int) ((w - 44) * Math.max(0, water) / 100.0), 12);
        g.setColor(Color.white);
        centeredIn(g, low ? "THIRSTY! FIND WATER" : "WATER " + water, x + 34 + (w - 44) / 2, y + 18, new Font(Font.DIALOG, Font.BOLD, 11), w - 50);
    }

    /** the bottom of the moon's map: your shots; caught in a beam, how to get out */
    static void moonHud(Graphics2D g, long now) {
        World.Player mine = World.myPlayer();
        if (World.worldN() != 6 || mine == null)
            return;
        long[] b = World.beam(World.me());
        if (World.ammo() > 0 && World.isAlive(World.me()) && b == null) {
            g.setColor(new Color(0, 0, 0, 166)); g.fillRect(6, Game.CHAT_Y - 34, 220, 28);
            gun(g, 24, Game.CHAT_Y - 20, "E", 1);
            g.setColor(c(0xffd54f)); g.setFont(new Font(Font.DIALOG, Font.BOLD, 14));
            g.drawString("x" + World.ammo() + "   SPACE to fire", 42, Game.CHAT_Y - 14);
        }
        if (b != null) {
            // in the half of the map you're not in, so you can watch the UFO and its beam
            long left = Math.max(0, b[1] - now);
            int top = mine.dy < World.height() / 2.0 ? Game.CHAT_Y - 132 : MAP_Y + 10, y0 = top - 200;
            g.setColor(new Color(0, 20, 0, 200)); g.fillRect(150, top, 500, 122);
            g.setColor(c(0xb2ff59)); g.setStroke(new BasicStroke(3)); g.drawRect(150, top, 500, 122); g.setStroke(new BasicStroke(1));
            Game.centered(g, "A UFO HAS YOU!", y0 + 232, new Font(Font.DIALOG, Font.BOLD, 28));
            g.setColor(Color.white);
            Game.centered(g, "Mash SPACE as fast as you can!", y0 + 258, new Font(Font.DIALOG, Font.PLAIN, 17));
            g.setColor(c(0x222222)); g.fillRect(180, y0 + 270, 440, 22);
            g.setColor(c(0x4fc3f7)); g.fillRect(180, y0 + 270, (int) (440 * Math.min(1, (double) b[3] / b[2])), 22);
            g.setColor(Color.white); Game.centered(g, b[3] + " / " + b[2], y0 + 287, new Font(Font.DIALOG, Font.BOLD, 16));
            g.setColor(c(0xff5252)); g.fillRect(180, y0 + 300, (int) (440 * left / 10000), 7);
            g.setColor(c(0xffcdd2)); Game.centered(g, String.format("%.1fs", left / 1000.0), y0 + 318, new Font(Font.DIALOG, Font.PLAIN, 13));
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

    /** alone between games: pick a world. Click a card, or press 1 to 8. */
    static void picker(Graphics2D g, long now) {
        int bx = 70, by = MAP_Y + 34, bw = 660, bh = 380;
        g.setColor(new Color(0, 0, 0, 210)); g.fillRect(bx, by, bw, bh);
        g.setColor(c(0xff5a1f)); g.setStroke(new BasicStroke(3)); g.drawRect(bx, by, bw, bh); g.setStroke(new BasicStroke(1));
        g.setColor(c(0xffd27a)); Game.centered(g, "Pick a world", by + 44, new Font(Font.DIALOG, Font.BOLD, 30));
        g.setColor(c(0x9a9a9a)); Game.centered(g, "Click one, or press 1 to 8.", by + 72, new Font(Font.DIALOG, Font.PLAIN, 15));
        synchronized (cards) {
            cards.clear();
            for (int i = 0; i < 8; i++) {
                int cx = bx + 24 + (i % 4) * 155, cy = by + 96 + (i / 4) * 135, cw = 146, ch = 120;
                cards.add(new Rectangle(cx, cy, cw, ch));
                g.setColor(SKY[i]); g.fillRect(cx, cy, cw, ch);
                preview(g, i + 1, cx, cy, cw, now);
                g.setColor(new Color(0, 0, 0, 158)); g.fillRect(cx, cy + ch - 46, cw, 46);
                boolean sel = World.worldN() == i + 1;
                g.setColor(sel ? c(0xffd27a) : c(0x555555)); g.setStroke(new BasicStroke(sel ? 3 : 1.5f)); g.drawRect(cx, cy, cw, ch); g.setStroke(new BasicStroke(1));
                g.setColor(Color.white); centeredIn(g, (i + 1) + ". " + World.WORLD_NAMES[i], cx + cw / 2, cy + ch - 26, new Font(Font.DIALOG, Font.BOLD, 18), cw - 10);
                g.setColor(c(0xcfcfcf)); centeredIn(g, World.WORLD_BLURBS[i], cx + cw / 2, cy + ch - 8, new Font(Font.DIALOG, Font.PLAIN, 13), cw - 10);
                String rt = World.recordText(i + 1, false);       // the world record, and who holds it
                if (!rt.isEmpty()) {
                    g.setColor(new Color(0, 0, 0, 178)); g.fillRect(cx + 4, cy + 4, cw - 8, 20);
                    g.setColor(c(0xffd27a)); centeredIn(g, rt, cx + cw / 2, cy + 18, new Font(Font.DIALOG, Font.BOLD, 13), cw - 14);
                }
            }
        }
    }

    /** the card under a click, 1 to 8, or 0 */
    public static int cardAt(int x, int y) {
        synchronized (cards) {
            for (int i = 0; i < cards.size(); i++)
                if (cards.get(i).contains(x, y))
                    return i + 1;
        }
        return 0;
    }

    static void preview(Graphics2D g, int n, int cx, int cy, int cw, long now) {
        String sample = new String[]{"", "..~~=..#....", ".._T..__....", "..T.o.=.....", "..LV..#.....", "<<<<<<>>>>>>", "..O.#.......", "#####.*..#.#", ".#..#.#..#.."}[n];
        Shape clip = g.getClip();
        g.clipRect(cx, cy, cw, 74);
        for (int i = 0; i < sample.length(); i++) {
            char t = sample.charAt(i);
            int tx = cx + 4 + (i % 6) * 31, ty = cy + 4 + (i / 6) * 34;
            if (t == 'V') { g.setColor(SKY[3]); g.fillRect(tx, ty, TILE, TILE); volcano(g, -9, -9, tx, ty, now); }
            else tile(g, n, t, 100 + i, 100 + i / 6, tx, ty, now);
        }
        if (n == 7) {                                         // Pac-Man himself, a few dots, and a ghost
            double mouth = 0.25 + 0.25 * Math.abs(Math.sin(now / 90.0));
            g.setColor(c(0xffff00));
            g.fill(new java.awt.geom.Arc2D.Double(cx + 26, cy + 26, 28, 28, mouth * 180, 360 - mouth * 360, java.awt.geom.Arc2D.PIE));
            g.setColor(c(0xffb8ae));
            for (int d = 0; d < 3; d++) g.fillRect(cx + 62 + d * 14, cy + 38, 4, 4);
            ghost(g, new World.Player(0, "", 0, 0), cx + 100, cy + 22, now);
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
