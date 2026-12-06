/*
    Handle incoming packets
    Written by Kane Templeton Dec 24, 2018
 */

package client;

import client.game.World;
import client.game.state.Login;
import client.util.Misc;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.util.logging.Level;
import java.util.logging.Logger;


public class PacketHandler {
    
    
    public PacketHandler() {
        
    }
    
    public void handle(Packet P,SocketChannel s) {
        String words[] = P.getData().split(" ");
        int l = words[0].length();
        String data = P.getData().substring(l+1,P.getData().length()-1);
        String type = P.getType();
        print("Received: '"+data+"'");
        if (type.equals(Packet.LOGIN_ACCEPT)) {
            ((Login)Main.gameClient.state).acceptLogin();
        }
        else if (type.equals(Packet.LOGIN_REJECT)) {
            ((Login)Main.gameClient.state).invalidLogin(data);
        }
        else if (type.equals(Packet.YOU)) {
            World.setMe(Integer.parseInt(data.trim()));
        }
        else if (type.equals(Packet.MAP)) {           // "<width> <height> <tiles>"
            String[] m = data.split(" ");
            World.setMap(Integer.parseInt(m[0]), Integer.parseInt(m[1]), m[2]);
        }
        else if (type.equals(Packet.PLAYER)) {        // "<player id> <name> <x> <y>"
            String[] m = data.split(" ");
            World.playerAt(Integer.parseInt(m[0]), m[1], Integer.parseInt(m[2]), Integer.parseInt(m[3]));
        }
        else if (type.equals(Packet.LEAVE)) {
            World.remove(Integer.parseInt(data.trim()));
        }
        else if (type.equals(Packet.CHAT)) {          // "<name> <text>"
            int sp = data.indexOf(' ');
            if (sp > 0)
                World.say(data.substring(0, sp), data.substring(sp + 1));
        }
        else if (type.equals(Packet.PHASE)) {         // "<phase> <round> <ms left> <alive> <playing>"
            String[] m = data.split(" ");
            World.setPhase(m[0], Integer.parseInt(m[1]), Long.parseLong(m[2]), Integer.parseInt(m[3]), Integer.parseInt(m[4]));
        }
        else if (type.equals(Packet.TILES)) {         // "BUBBLE|LAVA|NONE <x,y;x,y;...>"
            String[] m = data.split(" ", 2);
            World.setTiles(m[0], m.length > 1 ? m[1] : "");
        }
        else if (type.equals(Packet.ALIVE)) {         // "<player id> 1|0 [cause]"
            String[] m = data.split(" ");
            World.setAlive(Integer.parseInt(m[0]), m[1].equals("1"), m.length > 2 ? m[2] : null);
        }
        else if (type.equals(Packet.WORLD)) {         // "<1-8> <name> <step ms>"
            String[] m = data.split(" ");
            World.setWorld(Integer.parseInt(m[0]), Long.parseLong(m[2]));
        }
        else if (type.equals(Packet.NPC)) {           // "<npc id> <kind> <x> <y> <dir>" or "<npc id> GONE"
            String[] m = data.split(" ");
            if (m[1].equals("GONE"))
                World.npcGone(Integer.parseInt(m[0]));
            else {
                World.npc(Integer.parseInt(m[0]), m[1], Integer.parseInt(m[2]), Integer.parseInt(m[3]), m[4]);
                World.npcExtra(Integer.parseInt(m[0]), m);
            }
        }
        else if (type.equals(Packet.FX)) {
            World.fx(data.split(" "));
        }
        else if (type.equals(Packet.AMMO)) {          // "<shots>": your blaster (the moon)
            World.setAmmo(Integer.parseInt(data.trim()));
        }
        else if (type.equals(Packet.WATER)) {         // "<0-100>": your water (the desert)
            World.setWater(Integer.parseInt(data.trim()));
        }
        else if (type.equals(Packet.RECORDS)) {       // "<world>,<solo>,<holder>,<multi>,<holders>;..."
            World.setRecords(data.trim());
        }
        else if (type.equals(Packet.DOTS)) {          // "<dots> <pellets>": Pac-Man
            World.setDots(data.trim());
        }
        else if (type.equals(Packet.MODE)) {          // "MENU <in lobby> <game on>", "SOLO" or "MULTI"
            World.setMode(data.trim().split(" "));
        }
        else if (type.equals(Packet.ROSTER)) {        // "<player id>:<R|N|S>;..." or "NONE"
            World.setRoster(data.trim());
        }
        else if (type.equals(Packet.VOTES)) {         // "<player id>:<world 1-8>;..." or "NONE"
            World.setVotes(data.trim());
        }
        else if (type.equals(Packet.HOT)) {
            World.setHot(data.trim());
        }
        else if (type.equals(Packet.OVER)) {          // "<headline>|<record>|<1 if you set the world record>"
            World.setOver(data);
        }
        else if (type.equals(Packet.TEXT)) {
            World.say("", data);
        }
        else if (type.equalsIgnoreCase(Packet.POLL)) {
            System.out.println("pollstuff: "+words[0]+" "+words[1]+" "+Misc.arrayToString(words, 2));
            sendPacket(new Packet(Packet.POLL,words[1]+" "+response(Misc.arrayToString(words, 2))),s);
        }

    }
    
    public void print(String s) {
        System.out.println("[Packet Handler]"+s);
    }
    
 
    /** sendPacket(P,s):
     * sends a Packet object thru a SocketChannel
     * @param P: packet to send
     * @param s: SocketChannel to send P thru
    */
    public void sendPacket(Packet P, SocketChannel s) {
        //add client's server ID to packet text
       // if (!P.getData().split(" ")[0].equals(serverID)) {
       //     P.setData(serverID+" "+P.getData());
       // }
        P.setData(Main.serverClient.getID()+" "+P.getData());
        ByteBuffer bytebuf = ByteBuffer.wrap(P.toString().getBytes());
        print("Sending: "+P.toString());
        try {
            s.write(bytebuf);
        } catch (IOException ex) {
            Logger.getLogger(Main.class.getName()).log(Level.SEVERE, null, ex);
        }
    }
    
    //for polls ; match with server's response method
    private static String response(String msg) {
        if (msg.equalsIgnoreCase("ALIVE")) {
            return "HELLO";
        }
        return "REJECT";
    }

}
