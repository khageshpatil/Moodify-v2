import { test } from 'node:test';
import assert from 'node:assert/strict';
import { cleanPresence, createHub } from '../src/hub.mjs';

/** A little network of hubs talking to each other in memory. */
function network(friendsOf) {
  const hubs = new Map();
  const sockets = new Map(); // code -> [{send, state, inbox}]
  let clock = 1_000_000;
  const hubOf = (code) => {
    if (!hubs.has(code)) {
      sockets.set(code, []);
      hubs.set(code, createHub({
        code,
        sockets: () => sockets.get(code),
        friendCodes: async () => friendsOf[code] ?? [],
        sendToHub: async (to, event) => hubOf(to).onEvent(event),
        askHub: async (to, from) => hubOf(to).presenceFor(from),
        now: () => clock,
      }));
    }
    return hubs.get(code);
  };
  const connect = async (code) => {
    const socket = { inbox: [], state: {}, send(data) { this.inbox.push(JSON.parse(data)); } };
    hubOf(code);
    sockets.get(code).push(socket);
    await hubOf(code).onConnect(socket);
    return socket;
  };
  const disconnect = async (code, socket) => {
    sockets.set(code, sockets.get(code).filter((s) => s !== socket));
    await hubOf(code).onClose(socket);
  };
  return { hubOf, connect, disconnect, tick: (ms) => { clock += ms; } };
}

const song = { trackId: 'JGwWNGJdvx8', title: 'Shape of You', artist: 'Ed Sheeran', artworkUrl: 'https://i.ytimg.com/x.jpg', durationMs: 263000, positionMs: 1000, playing: true };
const update = (body) => JSON.stringify({ v: 1, type: 'presence.update', body });
const of = (socket, type) => socket.inbox.filter((m) => m.type === type);

test('friends see what you play, live; strangers do not', async () => {
  const net = network({ A: ['B'], B: ['A'], C: [] });
  const b = await net.connect('B');
  const c = await net.connect('C');
  const a = await net.connect('A');
  await net.hubOf('A').onMessage(a, update(song));

  const seen = of(b, 'presence.friend').at(-1).body;
  assert.equal(seen.code, 'A');
  assert.equal(seen.presence.title, 'Shape of You');
  assert.equal(of(c, 'presence.friend').length, 0);
});

test('hello lists what online friends are playing right now', async () => {
  const net = network({ A: ['B'], B: ['A'] });
  const a = await net.connect('A');
  await net.hubOf('A').onMessage(a, update(song));
  const b = await net.connect('B');
  const hello = of(b, 'hello')[0].body;
  assert.equal(hello.friends[0].code, 'A');
  assert.equal(hello.friends[0].presence.trackId, 'JGwWNGJdvx8');
});

test('position ticks are rate-limited but song changes go out at once', async () => {
  const net = network({ A: ['B'], B: ['A'] });
  const b = await net.connect('B');
  const a = await net.connect('A');
  const before = of(b, 'presence.friend').length;
  await net.hubOf('A').onMessage(a, update(song));
  await net.hubOf('A').onMessage(a, update({ ...song, positionMs: 2000 }));
  await net.hubOf('A').onMessage(a, update({ ...song, positionMs: 3000 }));
  assert.equal(of(b, 'presence.friend').length, before + 1, 'same song within a second: one update');
  await net.hubOf('A').onMessage(a, update({ ...song, playing: false }));
  assert.equal(of(b, 'presence.friend').length, before + 2, 'pause goes out immediately');
  net.tick(1500);
  await net.hubOf('A').onMessage(a, update({ ...song, playing: false, positionMs: 9000 }));
  assert.equal(of(b, 'presence.friend').length, before + 3);
});

test('presence says when its position was reported; a seek goes out at once', async () => {
  const net = network({ A: ['B'], B: ['A'] });
  const b = await net.connect('B');
  const a = await net.connect('A');
  await net.hubOf('A').onMessage(a, update(song));
  const first = of(b, 'presence.friend').at(-1).body.presence;
  assert.equal(typeof first.at, 'number', 'server time of the report');
  assert.equal(first.positionMs, 1000);
  const count = of(b, 'presence.friend').length;
  net.tick(300);
  await net.hubOf('A').onMessage(a, update({ ...song, positionMs: 120000 }));
  assert.equal(of(b, 'presence.friend').length, count, 'a plain tick within a second is held back');
  await net.hubOf('A').onMessage(a, update({ ...song, positionMs: 120000, seek: true }));
  const jumped = of(b, 'presence.friend').at(-1).body.presence;
  assert.equal(jumped.positionMs, 120000, 'the seek reached the follower');
  assert.ok(jumped.at > first.at);
  await net.hubOf('A').onMessage(a, update({ ...song, positionMs: 130000, seek: true }));
  assert.equal(of(b, 'presence.friend').at(-1).body.presence.positionMs, 120000, 'seeks are capped at 4 a second');
});

