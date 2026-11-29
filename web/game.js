/*
    Browser port of the 2018 Java game client (src/client in this repository).

    The Swing client opens a TCP socket to the game server. A browser can't,
    so this page opens a WebSocket to a bridge that relays the bytes to the
    same server. Everything above the socket is the original protocol:

        [%[ <data length, 4 digits> <type length> <TYPE> <data> ]%]

    where <data> starts with the id the server assigned this client. The login
    screen is taken from Login.java and ButtonHandler.java. The world (a shared
    map, walking, chat) was added in 2026, to both clients; see the server's
    game/World.java for its packets.
*/
(function () {
    'use strict';

    var conf = window.GAME2018 || {};
    var wsUrl = (conf.ws && conf.ws.indexOf('{{') !== 0)
        ? new URL(conf.ws, location.href).href.replace(/^http/, 'ws')
        : (location.protocol === 'https:' ? 'wss://' : 'ws://') + location.hostname + ':8092/';

    var canvas = document.getElementById('canvas'), g = canvas.getContext('2d');
    var logEl = document.getElementById('log'), kbd = document.getElementById('kbd');
    var touch = document.body.classList.contains('touch');

    // ButtonHandler.java: ids and positions
    var LOGIN = 0, LOGIN_ENTER = 1, LOGIN_CANCEL = 2, LOGOUT = 3;
    var buttons = [{ x: 350, y: 250 }, { x: 250, y: 250 }, { x: 450, y: 250 }, { x: 700, y: 0 }];
    buttons.forEach(function (b, i) {
        b.visible = false;
        b.img = new Image();
        b.img.src = 'buttons/' + i + '.png';
    });
    var alien = new Image();
    alien.src = 'alien.png';

    // Login.java states: 0 main menu, 1 enter credentials, 3 loading, 4 invalid login. 'game' is Game.java.
    var screen = 0;
    var buildText = ['', ''], textField = 0, listeningForText = false;
    var rejectReason = '';
    var serverID = -1, ws = null, pending = '', connected = false, wantReconnect = true;
    var decoder = new TextDecoder();

    // the world
    var TILE = 32, MAP_Y = 60, CHAT_Y = 508;
    var map = null, mapW = 0, mapH = 0;
    var players = {};               // player id -> {name, x, y, dx, dy}
    var me = -1;
    var chatLog = [], typing = false, chatText = '';
    var held = null, lastStep = 0;

    function show() { for (var i = 0; i < buttons.length; i++) buttons[i].visible = false; for (i = 0; i < arguments.length; i++) buttons[arguments[i]].visible = true; }

    function mainMenu() { screen = 0; listeningForText = false; buildText[1] = ''; show(LOGIN); leaveWorld(); }
    function enterLoginCredentials(rejected) { screen = rejected ? 4 : 1; listeningForText = true; show(LOGIN_ENTER, LOGIN_CANCEL); if (touch) typeInto(textField); else canvas.focus(); }
    function loading() { screen = 3; listeningForText = false; buildText = ['', '']; textField = 0; show(); }
    function gameState() { screen = 'game'; show(LOGOUT); document.body.classList.add('in-game'); canvas.focus(); }
    function leaveWorld() {
        map = null; players = {}; me = -1; chatLog = []; typing = false; chatText = ''; held = null;
        bubbling = {}; burning = {}; aliveMap = {}; over = null; diedAt = 0; confetti = [];
        document.body.classList.remove('in-game');
    }

    // ---- packets ----
    function packet(type, data) {
        var len = ('0000' + data.length).slice(-4);
        return '[%[ ' + len + ' ' + type.length + ' ' + type + ' ' + data + ' ]%]';
    }

    function log(cls, text) {
        var d = document.createElement('div');
        d.className = cls;
        d.textContent = text;
        logEl.appendChild(d);
        while (logEl.childNodes.length > 300) logEl.removeChild(logEl.firstChild);
        logEl.scrollTop = logEl.scrollHeight;
    }

    function send(type, text) {
        if (!ws || ws.readyState !== 1 || serverID < 0) return;
        var p = packet(type, serverID + ' ' + text);
        ws.send(p);
        log('out', '> ' + (type === 'LOGIN' ? packet(type, serverID + ' ' + text.split(';;')[0] + ';;' + '*'.repeat((text.split(';;')[1] || '').length)) : p));
    }

    function connect() {
        log('sys', 'connecting to ' + wsUrl.replace(/^wss?:\/\//, ''));
        serverID = -1; pending = '';
        var sock = ws = new WebSocket(wsUrl);
        sock.binaryType = 'arraybuffer';
        sock.onopen = function () { connected = true; log('sys', 'connected'); };
        sock.onmessage = function (e) {
            pending += typeof e.data === 'string' ? e.data : decoder.decode(e.data, { stream: true });
            // TCP is a stream: a read can hold half a packet or several. Take the whole ones, keep the rest.
            var end;
            while ((end = pending.indexOf(']%]')) >= 0) {
                var start = pending.lastIndexOf('[%[', end);
                var text = start >= 0 ? pending.substring(start, end + 3) : null;
                pending = pending.substring(end + 3);
                if (text) handle(text);
            }
            if (pending.length > 16384) pending = '';
        };
        sock.onclose = function () {
            if (ws !== sock) return;
            connected = false; ws = null;
            log('sys', 'connection closed');
            if (screen === 'game' || screen === 3) { rejectReason = 'Disconnected from server.'; mainMenu(); }
            if (wantReconnect) setTimeout(connect, 1500);
        };
    }

    function handle(text) {
        var words = text.split(' ');           // [%[, length, typeLength, TYPE, id, ...
        var type = words[3];
        // the map packet is long and the same every time; log it shortened
        log('in', '< ' + (type === 'MAP' ? text.substring(0, 34) + '... (' + parseInt(words[1], 10) + ' bytes) ]%]' : text));
        var data = text.substring(('[%[ ' + words[1] + ' ' + words[2] + ' ' + type + ' ').length, text.length - 4);
        var body = data.substring(data.indexOf(' ') + 1);
        var w = body.split(' ');
        if (type === 'CONNECT') {
            serverID = parseInt(w[1], 10);
        } else if (type === 'POLL') {           // "<poll id> ALIVE" -> answer "<poll id> HELLO"
            send('POLL', w[0] + ' ' + (w[1] === 'ALIVE' ? 'HELLO' : 'REJECT'));
        } else if (type === 'WELCOME') {
            gameState();
        } else if (type === 'REJECT') {
            rejectReason = body;
            enterLoginCredentials(true);
        } else if (type === 'TEXT') {
            if (body === 'REJECT') { rejectReason = 'Server is full. Connection refused.'; return; }
            say('', body);
        } else if (type === 'YOU') {
            me = w[0];
        } else if (type === 'MAP') {
            mapW = parseInt(w[0], 10); mapH = parseInt(w[1], 10); map = w[2];
        } else if (type === 'PLAYER') {
            var x = parseInt(w[2], 10), y = parseInt(w[3], 10);
            var p = players[w[0]];
            if (!p) p = players[w[0]] = { name: w[1], dx: x, dy: y };
            p.x = x; p.y = y;
        } else if (type === 'LEAVE') {
            delete players[w[0]];
        } else if (type === 'CHAT') {
            say(w[0], w.slice(1).join(' '));
        } else if (type === 'PHASE' || type === 'TILES' || type === 'ALIVE' || type === 'OVER') {
            lavaPacket(type, w, body);
        } else if (type === 'DCONNECT') {
            if (ws) ws.close();
        }
    }

    function say(name, text) {
        chatLog.push({ name: name, text: text });
        if (chatLog.length > 40) chatLog.shift();
    }

    // ---- rendering (GameClient.render -> state.render) ----
    var COLORS = { '#': '#5b5b5b', '~': '#1d4fb8', '.': '#2f7d32', '=': '#9c7a45' };

    function approach(p, dt) {               // glide toward the real tile; a step takes ~110 ms
        var stepLen = dt * 10;
        ['x', 'y'].forEach(function (a) {
            var d = p[a] - p['d' + a];
            if (Math.abs(d) > 2 || Math.abs(d) <= stepLen) p['d' + a] = p[a];
            else p['d' + a] += d > 0 ? stepLen : -stepLen;
        });
    }

    // ---- THE FLOOR IS LAVA: what the server has told us about the game ----
    var lava = { phase: 'IDLE', round: 0, endsAt: 0, alive: 0, playing: 0 };
    var bubbling = {}, burning = {};        // "x,y" -> true
    var aliveMap = {};                      // player id -> true if playing and alive
    var over = null;                        // {headline, record, newRecord, at}
    var diedAt = 0;                         // when you fell in, for the red flash
    var confetti = [];

    function tileSet(list) {
        var s = {};
        (list || '').split(';').forEach(function (xy) { if (xy) s[xy] = true; });
        return s;
    }

    function lavaPacket(type, w, body) {
        if (type === 'PHASE') {
            lava.phase = w[0]; lava.round = parseInt(w[1], 10) || 0;
            lava.endsAt = Date.now() + (parseInt(w[2], 10) || 0);
            lava.alive = parseInt(w[3], 10) || 0; lava.playing = parseInt(w[4], 10) || 0;
            if (lava.phase === 'LOBBY' || lava.phase === 'READY' && lava.round === 1) { over = null; confetti = []; }
        } else if (type === 'TILES') {
            if (w[0] === 'BUBBLE') { bubbling = tileSet(w[1]); burning = {}; }
            else if (w[0] === 'LAVA') { burning = tileSet(w[1]); bubbling = {}; }
            else { bubbling = {}; burning = {}; }
        } else if (type === 'ALIVE') {
            var was = aliveMap[w[0]];
            aliveMap[w[0]] = w[1] === '1';
            if (w[0] === me && was && w[1] === '0' && inGame()) diedAt = Date.now();
        } else if (type === 'OVER') {
            var parts = body.split('|');
            over = { headline: parts[0] || '', record: parts[1] || '', newRecord: parts[2] === '1', at: Date.now() };
            if (over.newRecord) for (var i = 0; i < 140; i++)
                confetti.push({ x: Math.random() * 800, y: -Math.random() * 600, vy: 80 + Math.random() * 160, vx: -40 + Math.random() * 80, c: 'hsl(' + Math.floor(Math.random() * 360) + ',90%,60%)', s: 4 + Math.random() * 6 });
        }
    }

    function inGame() { return ['READY', 'BUBBLE', 'CALM', 'LAVA'].indexOf(lava.phase) >= 0; }

    function secsLeft() { return Math.max(0, Math.ceil((lava.endsAt - Date.now()) / 1000)); }

    // write text no wider than maxW, shrinking the font if it has to
    function fitText(text, x, y, size, maxW, weight) {
        var s = size;
        do { g.font = (weight || '') + ' ' + s + 'px Dialog, Arial, sans-serif'; s -= 2; } while (g.measureText(text).width > maxW && s > 10);
        g.fillText(text, x, y);
    }

    function status() {
        var mine = aliveMap[me];
        switch (lava.phase) {
            case 'LOBBY': return { t: 'Next game in ' + secsLeft() + '...', c: '#ffd27a' };
            case 'READY': return { t: mine ? 'Watch the floor...' : 'Spectating', c: mine ? '#ffffff' : '#9a9a9a' };
            case 'BUBBLE': return { t: mine ? 'Remember the bubbling tiles!' : 'Spectating', c: mine ? '#ffb347' : '#9a9a9a' };
            case 'CALM': return { t: mine ? 'Get off them! ' + secsLeft() : 'Spectating', c: mine ? '#ff7043' : '#9a9a9a' };
            case 'LAVA': return { t: mine ? 'THE FLOOR IS LAVA!' : 'Spectating', c: mine ? '#ff3d00' : '#9a9a9a' };
            case 'OVER': return { t: 'Game over', c: '#ffd27a' };
            default: return { t: 'Waiting for players', c: '#9a9a9a' };
        }
    }

    function renderGame(dt) {
        var now = Date.now();
        // top bar: the game on the left, you on the right
        g.fillStyle = '#111';
        g.fillRect(0, 0, 800, MAP_Y);
        var mine = players[me];
        g.textAlign = 'left';
        g.fillStyle = '#ff5a1f';
        fitText('THE FLOOR IS LAVA', 14, touch ? 27 : 24, touch ? 24 : 18, 330, 'bold');
        var st = status();
        g.fillStyle = st.c;
        fitText(st.t, 14, touch ? 53 : 47, touch ? 24 : 16, 400, 'bold');
        g.textAlign = 'right';
        g.fillStyle = 'white';
        var info = inGame() || lava.phase === 'OVER' ? 'Round ' + lava.round + '   ' + lava.alive + '/' + lava.playing + ' alive' : Object.keys(players).length + ' online';
        fitText(info, 685, touch ? 27 : 24, touch ? 22 : 15, 300);
        g.fillStyle = '#9a9a9a';
        if (mine) fitText(mine.name + '  (' + mine.x + ', ' + mine.y + ')', 685, touch ? 53 : 47, touch ? 20 : 13, 300);
        g.textAlign = 'left';

        // map
        if (map) {
            for (var y = 0; y < mapH; y++) {
                for (var x = 0; x < mapW; x++) {
                    var t = map.charAt(y * mapW + x), px = x * TILE, py = MAP_Y + y * TILE, key = x + ',' + y;
                    g.fillStyle = COLORS[t] || '#000';
                    g.fillRect(px, py, TILE, TILE);
                    if (t === '#') { g.fillStyle = '#747474'; g.fillRect(px + 3, py + 3, TILE - 10, TILE - 12); }
                    else if (t === '~') { g.fillStyle = '#3f6fd6'; g.fillRect(px + 6, py + 10, 12, 2); g.fillRect(px + 16, py + 21, 10, 2); }
                    else if (t === '.' && (x * 7 + y * 13) % 5 === 0) { g.fillStyle = '#3d9140'; g.fillRect(px + 12, py + 14, 3, 6); }
                    if (burning[key]) drawLava(px, py, x, y, now);
                    else if (bubbling[key]) drawBubbles(px, py, x, y, now);
                }
            }
        }

        // players: the dead and the spectators are ghosts; you're drawn last, on top
        g.font = (touch ? 17 : 11) + 'px Dialog, Arial, sans-serif';
        g.textAlign = 'center';
        Object.keys(players).sort(function (a, b) { return (a === me) - (b === me); }).forEach(function (id) {
            var p = players[id];
            approach(p, dt);
            var px = p.dx * TILE, py = MAP_Y + p.dy * TILE;
            g.globalAlpha = (inGame() || lava.phase === 'OVER') && !aliveMap[id] ? 0.35 : 1;
            if (alien.naturalWidth) g.drawImage(alien, px, py, TILE, TILE);
            else { g.fillStyle = '#4060ff'; g.fillRect(px + 6, py + 6, 20, 20); }
            g.fillStyle = 'rgba(0,0,0,0.75)';
            g.fillText(p.name, px + TILE / 2 + 1, py - 2);
            g.fillStyle = id === me ? 'white' : '#ffe27a';
            g.fillText(p.name, px + TILE / 2, py - 3);
            g.globalAlpha = 1;
        });
        g.textAlign = 'left';

        // you fell in
        if (diedAt && now - diedAt < 2200 && !(over && lava.phase === 'OVER')) {
            var a = 1 - (now - diedAt) / 2200;
            g.fillStyle = 'rgba(255, 40, 0, ' + (0.35 * a) + ')';
            g.fillRect(0, MAP_Y, 800, CHAT_Y - MAP_Y);
            g.textAlign = 'center';
            g.fillStyle = 'rgba(255, 255, 255, ' + a + ')';
            fitText('YOU FELL IN THE LAVA', 400, 300, touch ? 58 : 44, 760, 'bold');
            g.textAlign = 'left';
        }

        if (over && lava.phase === 'OVER') drawOver(dt, now);

        // chat
        g.fillStyle = '#0b0b0b';
        g.fillRect(0, CHAT_Y, 800, 600 - CHAT_Y);
        var LINE = touch ? 25 : 17;
        g.font = (touch ? 21 : 13) + 'px Dialog, Arial, sans-serif';
        var lines = chatLog.slice(touch ? -2 : -4);
        for (var i = 0; i < lines.length; i++) {
            var l = lines[i], label = l.name ? l.name + ': ' : '';
            g.fillStyle = l.name ? '#7fd1ff' : '#8a8a8a';
            g.fillText(label, 10, CHAT_Y + (touch ? 24 : 18) + i * LINE);
            g.fillStyle = l.name ? 'white' : '#8a8a8a';
            g.fillText(l.text, 10 + g.measureText(label).width, CHAT_Y + (touch ? 24 : 18) + i * LINE);
        }
        var caret = typing && Math.floor(Date.now() / 500) % 2 ? '|' : '';
        g.fillStyle = typing ? 'white' : '#666';
        g.fillText(typing ? '> ' + chatText + caret : (touch ? 'Tap CHAT to talk' : 'Press Enter to chat'), 10, 592);
    }

    // a tile about to turn: orange glow and bubbles rising
    function drawBubbles(px, py, x, y, now) {
        // the tile stays as it is; little bubbles rise out of it and pop
        for (var i = 0; i < 4; i++) {
            var phase = ((now / 900) + i / 4 + (x * 7 + y * 3) % 10 / 10) % 1;
            var bx = px + 5 + ((i * 13 + x * 5 + y * 3) % 22), by = py + TILE - 5 - phase * (TILE - 12);
            var r = 2 + 3 * phase, a = phase < 0.85 ? 0.9 : (1 - phase) / 0.15 * 0.9;
            if (phase > 0.85) r += (phase - 0.85) * 20;    // the pop
            g.fillStyle = 'rgba(255, 255, 255, ' + (0.25 * a) + ')';
            g.strokeStyle = 'rgba(255, 255, 255, ' + a + ')';
            g.lineWidth = 1.5;
            g.beginPath();
            g.arc(bx, by, r, 0, Math.PI * 2);
            g.fill();
            g.stroke();
            if (phase < 0.85) {
                g.fillStyle = 'rgba(255, 255, 255, ' + a + ')';
                g.fillRect(bx - r * 0.5, by - r * 0.6, 1.5, 1.5);
            }
        }
    }

    // lava: hot, moving, bright
    function drawLava(px, py, x, y, now) {
        var grad = g.createLinearGradient(px, py, px + TILE, py + TILE);
        grad.addColorStop(0, '#ff3d00');
        grad.addColorStop(0.5 + 0.3 * Math.sin(now / 250 + x + y), '#ffab00');
        grad.addColorStop(1, '#d50000');
        g.fillStyle = grad;
        g.fillRect(px, py, TILE, TILE);
        g.fillStyle = 'rgba(255, 245, 157, 0.8)';
        var o = (now / 90 + x * 9 + y * 5) % TILE;
        g.fillRect(px + (o % 20) + 4, py + 8, 6, 3);
        g.fillRect(px + ((o + 13) % 22) + 3, py + 21, 8, 3);
    }

    // the title on the main menu: the game's name, glowing, over a strip of lava
    function drawTitle() {
        var now = Date.now();
        for (var x = 0; x < 25; x++) drawLava(x * 32, 380, x, 0, now);
        g.textAlign = 'center';
        var grad = g.createLinearGradient(0, 120, 0, 200);
        grad.addColorStop(0, '#ffe082');
        grad.addColorStop(0.5, '#ff6d00');
        grad.addColorStop(1, '#d50000');
        g.fillStyle = grad;
        g.shadowColor = 'rgba(255, 80, 0, ' + (0.5 + 0.3 * Math.sin(now / 300)) + ')';
        g.shadowBlur = 24;
        g.font = 'bold 72px Impact, "Arial Black", Arial, sans-serif';
        g.fillText('THE FLOOR', 400, 130);
        g.fillText('IS LAVA', 400, 205);
        g.shadowBlur = 0;
        g.fillStyle = '#9a9a9a';
        g.font = (touch ? 20 : 15) + 'px Dialog, Arial, sans-serif';
        g.fillText('Survive as many rounds as you can. Last one standing wins.', 400, 450);
        g.textAlign = 'left';
    }

    // the results, and a celebration if you just set the world record
    function drawOver(dt, now) {
        var t = Math.min(1, (now - over.at) / 400);
        var bw = 700, bh = over.newRecord ? 250 : 180, bx = 50, by = MAP_Y + (CHAT_Y - MAP_Y - bh) / 2;
        g.fillStyle = 'rgba(0, 0, 0, ' + 0.8 * t + ')';
        g.fillRect(bx, by, bw, bh);
        g.strokeStyle = over.newRecord ? 'hsl(' + (now / 6 % 360) + ', 90%, 60%)' : '#ff5a1f';
        g.lineWidth = over.newRecord ? 6 : 3;
        g.strokeRect(bx, by, bw, bh);
        g.textAlign = 'center';
        g.globalAlpha = t;
        var y = by + 58;
        if (over.newRecord) {
            g.fillStyle = 'hsl(' + (now / 4 % 360) + ', 95%, 65%)';
            fitText('CONGRATULATIONS!', 400, y, touch ? 48 : 40, 650, 'bold');
            g.fillStyle = 'white';
            fitText('NEW WORLD RECORD', 400, y + 44, touch ? 32 : 26, 650, 'bold');
            y += 96;
        }
        g.fillStyle = '#ffd27a';
        fitText(over.headline, 400, y, touch ? 40 : 32, 650, 'bold');
        g.fillStyle = 'white';
        fitText(over.record, 400, y + (touch ? 50 : 44), touch ? 26 : 18, 650);
        g.fillStyle = '#9a9a9a';
        fitText('Next game in ' + secsLeft() + '...', 400, by + bh - 18, touch ? 22 : 14, 650);
        g.globalAlpha = 1;
        g.textAlign = 'left';
        confetti.forEach(function (c) {
            c.y += c.vy * dt; c.x += c.vx * dt;
            if (c.y > CHAT_Y) { c.y = MAP_Y - 10; c.x = Math.random() * 800; }
            if (c.y > MAP_Y) { g.fillStyle = c.c; g.fillRect(c.x, c.y, c.s, c.s * 0.6); }
        });
    }

    var last = performance.now();
    function render(now) {
        var dt = Math.min(0.1, (now - last) / 1000);
        last = now;
        g.fillStyle = 'black';
        g.fillRect(0, 0, 800, 600);
        if (screen === 'game') {
            renderGame(dt);
            if (held && Date.now() - lastStep >= 125) step(held);
        } else {
            g.font = 'italic 24px Georgia, "Times New Roman", serif';
            if (screen === 1 || screen === 4) {
                g.fillStyle = 'red';
                g.fillText(screen === 4 ? (rejectReason === 'Invalid password.' ? 'Invalid username/password. Please try again.' : rejectReason) : 'Please enter username and password.', 50, 50);
                var caret = Math.floor(Date.now() / 500) % 2 ? '' : '|';
                g.fillText(buildText[0] + (textField === 0 ? caret : ''), 50, 80);
                g.fillText('*'.repeat(buildText[1].length) + (textField === 1 ? caret : ''), 50, 110);
            } else if (screen === 3) {
                g.fillStyle = 'cyan';
                g.fillText('LOADING! Please wait...', 100, 250);
            } else if (!connected) {
                g.fillStyle = 'gray';
                g.fillText('Connecting to server...', 50, 50);
            } else if (rejectReason) {
                g.fillStyle = 'red';
                g.fillText(rejectReason, 50, 50);
            }
            if (screen === 0) drawTitle();
        }
        buttons.forEach(function (b) {
            if (!b.visible) return;
            if (b.img.naturalWidth) g.drawImage(b.img, b.x, b.y);
            else { g.fillStyle = '#444'; g.fillRect(b.x, b.y, 100, 60); }
        });
        requestAnimationFrame(render);
    }

    // ---- input (ButtonHandler.click, KeyManager.processKey) ----
    function click(id) {
        if (id === LOGIN) { rejectReason = ''; enterLoginCredentials(false); }
        else if (id === LOGIN_ENTER) {
            if (buildText[0].length > 0 && buildText[1].length > 0 && serverID >= 0) {
                send('LOGIN', buildText[0] + ';;' + buildText[1]);
                loading();
            }
        } else if (id === LOGIN_CANCEL) { rejectReason = ''; mainMenu(); }
        else if (id === LOGOUT) {
            // the server has no "log out" packet: disconnect, and a new connection shows the login screen again
            rejectReason = '';
            send('DCONNECT', '' + serverID);
            mainMenu();
        }
    }

    // 'click' rather than 'mousedown' so that on a phone a tap is a user gesture,
    // which is what allows it to bring up the keyboard
    canvas.addEventListener('click', function (e) {
        var r = canvas.getBoundingClientRect();
        var x = (e.clientX - r.left) * 800 / r.width, y = (e.clientY - r.top) * 600 / r.height;
        for (var i = 0; i < buttons.length; i++) {
            var b = buttons[i];
            if (b.visible && x >= b.x && x <= b.x + 100 && y >= b.y && y <= b.y + 60) { kbd.blur(); click(i); return; }
        }
        if (listeningForText && y > 55 && y < 125) typeInto(y < 90 ? 0 : 1);   // tap the username or password line
        else if (listeningForText && touch) typeInto(textField);
        else if (screen === 'game' && y > CHAT_Y) startChat();
    });

    // ---- the phone keyboard ----
    // The hidden input always holds the whole field being typed, so backspace,
    // autocorrect and Android keyboards (which don't send ordinary key events) just work.
    function typeInto(field) {
        textField = field;
        if (!touch) return;
        kbd.value = buildText[field];
        kbd.setAttribute('enterkeyhint', field === 0 ? 'next' : 'go');
        kbd.focus();
    }

    function startChat() {
        typing = true;
        held = null;
        if (!touch) return;
        kbd.value = chatText;
        kbd.setAttribute('enterkeyhint', 'send');
        kbd.focus();
    }

    kbd.addEventListener('input', function () {
        var v;
        if (screen === 'game') {
            v = kbd.value.replace(/[\[\]%]/g, '').slice(0, 80);
            chatText = v;
        } else if (listeningForText) {
            v = textField === 0 ? kbd.value.replace(/[^A-Za-z0-9_]/g, '').slice(0, 12) : kbd.value.replace(/;/g, '').slice(0, 40);
            buildText[textField] = v;
        } else return;
        if (kbd.value !== v) kbd.value = v;
    });

    kbd.addEventListener('keydown', function (e) {
        if (e.key !== 'Enter') return;
        e.preventDefault();
        e.stopPropagation();   // handled here; the window's key handler must not see it too
        if (screen === 'game') { sendChat(); kbd.blur(); }
        else if (textField === 0) typeInto(1);                    // Enter goes to the password, as in the Java client
        else { kbd.blur(); click(LOGIN_ENTER); }                  // and from the password, logs in
    });

    kbd.addEventListener('blur', function () {
        if (screen === 'game' && typing) typing = false;   // keyboard closed: stop typing (the text is kept for next time)
    });

    function typed(ch) {
        if (screen === 'game') {
            if (chatText.length < 80 && !/[\[\]%]/.test(ch)) chatText += ch;
            return;
        }
        if (!listeningForText) return;
        var max = textField === 0 ? 12 : 40;
        if (buildText[textField].length < max && (textField === 1 ? ch !== ';' : /[A-Za-z0-9_]/.test(ch)))
            buildText[textField] += ch;
    }

    function step(dir) {
        lastStep = Date.now();
        send('MOVE', dir);
    }

    function sendChat() {
        var t = chatText.trim();
        if (t) send('CHAT', t);
        chatText = '';
        typing = false;
    }

    var DIRS = { arrowup: 'N', arrowdown: 'S', arrowleft: 'W', arrowright: 'E', w: 'N', s: 'S', a: 'W', d: 'E' };

    window.addEventListener('keydown', function (e) {
        if (e.ctrlKey || e.metaKey || document.activeElement === kbd) return;   // the phone keyboard is handled above
        var key = e.key || '';
        if (screen === 'game') {
            if (typing) {
                if (key === 'Enter') sendChat();
                else if (key === 'Escape') { typing = false; chatText = ''; }
                else if (key === 'Backspace') chatText = chatText.slice(0, -1);
                else if (key.length === 1) typed(key);
                else return;
                e.preventDefault();
                return;
            }
            if (key === 'Enter') { startChat(); e.preventDefault(); return; }
            var dir = DIRS[key.toLowerCase()];
            if (dir) {
                e.preventDefault();
                if (held !== dir) { held = dir; if (Date.now() - lastStep >= 110) step(dir); }
            }
            return;
        }
        if (!listeningForText) return;
        if (key === 'Enter' || key === 'Tab') { textField = 1 - textField; e.preventDefault(); }
        else if (key === 'Backspace') { buildText[textField] = buildText[textField].slice(0, -1); e.preventDefault(); }
        else if (key.length === 1) { typed(key); if (key === ' ') e.preventDefault(); }
    });

    window.addEventListener('keyup', function (e) {
        var dir = DIRS[(e.key || '').toLowerCase()];
        if (dir && held === dir) held = null;
    });
    window.addEventListener('blur', function () { held = null; });

    // ---- the arcade D-pad (phones) ----
    // Hold a direction to keep walking. Sliding your thumb to another arrow turns
    // without lifting it; sliding off the pad stops.
    var dpad = document.getElementById('dpad');
    function padDir(clientX, clientY) {
        var el = document.elementFromPoint(clientX, clientY);
        return el && el.getAttribute && dpad.contains(el) ? el.getAttribute('data-dir') : null;
    }
    function padSet(dir) {
        Array.prototype.forEach.call(dpad.querySelectorAll('[data-dir]'), function (b) { b.classList.toggle('on', b.getAttribute('data-dir') === dir); });
        if (dir === held) return;
        held = dir;
        if (dir && Date.now() - lastStep >= 110) step(dir);
    }
    dpad.addEventListener('touchstart', function (e) { e.preventDefault(); var t = e.touches[0]; padSet(padDir(t.clientX, t.clientY)); }, { passive: false });
    dpad.addEventListener('touchmove', function (e) { e.preventDefault(); var t = e.touches[0]; padSet(padDir(t.clientX, t.clientY)); }, { passive: false });
    dpad.addEventListener('touchend', function (e) { e.preventDefault(); padSet(e.touches.length ? padDir(e.touches[0].clientX, e.touches[0].clientY) : null); }, { passive: false });
    dpad.addEventListener('touchcancel', function () { padSet(null); });
    dpad.addEventListener('mousedown', function (e) { padSet(padDir(e.clientX, e.clientY)); });     // a mouse on a touch laptop
    window.addEventListener('mouseup', function () { if (dpad.querySelector('.on')) padSet(null); });
    dpad.addEventListener('contextmenu', function (e) { e.preventDefault(); });

    document.getElementById('chatBtn').addEventListener('click', function () {
        if (screen !== 'game') return;
        if (typing && chatText) { sendChat(); kbd.blur(); }
        else startChat();
    });

    window.addEventListener('beforeunload', function () { wantReconnect = false; send('DCONNECT', '' + serverID); });

    mainMenu();
    connect();
    requestAnimationFrame(render);
})();
