/*
    Browser port of the 2018 Java game client (src/client in this repository).

    The Swing client opens a TCP socket to the game server. A browser can't,
    so this page opens a WebSocket to a bridge that relays the bytes to the
    same server. Everything above the socket is the original protocol:

        [%[ <data length, 4 digits> <type length> <TYPE> <data> ]%]

    where <data> starts with the id the server assigned this client. Screens,
    button positions and text are taken from the Java client: Login.java,
    Game.java and ButtonHandler.java.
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

    // Login.java states: 0 main menu, 1 enter credentials, 3 loading, 4 invalid login. 'game' is Game.java.
    var screen = 0;
    var buildText = ['', ''], textField = 0, listeningForText = false;
    var rejectReason = '';
    var serverID = -1, ws = null, pending = '', connected = false, wantReconnect = true;
    var notices = [];
    var decoder = new TextDecoder();

    function show() { for (var i = 0; i < buttons.length; i++) buttons[i].visible = false; for (i = 0; i < arguments.length; i++) buttons[arguments[i]].visible = true; }

    function mainMenu() { screen = 0; listeningForText = false; buildText[1] = ''; show(LOGIN); }
    function enterLoginCredentials(rejected) { screen = rejected ? 4 : 1; listeningForText = true; show(LOGIN_ENTER, LOGIN_CANCEL); canvas.focus(); }
    function loading() { screen = 3; listeningForText = false; buildText = ['', '']; textField = 0; show(); }
    function gameState() { screen = 'game'; notices = []; show(LOGOUT); }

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
            if (pending.length > 4096) pending = '';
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
        log('in', '< ' + text);
        var words = text.split(' ');           // [%[, length, typeLength, TYPE, id, ...
        var type = words[3];
        var data = text.substring(('[%[ ' + words[1] + ' ' + words[2] + ' ' + type + ' ').length, text.length - 4);
        var body = data.substring(data.indexOf(' ') + 1);
        if (type === 'CONNECT') {
            serverID = parseInt(body.split(' ')[1], 10);
        } else if (type === 'POLL') {           // "<poll id> ALIVE" -> answer "<poll id> HELLO"
            var w = body.split(' ');
            send('POLL', w[0] + ' ' + (w[1] === 'ALIVE' ? 'HELLO' : 'REJECT'));
        } else if (type === 'WELCOME') {
            gameState();
        } else if (type === 'REJECT') {
            rejectReason = body;
            enterLoginCredentials(true);
        } else if (type === 'TEXT') {
            if (body === 'REJECT') { rejectReason = 'Server is full. Connection refused.'; return; }
            notices.push(body);
            if (notices.length > 12) notices.shift();
        } else if (type === 'DCONNECT') {
            if (ws) ws.close();
        }
    }

    // ---- rendering (GameClient.render -> state.render) ----
    function render() {
        g.fillStyle = 'black';
        g.fillRect(0, 0, 800, 600);
        if (screen === 'game') {
            g.strokeStyle = '#404040';
            g.strokeRect(0.5, 0.5, 799, 599);
            g.fillStyle = 'white';
            g.font = '12px Dialog, Arial, sans-serif';
            g.fillText('render gameplay here', 150, 250);
            for (var i = 0; i < notices.length; i++)
                g.fillText(notices[i], 150, 290 + i * 18);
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
        if (listeningForText && window.matchMedia('(pointer: coarse)').matches) mobileInput.focus();
    });

    function typed(ch) {
        if (!listeningForText) return;
        var max = textField === 0 ? 12 : 40;
        if (buildText[textField].length < max && (textField === 1 ? ch !== ';' : /[A-Za-z0-9_]/.test(ch)))
            buildText[textField] += ch;
    }

    window.addEventListener('keydown', function (e) {
        if (!listeningForText || e.ctrlKey || e.metaKey) return;
        if (e.key === 'Enter' || e.key === 'Tab') { textField = 1 - textField; e.preventDefault(); }
        else if (e.key === 'Backspace') { buildText[textField] = buildText[textField].slice(0, -1); e.preventDefault(); }
        else if (e.key.length === 1 && document.activeElement !== mobileInput) { typed(e.key); if (e.key === ' ') e.preventDefault(); }
    });

    mobileInput.addEventListener('input', function () {       // phones: keys arrive through a real text box
        for (var i = 0; i < mobileInput.value.length; i++) typed(mobileInput.value[i]);
        mobileInput.value = '';
    });

    window.addEventListener('beforeunload', function () { wantReconnect = false; send('DCONNECT', '' + serverID); });

    mainMenu();
    connect();
    requestAnimationFrame(render);
})();
