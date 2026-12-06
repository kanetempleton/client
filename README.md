# client: The Floor Is Lava

The client for **The Floor Is Lava**, a multiplayer survival game where the floor melts a little more every round
and the last player standing wins.

It started as the client half of the first multiplayer game I tried to write, in January 2019: a Java Swing window with a
hand-rolled render loop, buttons, text input and a NIO socket to
[kanetempleton/TCPServer](https://github.com/kanetempleton/TCPServer).

**Play it in a browser or on a phone:** https://kanetempleton.com/play/floor-is-lava

In 2019 it had a login screen and, behind it, a screen that said "render gameplay here". That is where the project
stopped. The 2026 release adds what was meant to come next: a shared map you walk around with other players,
chat, and a game to play on it. The rules are in the
[server's README](https://github.com/kanetempleton/TCPServer#the-game). The browser version also puts the networking on show: next to the game window it lists every packet sent
and received. Desktop and browser players see each other.

## Two clients, one protocol

| | Where | Talks to the server over |
|---|---|---|
| The original | `src/client/`, Java Swing, 800x600 | a TCP socket |
| The browser port | `web/`, JavaScript canvas | a WebSocket, relayed to the same TCP server by a bridge |

`web/game.js` is a port of the Java client, screen for screen: the same states as `Login.java` and `Game.java`,
the same button images at the positions `ButtonHandler.java` puts them, the same red serif text, the same map and
sprite. It speaks the
server's packet format unchanged, including reassembling packets that arrive split, because the bridge passes the
TCP stream through as it comes. The bridge is part of [JBend](https://github.com/kanetempleton/JBend), the backend
I wrote later.

The packet format is described in the [server's README](https://github.com/kanetempleton/TCPServer#the-protocol).

## Run the desktop client

Needs a JDK (11+) and a running server.

```sh
./build.sh
./run.sh                      # connects to 127.0.0.1:10000
./run.sh example.com 10000    # or to a server somewhere else
```

Click LOGIN, type a username, press Enter, type a password, click Enter. A username nobody has used becomes a new
account. In the game, arrow keys walk and Enter starts and sends a chat line. Step off the tiles that bubble before
they turn to lava.

## Run the browser client

The page needs a WebSocket bridge in front of the TCP server. The JBend demo sets that up; see
[JBend/demo](https://github.com/kanetempleton/JBend/tree/main/demo). With the demo running locally it is at
http://localhost:8090/game2018/.

## Layout

```
src/client/
  Main.java                starts the GUI thread and the network thread
  NIOClient.java           the connection: connect, read packets, reconnect after logout
  Packet.java              the packet format
  PacketHandler.java       what each packet from the server does
  OutputHandler.java       sending
  game/GameClient.java     the window and render loop
  game/World.java          the map, players, chat and game state the server has sent (2026)
  game/state/              Login and Game: the two screens; WorldArt draws the six worlds, Lobby the menu and
                           the multiplayer lobby (2026)
  game/gfx/                Assets, Button, ButtonHandler
  game/input/              KeyManager, MouseManager
res/assets/buttons/        the button images (4.png, Guest, is from 2026)
res/assets/alien.png       the player sprite
web/                       the browser port: index.html, game.js, buttons/
```

## What changed in 2026

- **Reads.** The client decoded its whole 256-byte buffer on every read, so bytes left over from an earlier,
  longer read could be handled again as if they were new packets. It now decodes only what arrived and keeps
  half-received packets until the rest comes.
- **Log Out** did nothing. It now tells the server, returns to the login screen (without leaving the Log Out
  button behind) and reconnects.
- **The game screen** draws the world: the map, every player, and chat. Arrow keys walk, Enter chats.
- **The Floor Is Lava:** a title screen, a status bar, bubbling and lava tiles, dead players and spectators as
  ghosts, and the results, with a congratulations banner and confetti when you set the world record.
- **Eight worlds** (`game/state/WorldArt.java`): snow and ice, sand, cacti and snake burrows, ash, lava rivers and
  volcanoes (eruption lava crusts over, then hardens into stone), a city with buildings, two-lane one-way roads
  and cars and muggers, and the moon with craters, the Earth in the sky, aliens (with health bars once they're
  hit), UFOs and the Overlord. In the desert a water meter at the bottom left shows how thirsty you are, and
  flashes when you need to drink. The world picker and the voting cards show each world's record and who holds it. In Pac-Man everyone is a ghost
  in their own colour (blue and flashing when Pac-Man has a power pellet), in an arcade maze with its dots and
  power pellets; Chaos never stops shifting colour, its walls writhe, entities spin and flicker, portals swirl,
  and when your controls flip you're told, back to front. Then it gets worse: lava drops fall into growing
  shadows, waves of arrows sweep the screen, the whole world (names and all) is drawn mirrored, the screen turns
  syrupy when time drags for you, and doppelgangers in glitching colours wear the players' names.
  Volcanoes shake and smoke before they erupt, burrows rattle before a snake comes out, and an alien's aim shows
  as a dashed red line before its laser fires. On the moon, Space fires a blaster you've picked up (a FIRE button on
  a phone), and when a UFO's beam has you, the same key (or an ESCAPE button) is what you mash to break free. Playing alone, you pick the world from a screen of six cards
  (click one, or press 1 to 8).
- **Single player or multiplayer** (`game/state/Lobby.java`): after logging in, a menu with the two. The
  multiplayer lobby lists who's there and who's ready, with Ready and Spectate buttons; the game starts when
  everyone playing is ready. A Menu button (or Esc) goes back to the menu.
- **Logging in:** a Guest button that needs no account, and the username and password are two labelled boxes:
  click one to type in it. Enter goes from the username to the password, and from the password logs you in.
- **CPU.** The render loop, the key polling thread and the network loop each ran flat out. They now pace themselves.
- **Server address** is a command-line argument instead of a constant.
- **The browser port** in `web/`, including phones: an arcade D-pad under the screen (hold to walk, slide your
  thumb to turn), a CHAT button, and the phone's keyboard for logging in and chatting.
