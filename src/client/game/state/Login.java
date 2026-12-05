/*
    Login.java
    
    This is the login client state, which is the state the client enters on startup.
    Enter login credentials and click "Log in" to issue login request to server

    Written by Kane Templeton Jan 8, 2019
 */

package client.game.state;

import client.Main;
import client.game.gfx.ButtonHandler;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;

/**
 *
 * @author Kane
 * 
 */
public class Login extends ClientState {
    
    public int state;
    /*state:
    0: initial state (nothing)
    1: main menu (click to enter)
    2: enter login credentials
    3: loading please wait
    4: invalid username/password
    5: login accepted (delete this maybe)
    */
    
    public Login() {
        state=0;
        absState=1;
    }
    
    public void renderDetails(Graphics g) {
        if (state==0) { // the title screen (2026): the game has a name now
            long now = System.currentTimeMillis();
            for (int x = 0; x < 25; x++)
                Game.drawLava(g, x * 32, 380, x, 0, now);
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g;
            g2.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setPaint(new java.awt.GradientPaint(0, 70, new Color(0xffe082), 0, 205, new Color(0xd50000)));
            Font T = new Font(Font.SANS_SERIF, Font.BOLD, 72);
            g.setFont(T);
            g.drawString("THE FLOOR", 400 - g.getFontMetrics().stringWidth("THE FLOOR") / 2, 130);
            g.drawString("IS LAVA", 400 - g.getFontMetrics().stringWidth("IS LAVA") / 2, 205);
            g.setColor(Color.gray);
            g.setFont(new Font(Font.DIALOG, Font.PLAIN, 15));
            String s = "Survive as many rounds as you can. Last one standing wins.";
            g.drawString(s, 400 - g.getFontMetrics().stringWidth(s) / 2, 450);
        }
        if (state==1 || state==4) { // two boxes, labelled; the one you're typing in is lit up (2026)
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g;
            g2.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(Color.white);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 30));
            g.drawString("Log in", BOX_X, 84);
            g.setFont(new Font(Font.DIALOG, Font.PLAIN, 14));
            g.setColor(Color.gray);
            g.drawString("A name nobody has used becomes a new account.", BOX_X, 108);
            if (state==4) {
                g.setColor(new Color(0xff5252));
                g.drawString(reason == null || reason.equals("Invalid password.") ? "Wrong password for that username. Try again." : reason, BOX_X, 132);
            }
            String stars = "";
            for (int i=0; i<Main.gameClient.state.buildText[1].length(); i++)
                stars+="*";
            box(g, "Username", Main.gameClient.state.buildText[0], USER_Y, Main.gameClient.state.currentTextField()==0);
            box(g, "Password", stars, PASS_Y, Main.gameClient.state.currentTextField()==1);
            g.setFont(new Font(Font.DIALOG, Font.PLAIN, 13));
            g.setColor(Color.gray);
            g.drawString("Click a box to type in it. Enter goes to the next one, then logs you in.", BOX_X - 50, 400);
        }
        if (state==3) {
            g.setColor(Color.cyan);
            g.drawString("LOADING! Please wait...", 100, 250);
            if (System.currentTimeMillis() - loadingSince > 10000) {
                // no answer in 10 seconds: never leave someone on this screen. Start a fresh connection.
                queued = null;
                returnToMain();
                message = "The server didn't answer. Try again.";
                Main.serverClient.dropConnection();
            }
        }
        if (state==0 && message != null) {
            g.setColor(new Color(0xff5252));
            g.setFont(new Font(Font.DIALOG, Font.PLAIN, 16));
            g.drawString(message, 400 - g.getFontMetrics().stringWidth(message) / 2, 40);
        }
        //g.setColor(Color.red);
        //g.drawRect(20, 30, 60, 50);
        //NIOClient.gameClient.buttonHandler.button[0].render(g);
    }

    
    public int[] buttons_to_activate() {
        return new int[] {ButtonHandler.LOGIN, ButtonHandler.GUEST};
    }

    // the login boxes (2026)
    public static final int BOX_X = 250, BOX_W = 300, BOX_H = 44, USER_Y = 168, PASS_Y = 248;
    public String reason;   // why the server said no
    public String message;  // shown over the title screen, like "The server didn't answer."

    /* A login (GUEST, or LOGIN with the name and password) goes out as soon as there's a connection to send it on.
       Clicked while the connection is being made (just after logging out, or after the server restarted), it waits
       for the server's CONNECT instead of being lost, which used to leave "LOADING! Please wait..." up forever. */
    public static volatile String[] queued;
    private long loadingSince;

    public void login(String type, String text) {
        message = null;
        loading();
        if (!Main.serverClient.send(type, text))
            queued = new String[] { type, text };
    }

    /** called by the network thread when the server has given this connection its id */
    public static void connected() {
        String[] q = queued;
        if (q != null) {
            queued = null;
            Main.serverClient.send(q[0], q[1]);
        }
    }

    private void box(Graphics g, String label, String text, int y, boolean active) {
        g.setFont(new Font(Font.DIALOG, Font.BOLD, 13));
        g.setColor(active ? new Color(0xffd27a) : Color.gray);
        g.drawString(label, BOX_X, y - 8);
        g.setColor(active ? new Color(0x262217) : new Color(0x1a1a1a));
        g.fillRect(BOX_X, y, BOX_W, BOX_H);
        ((java.awt.Graphics2D) g).setStroke(new java.awt.BasicStroke(active ? 3 : 1.5f));
        g.setColor(active ? new Color(0xffd27a) : new Color(0x555555));
        g.drawRect(BOX_X, y, BOX_W, BOX_H);
        ((java.awt.Graphics2D) g).setStroke(new java.awt.BasicStroke(1));
        g.setFont(new Font(Font.DIALOG, Font.PLAIN, 22));
        g.setColor(Color.white);
        String caret = active && (System.currentTimeMillis() / 500) % 2 == 0 ? "|" : "";
        g.drawString(text + caret, BOX_X + 12, y + 30);
    }

    /* click(x, y): clicking a box puts the cursor in it */
    public void click(int x, int y) {
        if (state != 1 && state != 4)
            return;
        if (x >= BOX_X && x <= BOX_X + BOX_W && y >= USER_Y - 24 && y <= USER_Y + BOX_H)
            Main.gameClient.state.switchTextField(0);
        else if (x >= BOX_X && x <= BOX_X + BOX_W && y >= PASS_Y - 24 && y <= PASS_Y + BOX_H)
            Main.gameClient.state.switchTextField(1);
    }
    
    /*
    enterLoginCredentials():
    called when clicking "enter" button on main screen
    switches to interface to type user and password
    *//** 
     * @param rejected: 
     * true if the client has issued a login request 
     * and received an "invalid username/password" response
     * 
    */
    public void enterLoginCredentials(boolean rejected) {
        absState=2;
        state=1;
        if (rejected)
            state=4;
        listeningForText=true;
        if (!rejected)
            Main.gameClient.state.switchTextField(0);
        hide(ButtonHandler.LOGIN);
        hide(ButtonHandler.GUEST);
        show(ButtonHandler.LOGIN_ENTER);
        show(ButtonHandler.LOGIN_CANCEL);
        
    }
    
    /*
    returnToMain():
    called when clicking "cancel" instead of "log in" when prompted to type user&pass
    returns to the main menu
    */
    
    public void returnToMain() {
        message = null;
        absState=1;
        state=0;
        listeningForText=false;
        show(ButtonHandler.LOGIN);
        show(ButtonHandler.GUEST);
        hide(ButtonHandler.LOGIN_ENTER);
        hide(ButtonHandler.LOGIN_CANCEL);
        Main.gameClient.state.clear(1); //clear password field
    }
    
    /*
    loading():
    called when clicking "log in" after inputting user and password for a login request
    renders a 'loading please wait' screen while it waits for server to respond
    */
    public void loading() {
        state=3;
        loadingSince = System.currentTimeMillis();
        listeningForText=false;
        hide(ButtonHandler.LOGIN);
        hide(ButtonHandler.GUEST);
        hide(ButtonHandler.LOGIN_ENTER);
        hide(ButtonHandler.LOGIN_CANCEL);
        Main.gameClient.state.clear(1); //clear password and username fields
        Main.gameClient.state.clear(0);
        Main.gameClient.state.switchTextField(0); //change active text field to be the username field
        
    }
    
    public void invalidLogin(String why) {
        queued = null;
        reason = why == null ? null : why.trim();
        enterLoginCredentials(true);
    }
    
    public void acceptLogin() {
        queued = null;
        message = null;
        System.out.println("load game state.");
        Main.gameClient.activateGameState();
    }

}