test('turning sharing off makes you look offline', async () => {
  const net = network({ A: ['B'], B: ['A'] });
  const b = await net.connect('B');
  const a = await net.connect('A');
  await net.hubOf('A').onMessage(a, update(song));
  await net.hubOf('A').onMessage(a, JSON.stringify({ type: 'settings.update', body: { sharing: false } }));
  const last = of(b, 'presence.friend').at(-1).body;
  assert.equal(last.online, false);
  assert.equal(last.presence, null);
  assert.equal(await net.hubOf('A').presenceFor('C'), null, 'non-friends never get presence');
});

test('going offline leaves "last played", paused', async () => {
  const net = network({ A: ['B'], B: ['A'] });
  const b = await net.connect('B');
  const a = await net.connect('A');
  await net.hubOf('A').onMessage(a, update(song));
  await net.disconnect('A', a);
  const last = of(b, 'presence.friend').at(-1).body;
  assert.equal(last.online, false);
  assert.equal(last.presence.trackId, song.trackId);
  assert.equal(last.presence.playing, false);
  assert.ok(last.lastSeenAt);
});

test('events reach every device; ping is answered; junk is reported', async () => {
  const net = network({ A: [] });
  const phone = await net.connect('A');
  const laptop = await net.connect('A');
  await net.hubOf('A').onEvent({ type: 'msg.new', body: { from: 'B', id: 4 } });
  assert.equal(of(phone, 'msg.new').length, 1);
  assert.equal(of(laptop, 'msg.new').length, 1);
  await net.hubOf('A').onMessage(phone, JSON.stringify({ type: 'ping', body: { t: 7 } }));
  assert.equal(of(phone, 'pong')[0].body.t, 7);
  await net.hubOf('A').onMessage(phone, 'not json');
  assert.equal(of(phone, 'error')[0].body.code, 'bad_json');
});

test('presence is sanitised before friends see it', () => {
  assert.equal(cleanPresence({ trackId: '../../etc' }), null);
  const clean = cleanPresence({ ...song, artworkUrl: 'javascript:alert(1)', extra: 'nope', positionMs: -5 });
  assert.equal(clean.artworkUrl, '');
  assert.equal(clean.positionMs, 0);
  assert.equal('extra' in clean, false);
});

test('position ticks go only to friends who are online; song changes reach everyone', async () => {
  let clock = 1_000_000;
  const delivered = [];
  const socket = { inbox: [], state: {}, send(d) { this.inbox.push(JSON.parse(d)); } };
  const online = { 'MOOD-BBBB-BBBB': 1, 'MOOD-CCCC-CCCC': 0 };
  const hub = createHub({
    code: 'MOOD-AAAA-AAAA', sockets: () => [socket], now: () => clock,
    friendCodes: async () => Object.keys(online),
    sendToHub: async (friend, event) => { delivered.push([friend, event.body.presence?.positionMs]); return online[friend]; },
    askHub: async (friend) => ({ online: online[friend] > 0, presence: null }),
  });
  await hub.onConnect(socket);
  const update = (positionMs, trackId = 'JGwWNGJdvx8') => hub.onMessage(socket, JSON.stringify({ v: 1, type: 'presence.update', body: { trackId, title: 'T', artist: 'A', durationMs: 200_000, positionMs, playing: true } }));
  delivered.length = 0;
  await update(1000); // a new song: everyone
  assert.deepEqual(delivered.map(([f]) => f).sort(), ['MOOD-BBBB-BBBB', 'MOOD-CCCC-CCCC']);
  delivered.length = 0;
  clock += 15_000;
  await update(16_000); // a tick: only the online friend
  assert.deepEqual(delivered.map(([f]) => f), ['MOOD-BBBB-BBBB']);
  // C comes online (their hub tells us), and gets the next tick too.
  await hub.onEvent({ type: 'presence.friend', body: { code: 'MOOD-CCCC-CCCC', online: true } });
  delivered.length = 0;
  clock += 15_000;
  await update(31_000);
  assert.deepEqual(delivered.map(([f]) => f).sort(), ['MOOD-BBBB-BBBB', 'MOOD-CCCC-CCCC']);
});

const settings = (body) => JSON.stringify({ v: 1, type: 'settings.update', body });

