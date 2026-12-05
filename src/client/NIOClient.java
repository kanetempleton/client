/*
    Moved the client to its own class to run in parallel with gui
    This class handles the client's connection to server

    Written by Kane Templeton Jan 13, 2019
 */

package client;


import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.SocketChannel;
import java.nio.charset.Charset;
import java.util.Iterator;
import java.util.Set;


public class NIOClient implements Runnable {
    
    public static String ServerIP = "127.0.0.1";   // set from the command line in Main
    public static int ServerPort = 10000;
    /** Set before logging out, so the client connects again and shows the login screen. */
    public volatile boolean reconnect = false;
    
    
    private int serverID;
        
    public boolean connected = false;
    
    public PacketHandler packetHandler;
    public OutputHandler outputHandler;
    
    public NIOClient() {
        packetHandler = new PacketHandler();
        serverID = -1;  
    }
    
    
    /* connectToServer():
        establishes connection to the NIO Server
        also creates a PacketHandler to process incoming packets
    */

   private void connectToServer() {
        
        Socket serverSocket = null;
        DataOutputStream outStream = null;
        DataInputStream inStream = null;
        int myServerID = -2;
        boolean closeConnection = false;
        Selector selector = null;
        SocketChannel socketChannel = null;
        ByteBuffer readBytes = ByteBuffer.allocate(2048);
        String pending = ""; // text received that is not yet a whole packet
        
        try {
            System.out.println("Attempting to connect to "+ServerIP+":"+ServerPort);
            socketChannel = SocketChannel.open();
            socketChannel.connect(new InetSocketAddress(ServerIP,ServerPort));
            socketChannel.configureBlocking(false);
            
            selector = Selector.open();
            socketChannel.register(selector, SelectionKey.OP_READ);

            System.out.println("Successfully connected to "+ServerIP+":"+ServerPort);
            connected=true;
            outputHandler = new OutputHandler(socketChannel);
            current = socketChannel;
            
            //sendMessage(Packet.CONNECT,"salt",socketChannel);
            
            //gameClient = new GameClient("Game Test",500,600);
            
            
            int ticks = 0;
            
            BufferedReader br = new BufferedReader(new InputStreamReader(System.in));
            String build = "";
            while (!closeConnection && socketChannel.isOpen()) {   // closed by dropConnection() too
                
                //gameClient.loop();
                
                //text input from terminal
                char ch = 0;
                if (br.ready()) {
                try {
                    ch = (char)br.read();
                    //System.out.println("char "+ch);
                    build+=ch;
                } catch (IOException e) {
                    System.out.println("Error reading from Input device");
                }
                }
                if (!br.ready() && build.length()>0) {
                    build = build.substring(0, build.length()-1); //remove \n at end
                    if (build.equalsIgnoreCase("disconnect")) {
                        disconnect(socketChannel);
                    }
                    else {
                        Packet p = new Packet(Packet.TEXT,build);
                        packetHandler.sendPacket(p,socketChannel);
                        //sendPacket(p,socketChannel);
                    }
                    //sendMessage(Packet.TEXT,build,socketChannel);
                    build="";
                }
                //end of text input from terminal
                
                
                
                //handle connections
                int numConnects = selector.select(20); // was select(1): no need to spin a core
                if (numConnects != 0) {
                    
                    Set keys = selector.selectedKeys(); //current sockets
                    Iterator it = keys.iterator();
                    while (it.hasNext()) {
                        SelectionKey key = (SelectionKey)it.next(); //key to deal with
                    
                        if ((key.readyOps() & SelectionKey.OP_READ) == SelectionKey.OP_READ) { //incoming data from server
                            SocketChannel sc = (SocketChannel)key.channel();
                            readBytes.clear();
                            int n = sc.read(readBytes);
                            if (n < 0) { // the server closed the connection
                                System.out.println("Connection closed by server.");
                                closeConnection=true;
                                break;
                            }
                            readBytes.flip();
                            // only the bytes just read: the 2019 version decoded the whole array,
                            // which replayed old packets left over from earlier reads
                            String data = pending + new String( readBytes.array(), 0, n, Charset.forName("UTF-8") );
                            int lastClose = data.lastIndexOf("]%]");
                            pending = lastClose < 0 ? data : data.substring(lastClose+3);
                            if (pending.length() > 4096)
                                pending = "";
                            String[] incoming = Packet.packets(data); //process incoming data stream as packets
                            for (int i=0; i<incoming.length; i++) {
                                Packet p = new Packet(incoming[i]);
                                packetHandler.handle(p,socketChannel);
                                //System.out.println("Message Received: "+p.toString());
                                if (p.getData().split(" ")[1].equalsIgnoreCase("REJECT")) {
                                    System.out.println("Server is full. Connection refused.");
                                    //closeConnection = true;
                                    continue;
                                }
                                if (p.getType().equals(Packet.CONNECT)) {
                                    serverID = Integer.parseInt(p.getData().split(" ")[2]);
                                    System.out.println("Successfully registered with server. Your ID is "+serverID);
                                    client.game.state.Login.connected();   // send a login that was waiting for this
                                }
                                if (p.getType().equalsIgnoreCase(Packet.DISCONNECT)) {
                                    System.out.println("Disconnecting...");
                                    serverID = -1;   // nothing more goes out on this connection
                                    socketChannel.close();
                                    closeConnection=true;
                                    break;
                                }
                            }
                        }
                        if (closeConnection)
                            break;
                    }
                    keys.clear();
                }
            }

            
            
            
        } catch (IOException | RuntimeException ex) {
            // a server that's down, or a connection closed under us (CancelledKeyException): run() connects again
            System.out.println("Connection ended: " + ex);
        }
        
        //close
        
        try {
            //outStream.close();
           // serverSocket.close();
            socketChannel.close();
        } catch(IOException ex) {
            System.out.println(ex);
        }
    }
   
