/*
    Browser port of the 2018 Java game client (src/client in this repository).

    The Swing client opens a TCP socket to the game server. A browser can't,
    so this page opens a WebSocket to a bridge that relays the bytes to the
    same server. Everything above the socket is the original protocol:

        [%[ <data length, 4 digits> <type length> <TYPE> <data> ]%]

    where <data> starts with the id the server assigned this client. The login
    screen is taken from Login.java and ButtonHandler.java. The world (a shared
    map, walking, chat) was added in 2026, to both clients; see the server's
    game/World.java for its packets. The eight worlds, the guest login and
    everything in game/Hazards.java came with THE FLOOR IS LAVA, also 2026.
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
    var LOGIN = 0, LOGIN_ENTER = 1, LOGIN_CANCEL = 2, LOGOUT = 3, GUEST = 4;
    var buttons = [{ x: 350, y: 250 }, { x: 290, y: 310 }, { x: 410, y: 310 }, { x: 700, y: 0 }, { x: 350, y: 318 }];
    var BOX_X = 250, BOX_W = 300, BOX_H = 44, USER_Y = 168, PASS_Y = 248;   // the login boxes (2026)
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
    var serverID = -1, ws = null, pending = '', connected = false, wantReconnect = true, reconnectTimer = 0;
    var decoder = new TextDecoder();

    // the world
    var TILE = 32, MAP_Y = 60, CHAT_Y = 508;
    var map = null, mapW = 0, mapH = 0;
    var players = {};               // player id -> {name, x, y, dx, dy}
    var me = -1;
    var chatLog = [], typing = false, chatText = '';
    var held = null, lastStep = 0;

    function show() { for (var i = 0; i < buttons.length; i++) buttons[i].visible = false; for (i = 0; i < arguments.length; i++) buttons[arguments[i]].visible = true; }

    function mainMenu() { screen = 0; listeningForText = false; buildText[1] = ''; show(LOGIN, GUEST); leaveWorld(); }
    function enterLoginCredentials(rejected) { if (!rejected) textField = 0; screen = rejected ? 4 : 1; listeningForText = true; show(LOGIN_ENTER, LOGIN_CANCEL); if (touch) typeInto(textField); else canvas.focus(); }
    function loading() { screen = 3; loadingSince = Date.now(); listeningForText = false; buildText = ['', '']; textField = 0; show(); }
    // A login (GUEST, or LOGIN with the name and password) goes out as soon as there's a connection to send it on.
    // Clicked while the connection is being made (just after logging out, or after the server restarted), it waits
    // for the server's CONNECT instead of being lost, which used to leave "LOADING! Please wait..." up forever.
    var queuedLogin = null, loadingSince = 0, loggingOut = false;
    function login(type, text) {
        rejectReason = '';
        if (!send(type, text)) queuedLogin = { type: type, text: text };
        loading();
    }
    function gameState() { screen = 'game'; show(LOGOUT); document.body.classList.add('in-game'); canvas.focus(); }
    function leaveWorld() {
        map = null; players = {}; me = -1; chatLog = []; typing = false; chatText = ''; held = null;
        bubbling = {}; burning = {}; aliveMap = {}; over = null; diedAt = 0; confetti = [];
        npcs = {}; rumbles = []; rattles = []; aims = []; zaps = []; hotSet = {}; stoneSet = {}; hotSince = {}; worldN = 1; stepMs = 110; lava.phase = 'IDLE';
        myAmmo = 0; beams = {}; shots = []; blasts = []; slams = []; booms = []; fireButtons();
        mode = 'MENU'; roster = {}; votes = {};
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
        if (!ws || ws.readyState !== 1 || serverID < 0) return false;
        var p = packet(type, serverID + (text ? ' ' + text : ''));
        ws.send(p);
        log('out', '> ' + (type === 'LOGIN' ? packet(type, serverID + ' ' + text.split(';;')[0] + ';;' + '*'.repeat((text.split(';;')[1] || '').length)) : p));
        return true;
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
            connected = false; ws = null; serverID = -1;
            log('sys', 'connection closed');
            if (screen === 'game' || (screen === 3 && !queuedLogin)) { rejectReason = 'Disconnected from server.'; mainMenu(); }
            // straight away when we closed it ourselves (logging out); otherwise give a restarting server a moment
            if (wantReconnect) reconnectTimer = setTimeout(connect, loggingOut ? 0 : 1500);
            loggingOut = false;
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
            if (queuedLogin) { var q = queuedLogin; queuedLogin = null; send(q.type, q.text); loadingSince = Date.now(); }
        } else if (type === 'POLL') {           // "<poll id> ALIVE" -> answer "<poll id> HELLO"
            send('POLL', w[0] + ' ' + (w[1] === 'ALIVE' ? 'HELLO' : 'REJECT'));
        } else if (type === 'WELCOME') {
            queuedLogin = null;
            gameState();
        } else if (type === 'REJECT') {
            queuedLogin = null;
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
            if (x !== p.x || y !== p.y) p.face = Math.abs(x - p.x) > Math.abs(y - p.y) ? (x > p.x ? 'E' : 'W') : (y > p.y ? 'S' : 'N');
            p.x = x; p.y = y;
        } else if (type === 'LEAVE') {
            delete players[w[0]];
        } else if (type === 'CHAT') {
            say(w[0], w.slice(1).join(' '));
        } else if (type === 'PHASE' || type === 'TILES' || type === 'ALIVE' || type === 'OVER') {
            lavaPacket(type, w, body);
        } else if (type === 'MODE') {
            modePacket(w);
        } else if (type === 'ROSTER') {
            roster = {};
            if (w[0] !== 'NONE') w[0].split(';').forEach(function (e) { var kv = e.split(':'); roster[kv[0]] = kv[1]; });
        } else if (type === 'VOTES') {
            votes = {};
            if (w[0] !== 'NONE') w[0].split(';').forEach(function (e) { var kv = e.split(':'); votes[kv[0]] = parseInt(kv[1], 10); });
        } else if (type === 'AMMO') {
            myAmmo = parseInt(w[0], 10) || 0;
            fireButtons();
        } else if (type === 'WATER') {
            myWater = parseInt(w[0], 10) || 0;
        } else if (type === 'RECORDS') {        // "<world>,<solo>,<holder>,<multi>,<holders>;..."
            records = {};
            w[0].split(';').forEach(function (e) {
                var f = e.split(',');
                records[f[0]] = { solo: parseInt(f[1], 10) || 0, holder: f[2], multi: parseInt(f[3], 10) || 0, holders: (f[4] || '-').split('/').join(' & ') };
            });
        } else if (type === 'WORLD' || type === 'NPC' || type === 'FX' || type === 'HOT' || type === 'DOTS') {
            hazardPacket(type, w);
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

    // ---- the eight worlds (2026): how each one looks, and what lives in it ----
    var WORLDS = [
        { name: 'Meadow', blurb: 'Just the floor.', sky: '#2f7d32' },
        { name: 'Winter', blurb: 'Ice: you slide.', sky: '#e8eef5' },
        { name: 'Desert', blurb: 'Snakes. Thirst: drink!', sky: '#e2c27d' },
        { name: 'Volcano', blurb: 'Eruptions, lava rivers.', sky: '#3b3330' },
        { name: 'City', blurb: 'Cars, muggers.', sky: '#9e9e9e' },
        { name: 'Moon', blurb: 'Slow. Aliens, UFOs, blasters.', sky: '#8d8d8d' },
        { name: 'Pac-Man', blurb: "You're the ghost.", sky: '#000000' },
        { name: 'Chaos', blurb: 'Good luck.', sky: '#5b00c9' }
    ];
    var worldN = 1, stepMs = 110;
    var npcs = {};                          // npc id -> {kind, x, y, dir, dx, dy}
    var rumbles = [], rattles = [], aims = [], zaps = [];
    // the moon (2026-12): your blaster, the UFOs' beams, shots, the Overlord's slams
    var myAmmo = 0, myFacing = 'S';
    var beams = {};                         // player id -> {ufo, until, need, count}
    var shots = [], blasts = [], slams = [], booms = [];
    var hotSet = {};                        // eruption lava: "x,y" -> true (it stays 3 rounds)
    var stoneSet = {};                      // ...and the stone it hardens into (3 more rounds)
    var hotSince = {};                      // when each bit of eruption lava landed, to show it bright at first
    var deathCause = '';
    var CAR_COLORS = ['#e53935', '#1e88e5', '#fdd835', '#43a047', '#fb8c00', '#8e24aa', '#ffffff', '#00acc1'];
    var CAUSES = { CAR: 'CRUSHED BY A CAR', LAVA: 'YOU FELL IN THE LAVA', RIVER: 'YOU FELL IN THE LAVA', ERUPTION: 'CAUGHT IN THE ERUPTION', SNAKE: 'BITTEN BY A SNAKE', ALIEN: 'SLICED BY AN ALIEN', LASER: 'ZAPPED BY A LASER',
                   CRATER: 'YOU FELL INTO A CRATER', UFO: 'ABDUCTED BY A UFO', BOSS: 'TORN APART BY THE OVERLORD', SLAM: 'FLATTENED BY THE OVERLORD',
                   THIRST: 'YOU DIED OF THIRST', MUGGER: 'STABBED BY A MUGGER', PACMAN: 'CAUGHT BY PAC-MAN', ENTITY: 'TAKEN BY AN ENTITY',
                   DOPPEL: 'YOU MET YOUR DOPPELGANGER' };
    var drips = [], mirrorUntil = 0, waveUntil = 0, waveDir = 'E', slowed = {};   // Chaos's other tricks
    var dotSet = {}, pelletSet = {};        // Pac-Man: "x,y" -> true
    var scaredUntil = 0, scaredFor = 0;     // Pac-Man: the ghosts are blue until then
    var invertUntil = 0;                    // Chaos: your controls are reversed until then
    var GHOST_COLORS = ['#ff0000', '#ffb8ff', '#00ffff', '#ffb852', '#7cff4f', '#c48bff'];
    var myWater = 100;                      // the desert: 0 to 100
    var records = {};                       // world number -> {solo, holder, multi, holders}

    function hazardPacket(type, w) {
        var now = Date.now();
        if (type === 'WORLD') {
            worldN = parseInt(w[0], 10) || 1; stepMs = parseInt(w[2], 10) || 110;
            npcs = {}; rumbles = []; rattles = []; aims = []; zaps = []; hotSet = {}; stoneSet = {}; hotSince = {};
            beams = {}; shots = []; blasts = []; slams = []; booms = []; myWater = 100;
            dotSet = {}; pelletSet = {}; scaredUntil = 0; invertUntil = 0;
            drips = []; mirrorUntil = 0; waveUntil = 0; slowed = {};
        } else if (type === 'NPC') {
            if (w[1] === 'GONE') { delete npcs[w[0]]; return; }
            var x = parseInt(w[2], 10), y = parseInt(w[3], 10), n = npcs[w[0]];
            if (!n) n = npcs[w[0]] = { kind: w[1], dx: x, dy: y, id: parseInt(w[0], 10) };
            n.x = x; n.y = y; n.dir = w[4];
            if (n.kind === 'BLASTER') n.shots = parseInt(w[5], 10) || 0;
            if (n.kind === 'BOSS' || n.kind === 'ALIEN') { n.hp = parseInt(w[5], 10) || 0; n.max = parseInt(w[6], 10) || 1; }
            if (n.kind === 'PACMAN') n.hunting = w[5] === '1';
            if (n.kind === 'PORTAL') n.pair = parseInt(w[5], 10) || 0;
            if (n.kind === 'DOPPEL') n.name = w[5] || '???';
        } else if (type === 'FX') {
            var fx = { x: parseInt(w[1], 10), y: parseInt(w[2], 10), at: now };
            if (w[0] === 'RUMBLE') {
                fx.until = now + parseInt(w[3], 10);
                fx.targets = !w[4] || w[4] === 'NONE' ? [] : w[4].split(';').map(function (t) { return t.split(',').map(Number); });
                rumbles.push(fx);
            }
            else if (w[0] === 'RATTLE') { fx.until = now + parseInt(w[3], 10); rattles.push(fx); }
            else if (w[0] === 'AIM') { fx.dir = w[3]; fx.len = parseInt(w[4], 10); fx.until = now + parseInt(w[5], 10); aims.push(fx); }
            else if (w[0] === 'ZAP') { fx.dir = w[3]; fx.len = parseInt(w[4], 10); fx.until = now + 350; zaps.push(fx); aims = aims.filter(function (a) { return a.x !== fx.x || a.y !== fx.y || a.dir !== fx.dir; }); }
            else if (w[0] === 'SHOT') { fx.dir = w[3]; fx.len = parseInt(w[4], 10); fx.until = now + 260; shots.push(fx); }
            else if (w[0] === 'HIT') { fx.until = now + 600; blasts.push(fx); }
            else if (w[0] === 'SLAM') { fx.r = parseInt(w[3], 10); fx.until = now + parseInt(w[4], 10); slams.push(fx); }
            else if (w[0] === 'BOOM') { fx.r = parseInt(w[3], 10); fx.until = now + 700; booms.push(fx); slams = slams.filter(function (s) { return s.x !== fx.x || s.y !== fx.y; }); }
            else if (w[0] === 'BEAM') { beams[w[1]] = { ufo: w[2], until: now + parseInt(w[3], 10), need: parseInt(w[4], 10) || 50, count: 0 }; fireButtons(); }
            else if (w[0] === 'MASH') { if (beams[w[1]]) beams[w[1]].count = parseInt(w[2], 10); }
            else if (w[0] === 'FREE') { delete beams[w[1]]; fireButtons(); }
            else if (w[0] === 'EAT') { delete dotSet[w[1] + ',' + w[2]]; delete pelletSet[w[1] + ',' + w[2]]; }
            else if (w[0] === 'SCARED') { var ms = parseInt(w[1], 10) || 0; scaredUntil = ms ? now + ms : 0; scaredFor = ms; }
            else if (w[0] === 'INVERT') { invertUntil = now + (parseInt(w[1], 10) || 0); }
            else if (w[0] === 'WAVE') { waveDir = w[1]; waveUntil = now + 1400; }
            else if (w[0] === 'DRIP') { drips.push({ x: parseInt(w[1], 10), y: parseInt(w[2], 10), at: now, until: now + (parseInt(w[3], 10) || 1000) }); }
            else if (w[0] === 'MIRROR') { mirrorUntil = now + (parseInt(w[1], 10) || 0); }
            else if (w[0] === 'SLOW') { slowed[w[1]] = now + (parseInt(w[2], 10) || 0); }
        } else if (type === 'DOTS') {             // "<dots> <pellets>", each x,y;... or NONE
            dotSet = w[0] === 'NONE' ? {} : tileSet(w[0]);
            pelletSet = !w[1] || w[1] === 'NONE' ? {} : tileSet(w[1]);
        } else if (type === 'HOT') {
            hotSet = w[0] === 'NONE' ? {} : tileSet(w[0]);
            stoneSet = !w[1] || w[1] === 'NONE' ? {} : tileSet(w[1]);
            Object.keys(hotSet).forEach(function (k) { if (!hotSince[k]) hotSince[k] = now; });
            Object.keys(hotSince).forEach(function (k) { if (!hotSet[k]) delete hotSince[k]; });
        }
    }

    // Pac-Man: black floor, the maze's walls as blue double outlines, the ghost house's pink door
    function drawPacTile(t, x, y, px, py, now) {
        g.fillStyle = '#000'; g.fillRect(px, py, TILE, TILE);
        if (t === '#') {
            var wall = function (a, b) { return tileAt(a, b) === '#' || a < 0 || b < 0 || a >= mapW || b >= mapH; };
            g.strokeStyle = '#2121de'; g.lineWidth = 3; g.lineCap = 'round';
            var cx = px + 16, cy = py + 16, any = false;
            g.beginPath();
            [[0, -1], [0, 1], [-1, 0], [1, 0]].forEach(function (v) {
                if (wall(x + v[0], y + v[1]) && x + v[0] >= 0 && y + v[1] >= 0 && x + v[0] < mapW && y + v[1] < mapH) { g.moveTo(cx, cy); g.lineTo(cx + v[0] * 16, cy + v[1] * 16); any = true; }
            });
            if (!any) { g.moveTo(cx - 6, cy); g.lineTo(cx + 6, cy); }
            g.stroke();
            g.strokeStyle = '#000'; g.lineWidth = 1; g.stroke();    // a thin dark core: the double line of the arcade maze
            g.lineCap = 'butt';
        } else if (t === '-') {
            g.fillStyle = '#ffb8de'; g.fillRect(px, py + 14, TILE, 4);
        } else if (t === 'H') {
            g.fillStyle = '#0a0a1a'; g.fillRect(px, py, TILE, TILE);
        }
        var key = x + ',' + y;
        if (dotSet[key]) { g.fillStyle = '#ffb8ae'; g.fillRect(px + 14, py + 14, 4, 4); }
        if (pelletSet[key] && Math.floor(now / 250) % 2) { g.fillStyle = '#ffb8ae'; g.beginPath(); g.arc(px + 16, py + 16, 7, 0, Math.PI * 2); g.fill(); }
    }

    // Chaos: nothing holds still. The floor breathes through every colour; the walls are writhing dark shapes edged in neon
    function drawChaosTile(t, x, y, px, py, now) {
        var hue = (x * 23 + y * 37 + now / 9 + 40 * Math.sin(now / 900 + x * 0.4)) % 360;
        if (t === '#') {
            g.fillStyle = 'hsl(' + ((hue + 180) % 360) + ', 70%, 9%)'; g.fillRect(px, py, TILE, TILE);
            var r = 9 + 5 * Math.sin(now / 300 + x * 1.3 + y * 0.7);
            g.strokeStyle = 'hsl(' + hue + ', 100%, 60%)'; g.lineWidth = 2;
            g.beginPath();
            for (var i = 0; i <= 12; i++) {
                var a = i / 12 * Math.PI * 2, rr = r + 3 * Math.sin(a * 3 + now / 160);
                if (i === 0) g.moveTo(px + 16 + Math.cos(a) * rr, py + 16 + Math.sin(a) * rr);
                else g.lineTo(px + 16 + Math.cos(a) * rr, py + 16 + Math.sin(a) * rr);
            }
            g.stroke();
            return;
        }
        var light = 38 + 14 * Math.sin(now / 400 + (x + y) * 0.6);
        g.fillStyle = 'hsl(' + hue + ', 85%, ' + light + '%)'; g.fillRect(px, py, TILE, TILE);
        var wob = 4 * Math.sin(now / 250 + x * 0.9 - y * 0.5);
        g.strokeStyle = 'hsla(' + ((hue + 120) % 360) + ', 100%, 75%, 0.55)'; g.lineWidth = 1.5;
        g.beginPath(); g.arc(px + 16 + wob, py + 16 - wob, 6 + 4 * Math.sin(now / 200 + x), 0, Math.PI * 2); g.stroke();
    }

    function tileAt(x, y) { return x < 0 || y < 0 || x >= mapW || y >= mapH ? '#' : map.charAt(y * mapW + x); }
    function hash(x, y) { return ((x * 73856093) ^ (y * 19349663)) >>> 0; }

    // one tile of the map, drawn the way its world looks
    function drawTile(t, x, y, px, py, now) {
        var h = hash(x, y), W = worldN;
        if (W === 1) {                                    // the meadow: exactly as it was
            g.fillStyle = COLORS[t] || '#000';
            g.fillRect(px, py, TILE, TILE);
            if (t === '#') { g.fillStyle = '#747474'; g.fillRect(px + 3, py + 3, TILE - 10, TILE - 12); }
            else if (t === '~') { g.fillStyle = '#3f6fd6'; g.fillRect(px + 6, py + 10, 12, 2); g.fillRect(px + 16, py + 21, 10, 2); }
            else if (t === '.' && (x * 7 + y * 13) % 5 === 0) { g.fillStyle = '#3d9140'; g.fillRect(px + 12, py + 14, 3, 6); }
            return;
        }
        if (W === 7) { drawPacTile(t, x, y, px, py, now); return; }
        if (W === 8) { drawChaosTile(t, x, y, px, py, now); return; }
        var ground = { 2: '#e8eef5', 3: '#e2c27d', 4: '#3b3330', 5: '#a3a3a3', 6: '#8d8d8d' }[W];
        g.fillStyle = ground;
        g.fillRect(px, py, TILE, TILE);
        if ('<>^v+'.indexOf(t) >= 0) { drawLane(t, x, y, px, py); return; }
        if (t === '.') {
            if (W === 2) { g.fillStyle = '#ffffff'; if (h % 3 === 0) g.fillRect(px + h % 24 + 3, py + (h >> 3) % 24 + 3, 2, 2); }
            else if (W === 3) { g.strokeStyle = '#d4ae62'; g.lineWidth = 1.5; g.beginPath(); g.moveTo(px + 4, py + 12 + h % 8); g.quadraticCurveTo(px + 16, py + 6 + h % 8, px + 28, py + 12 + h % 8); g.stroke(); }
            else if (W === 4) { g.fillStyle = '#4a403b'; g.fillRect(px + h % 26 + 2, py + (h >> 4) % 26 + 2, 3, 3); g.fillRect(px + (h >> 7) % 26 + 2, py + (h >> 2) % 26 + 2, 2, 2); }
            else if (W === 5) { g.strokeStyle = '#8f8f8f'; g.lineWidth = 1; g.strokeRect(px + 0.5, py + 0.5, TILE - 1, TILE - 1); g.beginPath(); g.moveTo(px + 16, py); g.lineTo(px + 16, py + TILE); g.stroke(); }
            else if (W === 6) { if (h % 4 === 0) { g.strokeStyle = '#7a7a7a'; g.lineWidth = 1.5; g.beginPath(); g.arc(px + 8 + h % 16, py + 8 + (h >> 5) % 16, 3 + h % 3, 0, Math.PI * 2); g.stroke(); } }
        } else if (t === '=') {
            if (W === 5) {                                 // a road: asphalt and a dashed line along it
                g.fillStyle = '#3a3a3a'; g.fillRect(px, py, TILE, TILE);
                var horiz = tileAt(x - 1, y) === '=' || tileAt(x + 1, y) === '=', vert = tileAt(x, y - 1) === '=' || tileAt(x, y + 1) === '=';
                g.fillStyle = '#f2c94c';
                if (horiz && !vert) { g.fillRect(px + 4, py + 15, 12, 2); }
                else if (vert && !horiz) { g.fillRect(px + 15, py + 4, 2, 12); }
            } else {
                g.fillStyle = { 2: '#c9d3de', 3: '#c9a15e', 4: '#5a4a40', 6: '#7c7c7c' }[W]; g.fillRect(px, py, TILE, TILE);
            }
        } else if (t === '_') {                            // ice
            g.fillStyle = '#9fd3ee'; g.fillRect(px, py, TILE, TILE);
            g.strokeStyle = 'rgba(255,255,255,0.8)'; g.lineWidth = 2; g.beginPath();
            g.moveTo(px + 5 + h % 6, py + 24); g.lineTo(px + 14 + h % 6, py + 15); g.moveTo(px + 16 + h % 5, py + 12); g.lineTo(px + 22 + h % 5, py + 6); g.stroke();
        } else if (t === '~') {                            // water: an oasis, a fountain
            g.fillStyle = W === 5 ? '#4fc3f7' : '#2a8fbf'; g.fillRect(px, py, TILE, TILE);
            g.fillStyle = 'rgba(255,255,255,0.6)'; var o = (now / 120 + x * 5) % 18; g.fillRect(px + 4 + o, py + 10, 8, 2); g.fillRect(px + 20 - o / 2, py + 22, 7, 2);
        } else if (t === '#') {
            if (W === 5) {                                 // a building: roof and windows
                var roofs = ['#6d4c41', '#546e7a', '#8d6e63', '#455a64'];
                g.fillStyle = roofs[(Math.floor(x / 3) + Math.floor(y / 3)) % 4]; g.fillRect(px, py, TILE, TILE);
                g.fillStyle = (h % 5 === 0) ? '#ffe082' : '#263238'; g.fillRect(px + 6, py + 6, 7, 7);
                g.fillStyle = (h % 7 === 0) ? '#ffe082' : '#263238'; g.fillRect(px + 19, py + 6, 7, 7);
                g.fillStyle = '#263238'; g.fillRect(px + 6, py + 19, 7, 7); g.fillRect(px + 19, py + 19, 7, 7);
            } else {
                var rock = { 2: ['#7b8794', '#f4f8fb'], 3: ['#b5763d', '#c98d55'], 4: ['#1e1b1a', '#2c2725'], 6: ['#5e5e5e', '#737373'] }[W];
                g.fillStyle = rock[0]; g.fillRect(px + 1, py + 3, TILE - 2, TILE - 4);
                g.fillStyle = rock[1]; g.fillRect(px + 4, py + 4, TILE - 12, W === 2 ? 6 : TILE - 14);
                if (W === 4 && h % 2) { g.strokeStyle = '#ff5722'; g.lineWidth = 1.5; g.beginPath(); g.moveTo(px + 8, py + 26); g.lineTo(px + 14, py + 18); g.lineTo(px + 12, py + 12); g.stroke(); }
            }
        } else if (t === 'T') {
            if (W === 3) {                                 // a cactus
                g.fillStyle = '#2e7d32'; g.fillRect(px + 13, py + 4, 7, 26); g.fillRect(px + 6, py + 12, 5, 4); g.fillRect(px + 6, py + 8, 4, 8); g.fillRect(px + 21, py + 15, 6, 4); g.fillRect(px + 23, py + 10, 4, 9);
            } else if (W === 5) {                          // a park tree
                g.fillStyle = '#4c8c3a'; g.fillRect(px, py, TILE, TILE);
                g.fillStyle = '#2e6b26'; g.beginPath(); g.arc(px + 16, py + 15, 12, 0, Math.PI * 2); g.fill();
                g.fillStyle = '#3d8b30'; g.beginPath(); g.arc(px + 13, py + 12, 6, 0, Math.PI * 2); g.fill();
            } else {                                       // a pine, snow on it
                g.fillStyle = '#5d4037'; g.fillRect(px + 14, py + 24, 4, 6);
                g.fillStyle = '#1b5e20'; g.beginPath(); g.moveTo(px + 16, py + 2); g.lineTo(px + 28, py + 25); g.lineTo(px + 4, py + 25); g.fill();
                g.fillStyle = '#ffffff'; g.beginPath(); g.moveTo(px + 16, py + 2); g.lineTo(px + 21, py + 11); g.lineTo(px + 11, py + 11); g.fill();
            }
        } else if (t === 'L') {                            // a lava river: always hot, darker and crusted, so the round's lava stands out
            drawRiver(px, py, x, y, now);
        } else if (t === 'V') {                            // a volcano
            var r = rumbleAt(x, y, now), sx = r ? Math.sin(now / 25) * 2.5 : 0;
            g.fillStyle = '#5d4037'; g.beginPath(); g.moveTo(px - 2 + sx, py + 32); g.lineTo(px + 11 + sx, py + 3); g.lineTo(px + 21 + sx, py + 3); g.lineTo(px + 34 + sx, py + 32); g.fill();
            g.fillStyle = '#3e2723'; g.beginPath(); g.moveTo(px + 16 + sx, py + 32); g.lineTo(px + 21 + sx, py + 3); g.lineTo(px + 34 + sx, py + 32); g.fill();
            g.fillStyle = r ? 'hsl(' + (10 + 20 * Math.sin(now / 60)) + ', 100%, 55%)' : '#ff6d00'; g.fillRect(px + 11 + sx, py + 2, 10, 4);
            g.fillStyle = '#ff6d00'; g.fillRect(px + 13 + sx, py + 6, 3, 7); g.fillRect(px + 18 + sx, py + 6, 2, 4);
            if (r) {                                       // the warning: glowing, shaking, smoking
                var k = 1 - (r.until - now) / (r.until - r.at);
                g.fillStyle = 'rgba(255, 80, 0, ' + (0.3 + 0.3 * k) + ')'; g.fillRect(px - 4, py - 4, TILE + 8, TILE + 8);
                for (var i = 0; i < 4; i++) {
                    var sp = ((now / 600) + i / 4) % 1;
                    g.fillStyle = 'rgba(90, 90, 90, ' + (0.7 * (1 - sp)) + ')';
                    g.beginPath(); g.arc(px + 16 + Math.sin(i * 2 + now / 300) * 6, py + 4 - sp * 30, 4 + sp * 8, 0, Math.PI * 2); g.fill();
                }
            }
        } else if (t === 'o') {                            // a snake's burrow
            var rt = rattleAt(x, y, now), jx = rt ? Math.sin(now / 30) * 2 : 0;
            g.fillStyle = '#5d4126'; g.beginPath(); g.ellipse(px + 16 + jx, py + 18, 11, 7, 0, 0, Math.PI * 2); g.fill();
            g.fillStyle = '#1a1209'; g.beginPath(); g.ellipse(px + 16 + jx, py + 19, 8, 4.5, 0, 0, Math.PI * 2); g.fill();
            if (rt) {
                g.fillStyle = Math.floor(now / 150) % 2 ? '#ff1744' : '#ffea00';
                g.font = 'bold 20px Arial, sans-serif'; g.textAlign = 'center'; g.fillText('!', px + 16, py + 8); g.textAlign = 'left';
            }
        } else if (t === 'O') {                            // a crater: a deep pit now (walk in and you fall in)
            g.fillStyle = '#bdbdbd'; g.beginPath(); g.arc(px + 15, py + 15, 15, 0, Math.PI * 2); g.fill();   // the rim
            g.fillStyle = '#5a5a5a'; g.beginPath(); g.arc(px + 16, py + 16, 13, 0, Math.PI * 2); g.fill();
            var pit = g.createRadialGradient(px + 17, py + 18, 1, px + 16, py + 17, 11);
            pit.addColorStop(0, '#000'); pit.addColorStop(0.7, '#111'); pit.addColorStop(1, '#3a3a3a');
            g.fillStyle = pit; g.beginPath(); g.arc(px + 16, py + 17, 11, 0, Math.PI * 2); g.fill();
        }
    }

    function drawRiver(px, py, x, y, now) {
        var h = hash(x, y);
        g.fillStyle = '#8a1c00'; g.fillRect(px, py, TILE, TILE);
        var f = (now / 60 + y * 11) % TILE;
        g.fillStyle = '#e65100'; g.fillRect(px, py + (f + 4) % TILE, TILE, 3); g.fillRect(px, py + (f + 19) % TILE, TILE, 2);
        g.fillStyle = '#3e1000'; g.fillRect(px + h % 16, py + (h >> 3) % 18, 11, 7); g.fillRect(px + (h >> 5) % 18, py + (h >> 9) % 20 + 6, 8, 5);
        g.fillStyle = 'rgba(255, 171, 0, ' + (0.5 + 0.4 * Math.sin(now / 300 + h)) + ')'; g.fillRect(px + (h >> 2) % 24 + 2, py + (h >> 6) % 24 + 2, 3, 3);
    }

    // eruption lava that has hardened: a lump of dark stone nobody can walk through
    function drawStone(px, py, x, y) {
        var h = hash(x, y);
        g.fillStyle = '#1c1a19'; g.fillRect(px, py, TILE, TILE);
        g.fillStyle = '#3d3936'; g.beginPath(); g.moveTo(px + 3, py + 28); g.lineTo(px + 6 + h % 4, py + 6); g.lineTo(px + 20, py + 3); g.lineTo(px + 29, py + 10 + h % 5); g.lineTo(px + 28, py + 28); g.fill();
        g.fillStyle = '#57514d'; g.fillRect(px + 9, py + 8, 9, 4);
        g.strokeStyle = '#120f0e'; g.lineWidth = 1.5; g.beginPath(); g.moveTo(px + 10, py + 27); g.lineTo(px + 15, py + 17); g.lineTo(px + 22, py + 15); g.stroke();
    }

    // a city road: asphalt, a double yellow line between its two lanes, and arrows the way each lane goes
    function drawLane(t, x, y, px, py) {
        g.fillStyle = '#3a3a3a'; g.fillRect(px, py, TILE, TILE);
        g.fillStyle = '#f2c94c';
        if (t === '<') g.fillRect(px, py + 30, TILE, 2);
        else if (t === '>') g.fillRect(px, py, TILE, 2);
        else if (t === 'v') g.fillRect(px + 30, py, 2, TILE);
        else if (t === '^') g.fillRect(px, py, 2, TILE);
        if (t !== '+' && (x + y) % 3 === 0) {
            var ang = { '>': 0, 'v': Math.PI / 2, '<': Math.PI, '^': -Math.PI / 2 }[t];
            g.save(); g.translate(px + 16, py + 16); g.rotate(ang);
            g.strokeStyle = 'rgba(255,255,255,0.55)'; g.lineWidth = 2;
            g.beginPath(); g.moveTo(-6, 0); g.lineTo(6, 0); g.moveTo(2, -4); g.lineTo(6, 0); g.lineTo(2, 4); g.stroke();
            g.restore();
        }
    }

    function rumbleAt(x, y, now) { for (var i = 0; i < rumbles.length; i++) if (rumbles[i].x === x && rumbles[i].y === y && rumbles[i].until > now) return rumbles[i]; return null; }
    function rattleAt(x, y, now) { for (var i = 0; i < rattles.length; i++) if (rattles[i].x === x && rattles[i].y === y && rattles[i].until > now) return rattles[i]; return null; }

    // the moon: a black sky with stars and the Earth behind the top bar
    function drawSpace(now) {
        g.fillStyle = '#05060f'; g.fillRect(0, 0, 800, MAP_Y);
        for (var i = 0; i < 40; i++) { g.fillStyle = 'rgba(255,255,255,' + (0.3 + 0.7 * ((i * 37) % 10) / 10) + ')'; g.fillRect((i * 97) % 800, (i * 53) % MAP_Y, 1.5, 1.5); }
        g.fillStyle = '#1e88e5'; g.beginPath(); g.arc(372, 30, 15, 0, Math.PI * 2); g.fill();
        g.fillStyle = '#43a047'; g.beginPath(); g.arc(366, 26, 6, 0, Math.PI * 2); g.fill(); g.beginPath(); g.arc(378, 35, 4, 0, Math.PI * 2); g.fill();
    }

    function npcSpeed(kind) { return kind === 'CAR' ? 4.2 : kind === 'SNAKE' ? 2.8 : kind === 'UFO' ? 2.8 : kind === 'BOSS' ? 2.6 : kind === 'MUGGER' ? 3.2 : kind === 'PACMAN' ? 9 : kind === 'ENTITY' ? 4.5 : kind === 'DOPPEL' ? 4 : 1.8; }

    function drawNpcs(dt, now) {
        Object.keys(npcs).forEach(function (id) {
            var n = npcs[id];
            glide(n, dt, npcSpeed(n.kind));
            var px = n.dx * TILE, py = MAP_Y + n.dy * TILE, cx = px + 16, cy = py + 16;
            var ang = { N: -Math.PI / 2, S: Math.PI / 2, E: 0, W: Math.PI }[n.dir] || 0;
            g.save(); g.translate(cx, cy);
            if (n.kind === 'CAR') {
                g.rotate(ang);
                g.fillStyle = 'rgba(0,0,0,0.35)'; g.fillRect(-14, -9, 30, 20);
                g.fillStyle = CAR_COLORS[n.id % CAR_COLORS.length]; g.fillRect(-15, -10, 30, 20);
                g.fillStyle = '#263238'; g.fillRect(2, -8, 7, 16); g.fillRect(-11, -8, 5, 16);
                g.fillStyle = '#fff59d'; g.fillRect(13, -9, 3, 4); g.fillRect(13, 5, 3, 4);
                g.fillStyle = '#b71c1c'; g.fillRect(-16, -9, 2, 4); g.fillRect(-16, 5, 2, 4);
            } else if (n.kind === 'SNAKE') {
                g.rotate(ang);
                g.strokeStyle = '#558b2f'; g.lineWidth = 6; g.lineCap = 'round'; g.beginPath();
                for (var i = 0; i <= 10; i++) { var sx = -14 + i * 2.6, sy = Math.sin(i * 0.9 - now / 90) * 4; if (i === 0) g.moveTo(sx, sy); else g.lineTo(sx, sy); }
                g.stroke();
                g.fillStyle = '#33691e'; g.beginPath(); g.ellipse(13, 0, 6, 4.5, 0, 0, Math.PI * 2); g.fill();
                g.fillStyle = '#ffeb3b'; g.fillRect(14, -3, 2, 2); g.fillRect(14, 1, 2, 2);
                if (Math.floor(now / 200) % 2) { g.strokeStyle = '#e53935'; g.lineWidth = 1.5; g.beginPath(); g.moveTo(18, 0); g.lineTo(23, 0); g.lineTo(25, -2); g.moveTo(23, 0); g.lineTo(25, 2); g.stroke(); }
                g.lineCap = 'butt';
            } else if (n.kind === 'BLASTER') {             // a blaster lying on the ground: walk over it to pick it up
                var pulse = 0.5 + 0.5 * Math.sin(now / 180 + n.id);
                g.fillStyle = 'rgba(255, 213, 79, ' + (0.18 + 0.22 * pulse) + ')'; g.beginPath(); g.arc(0, 0, 12 + 2 * pulse, 0, Math.PI * 2); g.fill();
                drawGun(0, 1, 'E', 1.15);
                g.fillStyle = '#ffd54f'; g.beginPath(); g.arc(10, -10, 6, 0, Math.PI * 2); g.fill();
                g.fillStyle = '#1a1200'; g.font = 'bold 9px Arial, sans-serif'; g.textAlign = 'center'; g.fillText(n.shots, 10, -7); g.textAlign = 'left';
            } else if (n.kind === 'UFO') {
                // drawn above the players (drawSkies)
            } else if (n.kind === 'BOSS') {
                drawOverlord(n, now);
            } else if (n.kind === 'ALIEN') {               // an alien: green, big black eyes, glowing when it aims
                var aiming = aims.some(function (a) { return a.x === n.x && a.y === n.y && a.until > now; });
                if (aiming) { g.fillStyle = 'rgba(255, 30, 30, ' + (0.3 + 0.3 * Math.sin(now / 50)) + ')'; g.beginPath(); g.arc(0, 0, 17, 0, Math.PI * 2); g.fill(); }
                g.strokeStyle = '#76ff03'; g.lineWidth = 2; g.beginPath(); g.moveTo(-5, -10); g.lineTo(-9, -16); g.moveTo(5, -10); g.lineTo(9, -16); g.stroke();
                g.fillStyle = '#ff1744'; g.beginPath(); g.arc(-9, -16, 2, 0, Math.PI * 2); g.arc(9, -16, 2, 0, Math.PI * 2); g.fill();
                g.fillStyle = '#64dd17'; g.beginPath(); g.ellipse(0, -3, 10, 9, 0, 0, Math.PI * 2); g.fill();
                g.fillRect(-6, 4, 12, 9);
                g.fillStyle = '#000'; g.beginPath(); g.ellipse(-4, -4, 3.5, 5, -0.4, 0, Math.PI * 2); g.ellipse(4, -4, 3.5, 5, 0.4, 0, Math.PI * 2); g.fill();
                g.fillStyle = '#9e9e9e'; g.fillRect(6, 6, 9, 3);   // the blaster
                if (n.max > 1 && n.hp < n.max) {            // hurt: how many more shots it takes
                    g.fillStyle = 'rgba(0,0,0,0.7)'; g.fillRect(-12, -24, 24, 5);
                    g.fillStyle = '#76ff03'; g.fillRect(-11, -23, 22 * n.hp / n.max, 3);
                }
            } else if (n.kind === 'PACMAN') {              // Pac-Man: chomping, facing the way he's going
                var mouth = 0.25 + 0.25 * Math.abs(Math.sin(now / 70));
                g.rotate(ang);
                g.fillStyle = '#ffff00'; g.beginPath(); g.moveTo(0, 0); g.arc(0, 0, 13, mouth * Math.PI, (2 - mouth) * Math.PI); g.closePath(); g.fill();
                if (n.hunting) { g.strokeStyle = 'rgba(255, 60, 0, ' + (0.5 + 0.5 * Math.sin(now / 60)) + ')'; g.lineWidth = 2; g.beginPath(); g.arc(0, 0, 15, 0, Math.PI * 2); g.stroke(); }
            } else if (n.kind === 'ENTITY') {              // an entity: a spinning, flickering many-pointed thing with one eye
                g.globalAlpha = 0.55 + 0.45 * Math.abs(Math.sin(now / 130 + n.id));
                g.rotate(now / 400 + n.id);
                for (var ring = 2; ring >= 0; ring--) {
                    var pts = 5 + ring * 2, R = 7 + ring * 5;
                    g.fillStyle = 'hsl(' + ((now / 5 + ring * 90 + n.id * 40) % 360) + ', 100%, ' + (55 + ring * 5) + '%)';
                    g.beginPath();
                    for (var k = 0; k <= pts * 2; k++) { var a = k * Math.PI / pts, rr = k % 2 ? R * 0.45 : R; g[k ? 'lineTo' : 'moveTo'](Math.cos(a) * rr, Math.sin(a) * rr); }
                    g.fill();
                }
                g.rotate(-(now / 400 + n.id));
                g.fillStyle = '#fff'; g.beginPath(); g.ellipse(0, 0, 5, 3.5, 0, 0, Math.PI * 2); g.fill();
                g.fillStyle = '#000'; g.beginPath(); g.arc(Math.sin(now / 300) * 2, 0, 2, 0, Math.PI * 2); g.fill();
                g.globalAlpha = 1;
            } else if (n.kind === 'DOPPEL') {              // a doppelganger: a player, nearly. Its colours don't quite line up.
                var jit = Math.sin(now / 37 + n.id) * 2;
                g.globalAlpha = 0.5; g.fillStyle = '#ff00ff'; g.fillRect(-16 + jit, -16, TILE, TILE);
                g.globalAlpha = 1;
                if (alien.naturalWidth) g.drawImage(alien, -16 - jit / 2, -16, TILE, TILE);
                g.globalAlpha = 0.35; g.fillStyle = '#00ffff'; g.fillRect(-16 - jit, -16, TILE, TILE); g.globalAlpha = 1;
                g.font = (touch ? 17 : 11) + 'px Dialog, Arial, sans-serif'; g.textAlign = 'center';
                g.fillStyle = 'rgba(0,0,0,0.75)'; g.fillText(n.name, 1, -18);
                g.fillStyle = '#ffe27a'; g.fillText(n.name, 0, -19); g.textAlign = 'left';
            } else if (n.kind === 'PORTAL') {              // a portal: a swirl, cyan for one pair, magenta for the other
                var col = n.pair ? '255, 64, 255' : '0, 229, 255';
                for (var sp = 0; sp < 3; sp++) {
                    g.strokeStyle = 'rgba(' + col + ', ' + (0.9 - sp * 0.25) + ')'; g.lineWidth = 2.5;
                    g.beginPath(); g.arc(0, 0, 13 - sp * 4, now / (150 - sp * 30) + sp, now / (150 - sp * 30) + sp + Math.PI * 1.4); g.stroke();
                }
                g.fillStyle = 'rgba(' + col + ', 0.35)'; g.beginPath(); g.arc(0, 0, 5, 0, Math.PI * 2); g.fill();
            } else if (n.kind === 'MUGGER') {              // a mugger: dark hoodie, a knife out the way he's going
                var flip = n.dir === 'W' ? -1 : 1, bob = Math.sin(now / 90 + n.id) * 1.2;
                g.fillStyle = 'rgba(0,0,0,0.3)'; g.beginPath(); g.ellipse(0, 13, 9, 3, 0, 0, Math.PI * 2); g.fill();
                g.fillStyle = '#1c1c22'; g.fillRect(-4, 6 + bob, 3, 8); g.fillRect(1, 6 - bob, 3, 8);          // legs
                g.fillStyle = '#37373f'; g.fillRect(-7, -4, 14, 12);                                          // hoodie
                g.beginPath(); g.arc(0, -8, 7, 0, Math.PI * 2); g.fill();                                       // hood
                g.fillStyle = '#d7a77e'; g.fillRect(-3 + flip, -9, 6, 5);                                     // face in the hood
                g.fillStyle = '#111'; g.fillRect(-1 + flip * 2, -8, 1.5, 1.5); g.fillRect(1.5 + flip * 2, -8, 1.5, 1.5);
                g.fillStyle = '#111'; g.fillRect(-3 + flip, -5, 6, 2);                                         // a mask over the mouth
                g.save(); g.scale(flip, 1);
                g.fillStyle = '#5d4037'; g.fillRect(6, 0, 4, 3);                                               // the knife's handle, in his hand
                g.fillStyle = '#e0e0e0'; g.beginPath(); g.moveTo(10, 0); g.lineTo(17, 1.5); g.lineTo(10, 3); g.fill();
                g.restore();
            }
            g.restore();
        });
    }

    // a ray gun: for blasters on the ground, and the one in your hand
    // where the gun is held, from the middle of the player's tile: in a hand at its side, never between its legs
    var GUN_HAND = { S: [13, 7], N: [-13, -3], E: [17, -1], W: [-17, -1] };

    function drawGun(x, y, dir, k) {
        g.save(); g.translate(x, y); g.rotate({ N: -Math.PI / 2, S: Math.PI / 2, E: 0, W: Math.PI }[dir] || 0); g.scale(k, k);
        g.fillStyle = '#455a64'; g.fillRect(-6, 1, 4, 7);                    // grip
        g.fillStyle = '#cfd8dc'; g.fillRect(-8, -3, 12, 6);                  // body
        g.fillStyle = '#90a4ae'; g.fillRect(4, -2, 6, 4);                    // barrel
        g.fillStyle = '#ff1744'; g.fillRect(9, -2.5, 2.5, 5);                // muzzle
        g.fillStyle = '#80deea'; g.fillRect(-5, -2, 2, 4); g.fillRect(-1, -2, 2, 4);   // coils
        g.restore();
    }

    // the Overlord: a big purple alien in a crown, with its health over its head
    function drawOverlord(n, now) {
        var mad = aims.some(function (a) { return a.x === n.x && a.y === n.y && a.until > now; }) || slams.some(function (s) { return s.x === n.x && s.y === n.y && s.until > now; });
        g.fillStyle = 'rgba(170, 0, 255, ' + (0.18 + 0.12 * Math.sin(now / 160)) + ')'; g.beginPath(); g.arc(0, 0, 25, 0, Math.PI * 2); g.fill();
        if (mad) { g.fillStyle = 'rgba(255, 23, 68, ' + (0.3 + 0.3 * Math.sin(now / 45)) + ')'; g.beginPath(); g.arc(0, 0, 23, 0, Math.PI * 2); g.fill(); }
        g.save(); g.scale(1.55, 1.55);
        g.fillStyle = '#7b1fa2'; g.beginPath(); g.ellipse(0, -3, 11, 10, 0, 0, Math.PI * 2); g.fill();
        g.fillRect(-7, 4, 14, 10);
        g.fillStyle = '#ffca28'; g.beginPath(); g.moveTo(-8, -10); g.lineTo(-8, -17); g.lineTo(-4, -13); g.lineTo(0, -19); g.lineTo(4, -13); g.lineTo(8, -17); g.lineTo(8, -10); g.closePath(); g.fill();
        g.fillStyle = mad ? '#ff1744' : '#ff5252'; g.beginPath(); g.ellipse(-4, -4, 3.5, 4.5, -0.4, 0, Math.PI * 2); g.ellipse(4, -4, 3.5, 4.5, 0.4, 0, Math.PI * 2); g.fill();
        g.fillStyle = '#000'; g.fillRect(-4, 6, 8, 2);
        g.restore();
        // health
        var w = 46, k = Math.max(0, n.hp / n.max);
        g.fillStyle = 'rgba(0,0,0,0.7)'; g.fillRect(-w / 2 - 1, -40, w + 2, 8);
        g.fillStyle = k > 0.5 ? '#76ff03' : k > 0.25 ? '#ffd600' : '#ff1744'; g.fillRect(-w / 2, -39, w * k, 6);
        g.fillStyle = '#e1bee7'; g.font = 'bold 9px Arial, sans-serif'; g.textAlign = 'center'; g.fillText('OVERLORD ' + n.hp + '/' + n.max, 0, -43); g.textAlign = 'left';
    }

    // under the players: where the Overlord's slam is about to land
    function drawSlams(now) {
        slams = slams.filter(function (s) { return s.until > now; });
        slams.forEach(function (s) {
            var k = Math.min(1, (now - s.at) / Math.max(1, s.until - s.at));
            for (var dy = -s.r; dy <= s.r; dy++)
                for (var dx = -s.r; dx <= s.r; dx++) {
                    if (Math.abs(dx) + Math.abs(dy) > s.r) continue;
                    var tx = (s.x + dx) * TILE, ty = MAP_Y + (s.y + dy) * TILE;
                    g.fillStyle = 'rgba(255, 23, 68, ' + (0.15 + 0.3 * k + 0.1 * Math.sin(now / 50)) + ')'; g.fillRect(tx, ty, TILE, TILE);
                }
            g.strokeStyle = 'rgba(255, 210, 0, 0.9)'; g.lineWidth = 3;
            g.beginPath(); g.arc(s.x * TILE + 16, MAP_Y + s.y * TILE + 16, (s.r + 0.5) * TILE * (1 - k * 0.85), 0, Math.PI * 2); g.stroke();
        });
    }

    // above the players: UFOs and their beams, shots, hits, the slam's shockwave, and who's being beamed up
    function drawSkies(now) {
        shots = shots.filter(function (s) { return s.until > now; });
        shots.forEach(function (s) {
            var v = { N: [0, -1], S: [0, 1], E: [1, 0], W: [-1, 0] }[s.dir], k = (s.until - now) / 260;
            var x0 = s.x * TILE + 16 + v[0] * 12, y0 = MAP_Y + s.y * TILE + 16 + v[1] * 12, x1 = (s.x + v[0] * s.len) * TILE + 16, y1 = MAP_Y + (s.y + v[1] * s.len) * TILE + 16;
            g.strokeStyle = 'rgba(255, 213, 79, ' + k + ')'; g.lineWidth = 7; g.beginPath(); g.moveTo(x0, y0); g.lineTo(x1, y1); g.stroke();
            g.strokeStyle = 'rgba(255, 255, 255, ' + k + ')'; g.lineWidth = 2; g.beginPath(); g.moveTo(x0, y0); g.lineTo(x1, y1); g.stroke();
        });
        blasts = blasts.filter(function (b) { return b.until > now; });
        blasts.forEach(function (b) {
            var k = 1 - (b.until - now) / 600, cx = b.x * TILE + 16, cy = MAP_Y + b.y * TILE + 16;
            g.fillStyle = 'rgba(255, 145, 0, ' + (1 - k) + ')'; g.beginPath(); g.arc(cx, cy, 6 + 18 * k, 0, Math.PI * 2); g.fill();
            g.fillStyle = 'rgba(255, 255, 160, ' + (1 - k) + ')'; g.beginPath(); g.arc(cx, cy, 3 + 9 * k, 0, Math.PI * 2); g.fill();
            for (var i = 0; i < 8; i++) { var a = i * Math.PI / 4; g.fillStyle = 'rgba(118, 255, 3, ' + (1 - k) + ')'; g.fillRect(cx + Math.cos(a) * 26 * k - 2, cy + Math.sin(a) * 26 * k - 2, 4, 4); }
        });
        booms = booms.filter(function (b) { return b.until > now; });
        booms.forEach(function (b) {
            var k = 1 - (b.until - now) / 700, cx = b.x * TILE + 16, cy = MAP_Y + b.y * TILE + 16;
            g.strokeStyle = 'rgba(255, 255, 255, ' + (1 - k) + ')'; g.lineWidth = 6; g.beginPath(); g.arc(cx, cy, (b.r + 0.7) * TILE * k, 0, Math.PI * 2); g.stroke();
            g.fillStyle = 'rgba(255, 80, 0, ' + 0.4 * (1 - k) + ')'; g.beginPath(); g.arc(cx, cy, (b.r + 0.5) * TILE * k, 0, Math.PI * 2); g.fill();
        });
        // UFOs, and the beam from one down to its victim
        Object.keys(npcs).forEach(function (id) {
            var n = npcs[id];
            if (n.kind !== 'UFO') return;
            var victim = null;
            Object.keys(beams).forEach(function (pid) { if (beams[pid].ufo === id && players[pid]) victim = players[pid]; });
            // beaming someone up it hangs well above them, so you can see them in the beam
            var cx = n.dx * TILE + 16, cy = MAP_Y + n.dy * TILE + (victim ? -26 : 6) + Math.sin(now / 250 + n.id) * 3;
            if (victim) {
                var vx = victim.dx * TILE + 16, vy = MAP_Y + victim.dy * TILE + 30;
                var grad = g.createLinearGradient(0, cy, 0, vy);
                grad.addColorStop(0, 'rgba(178, 255, 89, 0.75)'); grad.addColorStop(1, 'rgba(178, 255, 89, 0.15)');
                g.fillStyle = grad; g.beginPath(); g.moveTo(cx - 8, cy + 4); g.lineTo(cx + 8, cy + 4); g.lineTo(vx + 18, vy); g.lineTo(vx - 18, vy); g.closePath(); g.fill();
                for (var i = 0; i < 6; i++) { var t = ((now / 600) + i / 6) % 1; g.fillStyle = 'rgba(255,255,255,' + (1 - t) + ')'; g.fillRect(vx - 12 + (i * 37) % 24, vy - t * (vy - cy), 2, 2); }
            } else {
                g.fillStyle = 'rgba(0, 0, 0, 0.3)'; g.beginPath(); g.ellipse(n.dx * TILE + 16, MAP_Y + n.dy * TILE + 26, 12, 4, 0, 0, Math.PI * 2); g.fill();   // its shadow
            }
            g.save(); g.translate(cx, cy); g.scale(1.25, 1.25); g.translate(-cx, -cy);
            g.fillStyle = '#80deea'; g.beginPath(); g.ellipse(cx, cy - 4, 8, 7, 0, Math.PI, 0); g.fill();             // dome
            g.fillStyle = '#90a4ae'; g.beginPath(); g.ellipse(cx, cy, 19, 6, 0, 0, Math.PI * 2); g.fill();          // saucer
            g.fillStyle = '#546e7a'; g.beginPath(); g.ellipse(cx, cy + 2, 19, 3, 0, 0, Math.PI); g.fill();
            for (var j = 0; j < 5; j++) { g.fillStyle = ['#ff1744', '#ffea00', '#00e676', '#2979ff', '#ff4081'][(j + Math.floor(now / 160)) % 5]; g.fillRect(cx - 14 + j * 7, cy - 1, 3, 3); }
            g.restore();
        });
        // a bar over anyone being beamed up: how close they are to breaking free
        Object.keys(beams).forEach(function (pid) {
            var p = players[pid], b = beams[pid];
            if (!p || pid === me) return;
            var x = p.dx * TILE + 16, y = MAP_Y + p.dy * TILE - 14;
            g.fillStyle = 'rgba(0,0,0,0.7)'; g.fillRect(x - 21, y - 4, 42, 7);
            g.fillStyle = '#4fc3f7'; g.fillRect(x - 20, y - 3, 40 * Math.min(1, b.count / b.need), 5);
        });
        // your blaster, in your hand, pointing the way it will fire
        var mine = players[me];
        if (mine && myAmmo > 0 && aliveMap[me] && !beams[me]) {
            var v = { N: [0, -1], S: [0, 1], E: [1, 0], W: [-1, 0] }[myFacing];
            var hand = GUN_HAND[myFacing] || GUN_HAND.S;
            drawGun(mine.dx * TILE + 16 + hand[0], MAP_Y + mine.dy * TILE + 16 + hand[1], myFacing, 0.9);
        }
    }

    // the desert: how much water you have left. Low, it flashes.
    function drawWaterHud(now) {
        if (worldN !== 3 || !players[me] || !aliveMap[me] || !lava.round || ['READY', 'BUBBLE', 'CALM', 'LAVA'].indexOf(lava.phase) < 0) return;
        var low = myWater < 30, x = 6, y = CHAT_Y - 34, w = touch ? 250 : 220;
        g.fillStyle = 'rgba(0,0,0,0.65)'; g.fillRect(x, y, w, 28);
        g.fillStyle = '#4fc3f7'; g.beginPath(); g.moveTo(x + 18, y + 5); g.quadraticCurveTo(x + 27, y + 17, x + 18, y + 23); g.quadraticCurveTo(x + 9, y + 17, x + 18, y + 5); g.fill();   // a drop
        g.fillStyle = '#222'; g.fillRect(x + 34, y + 8, w - 44, 12);
        g.fillStyle = low ? (Math.floor(now / 250) % 2 ? '#ff5252' : '#ffab40') : '#29b6f6';
        g.fillRect(x + 34, y + 8, (w - 44) * Math.max(0, myWater) / 100, 12);
        g.fillStyle = 'white'; g.textAlign = 'center';
        fitText(low ? 'THIRSTY! FIND WATER' : 'WATER ' + myWater, x + 34 + (w - 44) / 2, y + 18, 11, w - 50, 'bold');
        g.textAlign = 'left';
    }

    // a world's record and who holds it, for the world cards: solo or multiplayer
    function recordText(n, multi) {
        var r = records[n];
        if (!r) return '';
        var rounds = multi ? r.multi : r.solo, who = multi ? r.holders : r.holder;
        if (!rounds || who === '-') return 'No record yet';
        return 'Record: ' + rounds + ' by ' + who;
    }

    // the bottom of the moon's map: your shots, and, caught in a beam, how to get out
    function drawMoonHud(now) {
        if (worldN !== 6 || !players[me]) return;
        if (myAmmo > 0 && aliveMap[me] && !beams[me]) {
            g.fillStyle = 'rgba(0,0,0,0.65)'; g.fillRect(6, CHAT_Y - 34, touch ? 250 : 220, 28);
            drawGun(24, CHAT_Y - 20, 'E', 1);
            g.fillStyle = '#ffd54f'; fitText('x' + myAmmo + (touch ? '   tap FIRE' : '   SPACE to fire'), 42, CHAT_Y - 14, touch ? 18 : 14, touch ? 205 : 175, 'bold');
        }
        var b = beams[me];
        if (b) {
            // in the half of the map you're not in, so you can watch the UFO and its beam
            var left = Math.max(0, b.until - now), shake = Math.sin(now / 25) * 3;
            var top = players[me].dy < mapH / 2 ? CHAT_Y - 132 : MAP_Y + 10, y0 = top - 200;
            g.fillStyle = 'rgba(0, 20, 0, 0.78)'; g.fillRect(150, top, 500, 122);
            g.strokeStyle = '#b2ff59'; g.lineWidth = 3; g.strokeRect(150, top, 500, 122);
            g.textAlign = 'center'; g.fillStyle = '#b2ff59';
            fitText('A UFO HAS YOU!', 400 + shake, y0 + 232, touch ? 32 : 28, 470, 'bold');
            g.fillStyle = 'white';
            fitText(touch ? 'Tap ESCAPE as fast as you can!' : 'Mash SPACE as fast as you can!', 400, y0 + 258, touch ? 21 : 17, 470);
            g.fillStyle = '#222'; g.fillRect(180, y0 + 270, 440, 22);
            g.fillStyle = '#4fc3f7'; g.fillRect(180, y0 + 270, 440 * Math.min(1, b.count / b.need), 22);
            g.fillStyle = 'white'; fitText(b.count + ' / ' + b.need, 400, y0 + 287, 16, 200, 'bold');
            g.fillStyle = '#ff5252'; g.fillRect(180, y0 + 300, 440 * left / 10000, 7);
            g.fillStyle = '#ffcdd2'; fitText((left / 1000).toFixed(1) + 's', 400, y0 + 318, 13, 200);
            g.textAlign = 'left';
        }
    }

    // an alien taking aim: a dashed red line down its row or column, then the beam
    function drawLasers(now) {
        aims = aims.filter(function (a) { return a.until > now - 100; });
        zaps = zaps.filter(function (z) { return z.until > now; });
        aims.forEach(function (a) {
            var v = { N: [0, -1], S: [0, 1], E: [1, 0], W: [-1, 0] }[a.dir];
            g.strokeStyle = 'rgba(255, 23, 68, ' + (0.4 + 0.4 * Math.sin(now / 60)) + ')'; g.lineWidth = 3; g.setLineDash([8, 6]);
            g.beginPath(); g.moveTo(a.x * TILE + 16, MAP_Y + a.y * TILE + 16); g.lineTo((a.x + v[0] * a.len) * TILE + 16, MAP_Y + (a.y + v[1] * a.len) * TILE + 16); g.stroke();
            g.setLineDash([]);
        });
        zaps.forEach(function (z) {
            var v = { N: [0, -1], S: [0, 1], E: [1, 0], W: [-1, 0] }[z.dir], k = (z.until - now) / 350;
            var x0 = z.x * TILE + 16, y0 = MAP_Y + z.y * TILE + 16, x1 = (z.x + v[0] * (z.len + 0.5)) * TILE + 16, y1 = MAP_Y + (z.y + v[1] * (z.len + 0.5)) * TILE + 16;
            g.strokeStyle = 'rgba(255, 23, 68, ' + k + ')'; g.lineWidth = 12; g.beginPath(); g.moveTo(x0, y0); g.lineTo(x1, y1); g.stroke();
            g.strokeStyle = 'rgba(255, 255, 255, ' + k + ')'; g.lineWidth = 4; g.beginPath(); g.moveTo(x0, y0); g.lineTo(x1, y1); g.stroke();
        });
    }

    // alone between games: pick a world
    var pickCards = [];
    function drawPicker(now) {
        var bx = 70, by = MAP_Y + 34, bw = 660, bh = 380;
        g.fillStyle = 'rgba(0, 0, 0, 0.82)'; g.fillRect(bx, by, bw, bh);
        g.strokeStyle = '#ff5a1f'; g.lineWidth = 3; g.strokeRect(bx, by, bw, bh);
        g.textAlign = 'center'; g.fillStyle = '#ffd27a';
        fitText('Pick a world', 400, by + 44, touch ? 36 : 30, 600, 'bold');
        g.fillStyle = '#9a9a9a';
        fitText(touch ? 'Tap one to play it.' : 'Click one, or press 1 to 8.', 400, by + 72, touch ? 20 : 15, 600);
        pickCards = [];
        for (var i = 0; i < 8; i++) {
            var cx = bx + 24 + (i % 4) * 155, cy = by + 96 + Math.floor(i / 4) * 135, cw = 146, ch = 120;
            pickCards.push({ x: cx, y: cy, w: cw, h: ch, n: i + 1 });
            var sel = worldN === i + 1;
            g.fillStyle = WORLDS[i].sky; g.fillRect(cx, cy, cw, ch);
            drawPreview(i + 1, cx, cy, cw, now);
            g.fillStyle = 'rgba(0,0,0,0.62)'; g.fillRect(cx, cy + ch - 46, cw, 46);
            g.strokeStyle = sel ? '#ffd27a' : '#555'; g.lineWidth = sel ? 3 : 1.5; g.strokeRect(cx, cy, cw, ch);
            g.fillStyle = 'white'; fitText((i + 1) + '. ' + WORLDS[i].name, cx + cw / 2, cy + ch - 26, touch ? 22 : 18, cw - 10, 'bold');
            g.fillStyle = '#cfcfcf'; fitText(WORLDS[i].blurb, cx + cw / 2, cy + ch - 8, touch ? 16 : 13, cw - 10);
            var rt = recordText(i + 1, false);           // the world record, and who holds it
            if (rt) {
                g.fillStyle = 'rgba(0,0,0,0.7)'; g.fillRect(cx + 4, cy + 4, cw - 8, touch ? 24 : 20);
                g.fillStyle = '#ffd27a'; fitText(rt, cx + cw / 2, cy + (touch ? 21 : 18), touch ? 15 : 13, cw - 14, 'bold');
            }
        }
        g.textAlign = 'left';
    }

    // a little picture of each world for its card
    function drawPreview(n, cx, cy, cw, now) {
        var saveW = worldN; worldN = n;
        var sample = { 1: '..~~=..#', 2: '.._T..__', 3: '..T.o.=.', 4: '..LV..#.', 5: '<<<<<<>>>>>>', 6: '..O.#...', 7: '#####.*..#.#', 8: '.#..#.#..#..' }[n];
        g.save(); g.beginPath(); g.rect(cx, cy, cw, 74); g.clip();
        for (var i = 0; i < sample.length; i++) {
            var t = sample.charAt(i), tx = cx + 4 + (i % 6) * 31, ty = cy + 4 + Math.floor(i / 6) * 34;
            drawTile(t, 100 + i, 100, tx, ty, now);
        }
        for (i = sample.length; i < 12; i++) drawTile('.', 100 + i, 101, cx + 4 + (i % 6) * 31, cy + 4 + Math.floor(i / 6) * 34, now);
        if (n === 7) {                                    // Pac-Man himself, and a ghost
            var mouth = 0.25 + 0.25 * Math.abs(Math.sin(now / 90));
            g.fillStyle = '#ffff00'; g.beginPath(); g.moveTo(cx + 40, cy + 40); g.arc(cx + 40, cy + 40, 14, mouth * Math.PI, (2 - mouth) * Math.PI); g.closePath(); g.fill();
            for (var d = 0; d < 3; d++) { g.fillStyle = '#ffb8ae'; g.fillRect(cx + 62 + d * 14, cy + 38, 4, 4); }
            drawGhost('0', cx + 100, cy + 22, now);
        }
        g.restore();
        worldN = saveW;
    }

    function glide(p, dt, speed) {
        var stepLen = dt * speed;
        ['x', 'y'].forEach(function (a) {
            var d = p[a] - p['d' + a];
            if (Math.abs(d) > 2 || Math.abs(d) <= stepLen) p['d' + a] = p[a];
            else p['d' + a] += d > 0 ? stepLen : -stepLen;
        });
    }

    // ---- single player, multiplayer, and the lobby (2026) ----
    var mode = 'MENU', menuInfo = { lobby: 0, running: false };
    var roster = {};                        // player id -> 'R' ready, 'N' not yet, 'S' spectating
    var votes = {};                         // player id -> the world (1 to 8) they voted for
    var hits = [];                          // clickable things drawn this frame: {x, y, w, h, act}

    function modePacket(w) {
        if (w[0] === 'MENU') {
            mode = 'MENU'; menuInfo = { lobby: parseInt(w[1], 10) || 0, running: w[2] === '1' };
            clearWorld();
        } else {
            mode = w[0]; clearWorld();
        }
    }

    function clearWorld() {
        map = null; players = {}; me = -1; held = null; roster = {}; votes = {};
        bubbling = {}; burning = {}; aliveMap = {}; over = null; diedAt = 0; confetti = [];
        npcs = {}; rumbles = []; rattles = []; aims = []; zaps = []; hotSet = {}; stoneSet = {}; hotSince = {};
        lava.phase = 'IDLE';
    }

    function hit(x, y, w, h, act) { hits.push({ x: x, y: y, w: w, h: h, act: act }); }

    function button(label, x, y, w, h, fill, act, textColor) {
        g.fillStyle = fill; g.fillRect(x, y, w, h);
        g.strokeStyle = 'rgba(0,0,0,0.5)'; g.lineWidth = 2; g.strokeRect(x, y, w, h);
        g.fillStyle = textColor || '#1a1a1a'; g.textAlign = 'center';
        fitText(label, x + w / 2, y + h / 2 + (touch ? 8 : 6), touch ? 24 : 18, w - 10, 'bold');
        g.textAlign = 'left';
        hit(x, y, w, h, act);
    }

    // after logging in: alone, or with everyone else
    function drawMenu(now) {
        for (var x = 0; x < 25; x++) drawLava(x * 32, 460, x, 0, now);
        g.textAlign = 'center';
        var grad = g.createLinearGradient(0, 60, 0, 150);
        grad.addColorStop(0, '#ffe082'); grad.addColorStop(1, '#d50000');
        g.fillStyle = grad;
        g.font = 'bold 54px Impact, "Arial Black", Arial, sans-serif';
        g.fillText('THE FLOOR IS LAVA', 400, 130);
        g.textAlign = 'left';
        var cards = [
            { t: 'Single player', d: 'Pick one of eight worlds and go for its record.', act: function () { send('MODE', 'SOLO'); }, c: '#ff9800' },
            { t: 'Multiplayer', d: menuInfo.running ? 'A game is on: you\'ll watch it, then play the next one.' : (menuInfo.lobby ? menuInfo.lobby + (menuInfo.lobby === 1 ? ' player' : ' players') + ' in the lobby.' : 'Nobody in the lobby yet. Go in and wait.'), act: function () { send('MODE', 'MULTI'); }, c: '#ff5a1f' }
        ];
        cards.forEach(function (c, i) {
            var cx = 80 + i * 330, cy = 200, cw = 310, ch = 220;
            g.fillStyle = '#1a1a1a'; g.fillRect(cx, cy, cw, ch);
            g.strokeStyle = c.c; g.lineWidth = 3; g.strokeRect(cx, cy, cw, ch);
            g.fillStyle = c.c; g.textAlign = 'center';
            fitText(c.t, cx + cw / 2, cy + 70, touch ? 40 : 34, cw - 20, 'bold');
            g.fillStyle = '#cfcfcf';
            wrap(c.d, cx + cw / 2, cy + 115, cw - 40, touch ? 21 : 16);
            g.fillStyle = c.c; g.fillRect(cx + 60, cy + ch - 56, cw - 120, 40);
            g.fillStyle = '#1a1a1a'; fitText('Play', cx + cw / 2, cy + ch - 29, touch ? 24 : 20, cw - 140, 'bold');
            g.textAlign = 'left';
            hit(cx, cy, cw, ch, c.act);
        });
    }

    // centred text over as many lines as it needs
    function wrap(text, x, y, maxW, size) {
        g.font = size + 'px Dialog, Arial, sans-serif';
        var words = text.split(' '), line = '', lineH = size * 1.3;
        words.forEach(function (w) {
            var t = line ? line + ' ' + w : w;
            if (g.measureText(t).width > maxW && line) { g.fillText(line, x, y); y += lineH; line = w; }
            else line = t;
        });
        if (line) g.fillText(line, x, y);
    }

    // the multiplayer lobby: who's here, who's ready, and your buttons
    function drawLobby(now) {
        var ids = Object.keys(roster), mine = roster[me];
        var bx = 90, bw = 620, bh = touch ? 304 : 280, by = CHAT_Y - bh - 10;
        g.fillStyle = 'rgba(0, 0, 0, 0.85)'; g.fillRect(bx, by, bw, bh);
        g.strokeStyle = '#ff5a1f'; g.lineWidth = 3; g.strokeRect(bx, by, bw, bh);
        var players2 = ids.filter(function (id) { return roster[id] !== 'S'; }), ready = players2.filter(function (id) { return roster[id] === 'R'; });
        g.fillStyle = '#ffd27a';
        fitText('Multiplayer lobby', bx + 16, by + 30, touch ? 26 : 20, 300, 'bold');
        g.fillStyle = '#cfcfcf'; g.textAlign = 'right';
        var msg = lava.phase === 'LOBBY' ? 'Everyone\'s ready. Starting in ' + secsLeft() + '...'
            : players2.length < 2 ? 'Waiting for another player...' : ready.length + ' of ' + players2.length + ' ready';
        fitText(msg, bx + bw - 16, by + 30, touch ? 20 : 15, 300);
        g.textAlign = 'left';
        // the roster, two columns
        ids.slice(0, 8).forEach(function (id, i) {
            var p = players[id], st = roster[id], x = bx + 16 + (i % 2) * 300, y = by + 60 + Math.floor(i / 2) * (touch ? 26 : 22);
            g.fillStyle = st === 'R' ? '#66bb6a' : st === 'S' ? '#4fc3f7' : '#9a9a9a';
            fitText(st === 'R' ? 'Ready' : st === 'S' ? 'Watching' : 'Not ready', x, y, touch ? 17 : 13, 90, 'bold');
            g.fillStyle = id === me ? 'white' : '#ffe27a';
            fitText(p ? p.name : '?', x + 92, y, touch ? 19 : 15, 190);
        });
        if (ids.length > 8) { g.fillStyle = '#9a9a9a'; fitText('and ' + (ids.length - 8) + ' more', bx + 16, by + 60 + 4 * (touch ? 26 : 22), 13, 200); }
        // the vote for the next world: one card each, with its votes; yours is outlined
        drawVotes(bx + 16, by + 60 + 4 * (touch ? 26 : 22) + 4, bw - 32, touch ? 72 : 66, mine !== 'S', now);
        // your buttons
        var y0 = by + bh - (touch ? 56 : 50), h = touch ? 46 : 40;
        if (mine !== 'S')
            button(mine === 'R' ? 'Not ready' : 'Ready', bx + 16, y0, 200, h, mine === 'R' ? '#9e9e9e' : '#66bb6a', function () { send('READY', mine === 'R' ? '0' : '1'); });
        button(mine === 'S' ? 'Play instead' : 'Spectate', bx + 230, y0, 200, h, '#4fc3f7', function () { send('SPECTATE', mine === 'S' ? '0' : '1'); });
        g.fillStyle = '#9a9a9a';
        if (mine === 'S') fitText('You\'re watching the next game.', bx + 16, y0 + h / 2 + 5, touch ? 17 : 13, 200);
    }

    // eight cards for the vote. Click one to vote for it, again to take the vote back.
    function myVote() { return votes[me] || 0; }
    function vote(n) { send('PICK', '' + (myVote() === n ? 0 : n)); }
    function drawVotes(x0, y0, w, h, canVote, now) {
        var count = [0, 0, 0, 0, 0, 0, 0, 0, 0], most = 0, cast = 0;
        Object.keys(votes).forEach(function (id) { if (roster[id] && roster[id] !== 'S') { count[votes[id]]++; cast++; } });
        for (var n = 1; n <= 8; n++) most = Math.max(most, count[n]);
        g.fillStyle = '#cfcfcf';
        fitText(!canVote ? 'The players are voting for a world:' : myVote() ? 'Your vote is in. Click it again to take it back.'
            : touch ? 'Vote for a world: tap one.' : 'Vote for a world: click one, or press 1 to 8.', x0, y0 + 12, touch ? 17 : 13, w);
        var gap = 6, cw = (w - 7 * gap) / 8, cy = y0 + 20, ch = h - 20;
        for (n = 1; n <= 8; n++) {
            var cx = x0 + (n - 1) * (cw + gap), mineHere = myVote() === n, lead = most > 0 && count[n] === most;
            g.fillStyle = WORLDS[n - 1].sky; g.fillRect(cx, cy, cw, ch);
            g.fillStyle = 'rgba(0,0,0,0.66)'; g.fillRect(cx, cy, cw, ch);
            g.strokeStyle = mineHere ? '#ffd27a' : lead ? '#ff5a1f' : '#555'; g.lineWidth = mineHere ? 3 : lead ? 2 : 1.5;
            g.strokeRect(cx, cy, cw, ch);
            g.textAlign = 'center'; g.fillStyle = 'white';
            fitText((touch ? '' : n + '. ') + WORLDS[n - 1].name, cx + cw / 2, cy + ch / 2 - 2, touch ? 17 : 14, cw - 8, 'bold');
            g.fillStyle = count[n] ? (lead ? '#ffd27a' : '#cfcfcf') : '#8a8a8a';
            fitText(count[n] ? count[n] + (count[n] === 1 ? ' vote' : ' votes') : 'no votes', cx + cw / 2, cy + ch / 2 + (touch ? 17 : 15), touch ? 15 : 12, cw - 8);
            var rt = recordText(n, true);                  // the multiplayer record, and who holds it
            if (rt) { g.fillStyle = '#ffd27a'; fitText(rt, cx + cw / 2, cy + ch - 5, touch ? 12 : 10, cw - 6); }
            g.textAlign = 'left';
            if (canVote) (function (k) { hit(cx, cy, cw, ch, function () { vote(k); }); })(n);
        }
    }

    // back to the menu, from anywhere
    function drawMenuButton() {
        button('Menu', 700, CHAT_Y + 8, 92, touch ? 40 : 32, '#444', function () { send('MODE', 'MENU'); }, 'white');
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
            if (w[0] === me && was && w[1] === '0' && inGame()) { diedAt = Date.now(); deathCause = w[2] || 'LAVA'; }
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
            case 'PICK': return { t: 'Pick a world', c: '#ffd27a' };
            case 'WAIT': return roster[me] === 'S' ? { t: 'Spectating', c: '#4fc3f7' } : { t: roster[me] === 'R' ? 'Ready. Waiting for the others...' : myVote() ? 'Click Ready when you are' : 'Vote for a world, then Ready', c: '#ffd27a' };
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
        hits = [];
        if (mode === 'MENU') { drawMenu(now); drawChat(); return; }
        // top bar: the game on the left, you on the right
        g.fillStyle = '#111';
        g.fillRect(0, 0, 800, MAP_Y);
        if (worldN === 6) drawSpace(now);
        var mine = players[me];
        g.textAlign = 'left';
        g.fillStyle = '#ff5a1f';
        fitText('THE FLOOR IS LAVA', 14, touch ? 27 : 24, touch ? 24 : 18, 330, 'bold');
        var st = status();
        g.fillStyle = st.c;
        fitText(st.t, 14, touch ? 53 : 47, touch ? 24 : 16, 400, 'bold');
        g.textAlign = 'right';
        g.fillStyle = 'white';
        var wn = WORLDS[worldN - 1].name;
        var info = inGame() || lava.phase === 'OVER' ? wn + '   Round ' + lava.round + '   ' + lava.alive + '/' + lava.playing + ' alive' : wn + '   ' + Object.keys(players).length + ' online';
        fitText(info, 685, touch ? 27 : 24, touch ? 22 : 15, 300);
        g.fillStyle = '#9a9a9a';
        if (mine) fitText(mine.name + '  (' + mine.x + ', ' + mine.y + ')', 685, touch ? 53 : 47, touch ? 20 : 13, 300);
        g.textAlign = 'left';

        // map (in Chaos, sometimes mirrored, players and all)
        var mirrored = worldN === 8 && now < mirrorUntil;
        if (mirrored) { g.save(); g.translate(800, 0); g.scale(-1, 1); }
        if (map) {
            for (var y = 0; y < mapH; y++) {
                for (var x = 0; x < mapW; x++) {
                    var t = map.charAt(y * mapW + x), px = x * TILE, py = MAP_Y + y * TILE, key = x + ',' + y;
                    drawTile(t, x, y, px, py, now);
                    if (burning[key] || hotSet[key] && now - hotSince[key] < 1500) drawLava(px, py, x, y, now);   // fresh eruption lava is bright...
                    else if (hotSet[key]) drawRiver(px, py, x, y, now);                                            // ...then it crusts over
                    else if (stoneSet[key]) drawStone(px, py, x, y);
                    else if (bubbling[key]) drawBubbles(px, py, x, y, now);
                }
            }
            // the volcano's warning glow spills over its neighbours: draw volcanoes again on top
            rumbles = rumbles.filter(function (r) { return r.until > now; });
            rattles = rattles.filter(function (r) { return r.until > now; });
            rumbles.forEach(function (r) {
                drawTile('V', r.x, r.y, r.x * TILE, MAP_Y + r.y * TILE, now);
                // where its lava is about to land: a pulsing red square, and a shadow that grows as the lava falls
                var k = Math.min(1, (now - r.at) / Math.max(1, r.until - r.at));
                (r.targets || []).forEach(function (t) {
                    var tx = t[0] * TILE, ty = MAP_Y + t[1] * TILE;
                    g.fillStyle = 'rgba(255, 61, 0, ' + (0.18 + 0.22 * k + 0.1 * Math.sin(now / 70)) + ')'; g.fillRect(tx, ty, TILE, TILE);
                    g.strokeStyle = 'rgba(255, 210, 0, ' + (0.6 + 0.4 * Math.sin(now / 70)) + ')'; g.lineWidth = 2; g.strokeRect(tx + 1, ty + 1, TILE - 2, TILE - 2);
                    g.fillStyle = 'rgba(30, 0, 0, ' + (0.25 + 0.35 * k) + ')'; g.beginPath(); g.ellipse(tx + 16, ty + 18, 4 + 9 * k, 2 + 5 * k, 0, 0, Math.PI * 2); g.fill();
                });
            });
            drawSlams(now);
            drawLasers(now);
            drawNpcs(dt, now);
        }

        // players: the dead and the spectators are ghosts; you're drawn last, on top
        g.font = (touch ? 17 : 11) + 'px Dialog, Arial, sans-serif';
        g.textAlign = 'center';
        Object.keys(players).sort(function (a, b) { return (a === me) - (b === me); }).forEach(function (id) {
            var p = players[id];
            glide(p, dt, Math.max(4.4, 1000 / stepMs) * 1.1 + (worldN === 2 ? 3 : 0));
            var px = p.dx * TILE, py = MAP_Y + p.dy * TILE;
            g.globalAlpha = (inGame() || lava.phase === 'OVER') && !aliveMap[id] || roster[id] === 'S' ? 0.35 : 1;
            if (worldN === 7) drawGhost(id, px, py, now);
            else {
                if (worldN === 8) {                       // Chaos: a halo that never settles on a colour
                    g.fillStyle = 'hsla(' + ((now / 4 + p.dx * 40) % 360) + ', 100%, 60%, 0.45)';
                    g.beginPath(); g.arc(px + 16, py + 16, 17 + 3 * Math.sin(now / 120), 0, Math.PI * 2); g.fill();
                }
                if (alien.naturalWidth) g.drawImage(alien, px, py, TILE, TILE);
                else { g.fillStyle = '#4060ff'; g.fillRect(px + 6, py + 6, 20, 20); }
            }
            g.fillStyle = 'rgba(0,0,0,0.75)';
            g.fillText(p.name, px + TILE / 2 + 1, py - 2);
            g.fillStyle = id === me ? 'white' : '#ffe27a';
            g.fillText(p.name, px + TILE / 2, py - 3);
            g.globalAlpha = 1;
        });
        g.textAlign = 'left';
        if (map && worldN === 8) drawDrips(now);
        if (mirrored) g.restore();
        if (map) { drawSkies(now); drawMoonHud(now); drawWaterHud(now); drawChaosHud(now); }

        // you fell in
        if (diedAt && now - diedAt < 2200 && !(over && lava.phase === 'OVER')) {
            var a = 1 - (now - diedAt) / 2200;
            g.fillStyle = 'rgba(255, 40, 0, ' + (0.35 * a) + ')';
            g.fillRect(0, MAP_Y, 800, CHAT_Y - MAP_Y);
            g.textAlign = 'center';
            g.fillStyle = 'rgba(255, 255, 255, ' + a + ')';
            fitText(CAUSES[deathCause] || 'YOU FELL IN THE LAVA', 400, 300, touch ? 58 : 44, 760, 'bold');
            g.textAlign = 'left';
        }

        if (over && lava.phase === 'OVER') drawOver(dt, now);
        if (lava.phase === 'PICK') drawPicker(now);
        if (mode === 'MULTI' && (lava.phase === 'WAIT' || lava.phase === 'LOBBY' || lava.phase === 'IDLE')) drawLobby(now);
        drawChat();
        drawMenuButton();
    }

    // Pac-Man: a player is a ghost in their own colour; when Pac-Man has eaten a power pellet, a frightened blue ghost,
    // flashing white near the end
    function drawGhost(id, px, py, now) {
        var scared = now < scaredUntil, ending = scared && scaredUntil - now < 2000 && Math.floor(now / 200) % 2;
        var body = scared ? (ending ? '#ffffff' : '#2121ff') : GHOST_COLORS[(parseInt(id, 10) || 0) % GHOST_COLORS.length];
        var cx = px + 16, top = py + 4, wave = Math.floor(now / 150) % 2;
        g.fillStyle = body;
        g.beginPath();
        g.arc(cx, top + 11, 11, Math.PI, 0);
        g.lineTo(cx + 11, py + 28);
        for (var i = 0; i < 4; i++) g.lineTo(cx + 11 - (i * 2 + 1) * 2.75, py + (i % 2 === wave ? 24 : 28)), g.lineTo(cx + 11 - (i + 1) * 5.5, py + 28);
        g.closePath(); g.fill();
        if (scared) {                                     // a wobbly mouth and two little eyes
            g.fillStyle = ending ? '#ff0000' : '#ffb8ae';
            g.fillRect(cx - 5, top + 8, 3, 3); g.fillRect(cx + 2, top + 8, 3, 3);
            g.strokeStyle = g.fillStyle; g.lineWidth = 1.5; g.beginPath();
            for (var k = 0; k <= 6; k++) g[k ? 'lineTo' : 'moveTo'](cx - 7 + k * 2.33, top + 16 + (k % 2 ? -2 : 0));
            g.stroke();
        } else {
            var d = players[id] && players[id].face || 'S', v = { N: [0, -2], S: [0, 2], E: [2, 0], W: [-2, 0] }[d] || [0, 0];
            g.fillStyle = '#fff'; g.beginPath(); g.ellipse(cx - 4, top + 10, 3.5, 4.5, 0, 0, Math.PI * 2); g.ellipse(cx + 4, top + 10, 3.5, 4.5, 0, 0, Math.PI * 2); g.fill();
            g.fillStyle = '#2121de'; g.beginPath(); g.arc(cx - 4 + v[0], top + 10 + v[1], 2, 0, Math.PI * 2); g.arc(cx + 4 + v[0], top + 10 + v[1], 2, 0, Math.PI * 2); g.fill();
        }
    }

    // Chaos: lava raining down. A shadow grows where it'll land, and the drop falls into it.
    function drawDrips(now) {
        drips = drips.filter(function (d) { return d.until > now - 300; });
        drips.forEach(function (d) {
            var k = Math.min(1, (now - d.at) / Math.max(1, d.until - d.at)), cx = d.x * TILE + 16, cy = MAP_Y + d.y * TILE + 16;
            g.fillStyle = 'rgba(0, 0, 0, ' + (0.2 + 0.4 * k) + ')'; g.beginPath(); g.ellipse(cx, cy + 6, 4 + 10 * k, 2 + 5 * k, 0, 0, Math.PI * 2); g.fill();
            g.strokeStyle = 'rgba(255, 80, 0, ' + (0.5 + 0.5 * Math.sin(now / 50)) + ')'; g.lineWidth = 2; g.strokeRect(cx - 15, cy - 15, 30, 30);
            if (k < 1) { g.fillStyle = '#ff6d00'; g.beginPath(); g.arc(cx, cy - (1 - k) * 90, 6, 0, Math.PI * 2); g.fill(); g.fillStyle = '#ffd600'; g.beginPath(); g.arc(cx - 2, cy - (1 - k) * 90 - 2, 2.5, 0, Math.PI * 2); g.fill(); }
        });
    }

    // Chaos: the whole screen breathes, and when your controls flip you're told, loudly
    function drawChaosHud(now) {
        if (worldN !== 8 || !map) return;
        var pulse = 0.08 + 0.06 * Math.sin(now / 350);
        var grad = g.createRadialGradient(400, MAP_Y + 224 + 60 * Math.sin(now / 700), 30, 400, MAP_Y + 224, 520);
        grad.addColorStop(0, 'hsla(' + (now / 7 % 360) + ', 100%, 60%, 0)');
        grad.addColorStop(1, 'hsla(' + ((now / 7 + 150) % 360) + ', 100%, 50%, ' + pulse + ')');
        g.fillStyle = grad; g.fillRect(0, MAP_Y, 800, CHAT_Y - MAP_Y);
        if (now < waveUntil) {                            // a wave of reality: arrows the way it's pushing
            var v = { N: [0, -1], S: [0, 1], E: [1, 0], W: [-1, 0] }[waveDir] || [1, 0], t = (now / 6) % 80;
            g.strokeStyle = 'hsla(' + (now / 3 % 360) + ', 100%, 70%, 0.7)'; g.lineWidth = 4;
            for (var i = 0; i < 6; i++) for (var j = 0; j < 4; j++) {
                var ax = 60 + i * 140 + v[0] * t, ay = MAP_Y + 50 + j * 110 + v[1] * t;
                g.beginPath(); g.moveTo(ax - v[0] * 18 - v[1] * 12, ay - v[1] * 18 - v[0] * 12); g.lineTo(ax, ay); g.lineTo(ax - v[0] * 18 + v[1] * 12, ay - v[1] * 18 + v[0] * 12); g.stroke();
            }
        }
        if (slowed[me] > now) {                           // time drags for you: the screen goes syrupy
            g.fillStyle = 'rgba(120, 80, 255, ' + (0.12 + 0.06 * Math.sin(now / 300)) + ')'; g.fillRect(0, MAP_Y, 800, CHAT_Y - MAP_Y);
            g.textAlign = 'center'; g.fillStyle = 'rgba(0,0,0,0.55)'; g.fillRect(250, CHAT_Y - 52, 300, 34);
            g.fillStyle = '#d1c4ff'; fitText('T I M E   D R A G S', 400, CHAT_Y - 28, touch ? 24 : 20, 290, 'bold'); g.textAlign = 'left';
        }
        if (now < invertUntil) {
            g.textAlign = 'center';
            var s = 1 + 0.08 * Math.sin(now / 60);
            g.save(); g.translate(400, MAP_Y + 40); g.scale(-s, s);         // the words are back to front too
            g.fillStyle = 'rgba(0,0,0,0.55)'; g.fillRect(-250, -26, 500, 40);
            g.fillStyle = 'hsl(' + (now / 2 % 360) + ', 100%, 65%)';
            fitText('CONTROLS REVERSED', 0, 6, touch ? 30 : 26, 480, 'bold');
            g.restore(); g.textAlign = 'left';
        }
    }

    function drawChat() {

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
            var bc = worldN === 2 ? '38, 50, 56' : '255, 255, 255';      // white bubbles vanish on snow
            g.fillStyle = 'rgba(' + bc + ', ' + (0.25 * a) + ')';
            g.strokeStyle = 'rgba(' + bc + ', ' + a + ')';
            g.lineWidth = 1.5;
            g.beginPath();
            g.arc(bx, by, r, 0, Math.PI * 2);
            g.fill();
            g.stroke();
            if (phase < 0.85) {
                g.fillStyle = 'rgba(' + bc + ', ' + a + ')';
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

    // two boxes, labelled; the one you're typing in is lit up
    function drawLogin() {
        g.fillStyle = 'white';
        g.font = 'bold 30px Arial, sans-serif';
        g.fillText('Log in', BOX_X, 84);
        g.font = (touch ? 17 : 14) + 'px Dialog, Arial, sans-serif';
        g.fillStyle = '#8a8a8a';
        fitText('A name nobody has used becomes a new account.', BOX_X, 108, touch ? 17 : 14, 520);
        if (screen === 4) {
            g.fillStyle = '#ff5252';
            fitText(rejectReason === 'Invalid password.' ? 'Wrong password for that username. Try again.' : rejectReason, BOX_X, 132, touch ? 17 : 14, 520);
        }
        loginBox('Username', buildText[0], USER_Y, textField === 0);
        loginBox('Password', '*'.repeat(buildText[1].length), PASS_Y, textField === 1);
        g.fillStyle = '#8a8a8a';
        g.textAlign = 'center';
        fitText(touch ? 'Tap a box to type in it.' : 'Click a box to type in it. Enter goes to the next one, then logs you in.', 400, 400, touch ? 17 : 13, 700);
        g.textAlign = 'left';
    }

    function loginBox(label, text, y, active) {
        g.font = 'bold ' + (touch ? 16 : 13) + 'px Dialog, Arial, sans-serif';
        g.fillStyle = active ? '#ffd27a' : '#8a8a8a';
        g.fillText(label, BOX_X, y - 8);
        g.fillStyle = active ? '#262217' : '#1a1a1a';
        g.fillRect(BOX_X, y, BOX_W, BOX_H);
        g.strokeStyle = active ? '#ffd27a' : '#555';
        g.lineWidth = active ? 3 : 1.5;
        g.strokeRect(BOX_X, y, BOX_W, BOX_H);
        g.fillStyle = 'white';
        g.font = '22px Dialog, Arial, sans-serif';
        var caret = active && Math.floor(Date.now() / 500) % 2 === 0 ? '|' : '';
        g.fillText(text + caret, BOX_X + 12, y + 30);
    }

    var last = performance.now();
    function render(now) {
        var dt = Math.min(0.1, (now - last) / 1000);
        last = now;
        g.fillStyle = 'black';
        g.fillRect(0, 0, 800, 600);
        if (screen === 'game') {
            renderGame(dt);
            if (held && Date.now() - lastStep >= stepMs + 15) step(held);
        } else {
            g.font = 'italic 24px Georgia, "Times New Roman", serif';
            if (screen === 1 || screen === 4) drawLogin(); else if (screen === 3) {
                g.fillStyle = 'cyan';
                g.fillText('LOADING! Please wait...', 100, 250);
                if (Date.now() - loadingSince > 10000) {
                    // no answer in 10 seconds: never leave someone on this screen. Start a fresh connection.
                    queuedLogin = null;
                    rejectReason = "The server didn't answer. Try again.";
                    mainMenu();
                    if (ws) ws.close();
                }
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
            if (buildText[0].length > 0 && buildText[1].length > 0) login('LOGIN', buildText[0] + ';;' + buildText[1]);
        } else if (id === LOGIN_CANCEL) { rejectReason = ''; mainMenu(); }
        else if (id === GUEST) {
            login('GUEST', '');
        }
        else if (id === LOGOUT) {
            // the server has no "log out" packet: disconnect, and a new connection shows the login screen again
            // The old connection is finished from here on: forget its id so nothing else is sent on it, and close it
            // ourselves so the new one starts right away instead of after the server gets round to closing it.
            rejectReason = '';
            send('DCONNECT', '' + serverID);
            serverID = -1; queuedLogin = null; loggingOut = true;
            var old = ws;
            setTimeout(function () { if (ws === old && old) old.close(); }, 300);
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
        if (screen === 'game') {
            for (var k = hits.length - 1; k >= 0; k--) {
                var hb = hits[k];
                if (x >= hb.x && x <= hb.x + hb.w && y >= hb.y && y <= hb.y + hb.h) { hb.act(); return; }
            }
        }
        if (screen === 'game' && lava.phase === 'PICK') {
            for (i = 0; i < pickCards.length; i++) {
                var c = pickCards[i];
                if (x >= c.x && x <= c.x + c.w && y >= c.y && y <= c.y + c.h) { send('PICK', '' + c.n); return; }
            }
        }
        var inBox = x >= BOX_X && x <= BOX_X + BOX_W;
        if (listeningForText && inBox && y >= USER_Y - 24 && y <= USER_Y + BOX_H) typeInto(0);          // click a box to type in it
        else if (listeningForText && inBox && y >= PASS_Y - 24 && y <= PASS_Y + BOX_H) typeInto(1);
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
        myFacing = dir;          // the server aims your blaster the way you last walked
        send('MOVE', dir);
    }

    // SPACE, or the FIRE button: fire your blaster, or, caught in a UFO's beam, one press toward breaking free
    function action(repeat) {
        if (screen !== 'game' || typing) return;
        if (beams[me]) { if (!repeat) send('MASH', ''); }
        else if (myAmmo > 0 && aliveMap[me]) send('FIRE', '');
    }

    // the FIRE button only shows on the moon, when you have something to press it for
    var fireState = '';
    function fireButtons() {
        var st = beams[me] ? 'escape' : myAmmo > 0 && worldN === 6 ? 'fire' : '';
        if (st === fireState) return;
        fireState = st;
        document.body.classList.toggle('can-fire', st !== '');
        document.body.classList.toggle('escaping', st === 'escape');
        var b = document.getElementById('fireBtn');
        if (b) b.textContent = st === 'escape' ? 'ESCAPE!' : 'FIRE';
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
            if (key === ' ') { action(e.repeat); e.preventDefault(); return; }
            if (key === 'Escape' && mode !== 'MENU') { send('MODE', 'MENU'); e.preventDefault(); return; }
            if (lava.phase === 'PICK' && /^[1-8]$/.test(key)) { send('PICK', key); e.preventDefault(); return; }
            if (mode === 'MULTI' && (lava.phase === 'WAIT' || lava.phase === 'LOBBY') && roster[me] && roster[me] !== 'S' && /^[1-8]$/.test(key)) { vote(parseInt(key, 10)); e.preventDefault(); return; }
            var dir = DIRS[key.toLowerCase()];
            if (dir) {
                e.preventDefault();
                if (held !== dir) { held = dir; if (Date.now() - lastStep >= stepMs) step(dir); }
            }
            return;
        }
        if (!listeningForText) return;
        if (key === 'Enter' && textField === 1 && buildText[0] && buildText[1]) { click(LOGIN_ENTER); e.preventDefault(); }   // Enter from the password logs in
        else if (key === 'Enter' || key === 'Tab') { textField = 1 - textField; e.preventDefault(); }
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
        if (dir && Date.now() - lastStep >= stepMs) step(dir);
    }
    dpad.addEventListener('touchstart', function (e) { e.preventDefault(); var t = e.touches[0]; padSet(padDir(t.clientX, t.clientY)); }, { passive: false });
    dpad.addEventListener('touchmove', function (e) { e.preventDefault(); var t = e.touches[0]; padSet(padDir(t.clientX, t.clientY)); }, { passive: false });
    dpad.addEventListener('touchend', function (e) { e.preventDefault(); padSet(e.touches.length ? padDir(e.touches[0].clientX, e.touches[0].clientY) : null); }, { passive: false });
    dpad.addEventListener('touchcancel', function () { padSet(null); });
    dpad.addEventListener('mousedown', function (e) { padSet(padDir(e.clientX, e.clientY)); });     // a mouse on a touch laptop
    window.addEventListener('mouseup', function () { if (dpad.querySelector('.on')) padSet(null); });
    dpad.addEventListener('contextmenu', function (e) { e.preventDefault(); });

    // every tap counts (touchstart, not click: a click waits for the finger to lift, and drops fast double taps)
    var fireBtn = document.getElementById('fireBtn');
    fireBtn.addEventListener('touchstart', function (e) { e.preventDefault(); action(false); }, { passive: false });
    fireBtn.addEventListener('mousedown', function (e) { e.preventDefault(); action(false); });
    fireBtn.addEventListener('contextmenu', function (e) { e.preventDefault(); });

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