test('only the friend you listen along to is told so', async () => {
  const net = network({ A: ['B', 'C'], B: ['A'], C: ['A'] });
  const b = await net.connect('B');
  const c = await net.connect('C');
  const a = await net.connect('A');
  await net.hubOf('A').onMessage(a, update({ ...song, alongWith: 'B' }));
  assert.equal(of(b, 'presence.friend').at(-1).body.listeningAlong, true);
  assert.equal(of(c, 'presence.friend').at(-1).body.listeningAlong, undefined);
  assert.equal(of(c, 'presence.friend').at(-1).body.presence.title, 'Shape of You');
  // Stopping clears it.
  net.tick(5000);
  await net.hubOf('A').onMessage(a, update({ ...song, positionMs: 6000 }));
  assert.equal(of(b, 'presence.friend').at(-1).body.listeningAlong, undefined);
});

test('presence says whether friends may listen along', async () => {
  const net = network({ A: ['B'], B: ['A'] });
  const b = await net.connect('B');
  const a = await net.connect('A');
  await net.hubOf('A').onMessage(a, update(song));
  assert.equal(of(b, 'presence.friend').at(-1).body.presence.allowAlong, true);
  await net.hubOf('A').onMessage(a, update({ ...song, title: 'Other', allowAlong: false }));
  assert.equal(of(b, 'presence.friend').at(-1).body.presence.allowAlong, false);
});

test('a friend you hide from sees you offline; others still see you', async () => {
  const net = network({ A: ['B', 'C'], B: ['A'], C: ['A'] });
  const b = await net.connect('B');
  const c = await net.connect('C');
  const a = await net.connect('A');
  await net.hubOf('A').onMessage(a, settings({ hiddenFrom: ['C', 'not a code'] }));
  await net.hubOf('A').onMessage(a, update(song));
  assert.equal(of(b, 'presence.friend').at(-1).body.online, true);
  assert.deepEqual(of(c, 'presence.friend').at(-1).body, { code: 'A', online: false, presence: null, lastSeenAt: null });
  assert.equal((await net.hubOf('A').presenceFor('C')).online, false);
  // After going offline, the hidden friend still doesn't get "last played".
  await net.disconnect('A', a);
  assert.equal((await net.hubOf('A').presenceFor('C')).presence, null);
  assert.equal((await net.hubOf('A').presenceFor('B')).presence.title, 'Shape of You');
});

test('settings.update without sharing keeps sharing as it was', async () => {
  const net = network({ A: ['B'], B: ['A'] });
  const b = await net.connect('B');
  const a = await net.connect('A');
  await net.hubOf('A').onMessage(a, update(song));
  await net.hubOf('A').onMessage(a, settings({ hiddenFrom: [] }));
  assert.equal(of(b, 'presence.friend').at(-1).body.online, true);
});

test('typing reaches only that friend, at most every 2 seconds', async () => {
  const net = network({ A: ['B'], B: ['A'], C: [] });
  const b = await net.connect('B');
  const c = await net.connect('C');
  const a = await net.connect('A');
  const typing = (to) => JSON.stringify({ v: 1, type: 'chat.typing', body: { to } });
  await net.hubOf('A').onMessage(a, typing('B'));
  await net.hubOf('A').onMessage(a, typing('B'));
  await net.hubOf('A').onMessage(a, typing('C'));
  assert.deepEqual(of(b, 'chat.typing').map((m) => m.body), [{ from: 'A' }]);
  assert.equal(of(c, 'chat.typing').length, 0);
  net.tick(2500);
  await net.hubOf('A').onMessage(a, typing('B'));
  assert.equal(of(b, 'chat.typing').length, 2);
});

test('a reaction reaches only that friend; letters are not reactions', async () => {
  const net = network({ A: ['B'], B: ['A'], C: [] });
  const b = await net.connect('B');
  const c = await net.connect('C');
  const a = await net.connect('A');
  const react = (to, emoji) => JSON.stringify({ v: 1, type: 'along.react', body: { to, emoji } });
  await net.hubOf('A').onMessage(a, react('B', '🔥'));
  await net.hubOf('A').onMessage(a, react('B', '🔥')); // too soon
  net.tick(1500);
  await net.hubOf('A').onMessage(a, react('B', 'lol'));
  await net.hubOf('A').onMessage(a, react('C', '❤️'));
  assert.deepEqual(of(b, 'along.react').map((m) => m.body), [{ from: 'A', emoji: '🔥' }]);
  assert.equal(of(c, 'along.react').length, 0);
});
