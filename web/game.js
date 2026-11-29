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
    var logEl = document.getElementById('log'), mobileInput = document.getElementById('mobileInput');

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
    function enterLoginCredentials(rejected) { screen = rejected ? 4 : 1; listeningForText = true; show(LOGIN_ENTER, LOGIN_CANCEL); canvas.focus(); }
    function loading() { screen = 3; listeningForText = false; buildText = ['', '']; textField = 0; show(); }
    function gameState() { screen = 'game'; show(LOGOUT); document.body.classList.add('in-game'); canvas.focus(); }
    function leaveWorld() {
        map = null; players = {}; me = -1; chatLog = []; typing = false; chatText = ''; held = null;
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

    function renderGame(dt) {
        // top bar
        g.fillStyle = '#111';
        g.fillRect(0, 0, 800, MAP_Y);
        g.font = '14px Dialog, Arial, sans-serif';
        var mine = players[me];
        var count = Object.keys(players).length;
        g.fillStyle = 'white';
        g.fillText((mine ? mine.name : '') + '    x ' + (mine ? mine.x : '-') + '   y ' + (mine ? mine.y : '-'), 14, 26);
        g.fillStyle = '#9a9a9a';
        g.fillText(count + ' player' + (count === 1 ? '' : 's') + ' in the world', 14, 46);

        // map
        if (map) {
            for (var y = 0; y < mapH; y++) {
                for (var x = 0; x < mapW; x++) {
                    var t = map.charAt(y * mapW + x), px = x * TILE, py = MAP_Y + y * TILE;
                    g.fillStyle = COLORS[t] || '#000';
                    g.fillRect(px, py, TILE, TILE);
                    if (t === '#') { g.fillStyle = '#747474'; g.fillRect(px + 3, py + 3, TILE - 10, TILE - 12); }
                    else if (t === '~') { g.fillStyle = '#3f6fd6'; g.fillRect(px + 6, py + 10, 12, 2); g.fillRect(px + 16, py + 21, 10, 2); }
                    else if (t === '.' && (x * 7 + y * 13) % 5 === 0) { g.fillStyle = '#3d9140'; g.fillRect(px + 12, py + 14, 3, 6); }
                }
            }
        }

        // players, yourself last so you're drawn on top
        g.font = '11px Dialog, Arial, sans-serif';
        g.textAlign = 'center';
        Object.keys(players).sort(function (a, b) { return (a === me) - (b === me); }).forEach(function (id) {
            var p = players[id];
            approach(p, dt);
            var px = p.dx * TILE, py = MAP_Y + p.dy * TILE;
            if (alien.naturalWidth) g.drawImage(alien, px, py, TILE, TILE);
            else { g.fillStyle = '#4060ff'; g.fillRect(px + 6, py + 6, 20, 20); }
            g.fillStyle = 'rgba(0,0,0,0.75)';
            g.fillText(p.name, px + TILE / 2 + 1, py - 2);
            g.fillStyle = id === me ? 'white' : '#ffe27a';
            g.fillText(p.name, px + TILE / 2, py - 3);
        });
        g.textAlign = 'left';

        // chat
        g.fillStyle = '#0b0b0b';
        g.fillRect(0, CHAT_Y, 800, 600 - CHAT_Y);
        g.font = '13px Dialog, Arial, sans-serif';
        var lines = chatLog.slice(-4);
        for (var i = 0; i < lines.length; i++) {
            var l = lines[i], label = l.name ? l.name + ': ' : '';
            g.fillStyle = l.name ? '#7fd1ff' : '#8a8a8a';
            g.fillText(label, 10, CHAT_Y + 18 + i * 17);
            g.fillStyle = l.name ? 'white' : '#8a8a8a';
            g.fillText(l.text, 10 + g.measureText(label).width, CHAT_Y + 18 + i * 17);
        }
        var caret = typing && Math.floor(Date.now() / 500) % 2 ? '|' : '';
        g.fillStyle = typing ? 'white' : '#666';
        g.fillText(typing ? '> ' + chatText + caret : 'Press Enter to chat', 10, 592);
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

    canvas.addEventListener('mousedown', function (e) {
        var r = canvas.getBoundingClientRect();
        var x = (e.clientX - r.left) * 800 / r.width, y = (e.clientY - r.top) * 600 / r.height;
        for (var i = 0; i < buttons.length; i++) {
            var b = buttons[i];
            if (b.visible && x >= b.x && x <= b.x + 100 && y >= b.y && y <= b.y + 60) { click(i); break; }
        }
        if ((listeningForText || (screen === 'game' && y > CHAT_Y)) && window.matchMedia('(pointer: coarse)').matches) mobileInput.focus();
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
        if (e.ctrlKey || e.metaKey || document.activeElement === mobileInput) return;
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
            if (key === 'Enter') { typing = true; held = null; e.preventDefault(); return; }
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

    // phones: login fields get their letters through a real text box; chat is sent whole on Enter
    mobileInput.addEventListener('input', function () {
        if (screen === 'game') return;
        for (var i = 0; i < mobileInput.value.length; i++) typed(mobileInput.value[i]);
        mobileInput.value = '';
    });
    mobileInput.addEventListener('keydown', function (e) {
        if (screen !== 'game' || e.key !== 'Enter') return;
        chatText = mobileInput.value.slice(0, 80).replace(/[\[\]%]/g, '');
        mobileInput.value = '';
        sendChat();
        e.preventDefault();
    });

    Array.prototype.forEach.call(document.querySelectorAll('[data-dir]'), function (b) {
        var dir = b.getAttribute('data-dir');
        ['touchstart', 'mousedown'].forEach(function (ev) { b.addEventListener(ev, function (e) { e.preventDefault(); held = dir; step(dir); }); });
        ['touchend', 'touchcancel', 'mouseup', 'mouseleave'].forEach(function (ev) { b.addEventListener(ev, function (e) { e.preventDefault(); if (held === dir) held = null; }); });
    });

    window.addEventListener('beforeunload', function () { wantReconnect = false; send('DCONNECT', '' + serverID); });

    mainMenu();
    connect();
    requestAnimationFrame(render);
})();