   /** disconnect(s)
    * sends a disconnection request to the server.
    * this is the appropriate way to disconnect.
    * clients that do not disconnect with this method
    * will eventually be kicked by the server's check-alive polls
    * 
    * @param s: SocketChannel to send packet thru
   */
    private void disconnect(SocketChannel s) {
        Packet P = new Packet(Packet.DISCONNECT,serverID+"");
        packetHandler.sendPacket(P,s);
    }
    
    /* getID():
        returns the ID that the client has been registered with at the server
    */
    
    public int getID() {
        return serverID;
    }

    private volatile SocketChannel current;   // the connection right now, or null between connections

    /** send(type, text): sends a packet if there's a connection the server has given an id. false if not. */
    public boolean send(String type, String text) {
        if (serverID < 0 || current == null || !current.isOpen() || outputHandler == null)
            return false;
        outputHandler.sendMessage(type, text);
        return true;
    }

    /** dropConnection(): closes the connection, so run() makes a fresh one */
    public void dropConnection() {
        SocketChannel c = current;
        try {
            if (c != null)
                c.close();
        } catch (IOException e) { /* closing anyway */ }
    }

    /* run():
        called when the NIOClient thread is started in Main
        just connects to server and enters infinite loop
    */
    @Override
    public void run() {
        // Always connect again when a connection ends: straight away after logging out, and every 1.5 seconds
        // while the server is down (it restarts whenever a new version is deployed). It used to give up.
        while (true) {
            boolean loggedOut = reconnect;
            reconnect = false;
            serverID = -1;
            connected = false;
            current = null;
            if (!loggedOut) {
                try { Thread.sleep(first ? 0 : 1500); } catch (InterruptedException e) { return; }
            }
            first = false;
            connectToServer();
            current = null;
            serverID = -1;
        }
    }
    private boolean first = true;
    
    /** sendMessage(type,text,s)
     * sends a message to server
     * 
     * @param type: packet type. use static constants in Packet class ex: Packet.TEXT
     * @param text: the text to attach to the packet
     * @param s: SocketChannel to send the packet thru
    
    */
    
    protected void sendMessage(String type, String text, SocketChannel s) {
        Packet P = new Packet(type,text);
        packetHandler.sendPacket(P,s);
    }
    
  

    
    
    
    

}
