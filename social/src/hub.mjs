/**
 * One hub per user (a Durable Object in production): holds that user's live
 * connections, their "listening now" (memory only, never written to disk), and
 * relays events from friends. The logic lives here, free of Cloudflare APIs,
 * so it can be tested in Node. Protocol: docs/social-protocol/friends.md §4
 */

import { createMessageGate } from './limits.mjs';

const PRESENCE_MIN_INTERVAL_MS = 1000;
/** A seek goes out at once (followers jump with you), but never more than 4 a second. */
const SEEK_MIN_INTERVAL_MS = 250;
const FRIEND_CACHE_MS = 30_000;
/** How often position ticks are sent to every friend again (re-learning who is online). */
const ONLINE_REFRESH_MS = 5 * 60_000;

/** Typing is a live hint, not a message: at most one relay every 2 s per device. */
const TYPING_MIN_INTERVAL_MS = 2000;
const CODE = /^[A-Z0-9-]{1,24}$/;

const text = (v, max) => (typeof v === 'string' ? v.slice(0, max) : '');
const num = (v) => (Number.isFinite(v) && v >= 0 ? Math.floor(v) : 0);

/** Keeps only the fields friends may see; anything else a client sends is dropped. */
export function cleanPresence(input) {
  if (!input || typeof input !== 'object' || typeof input.trackId !== 'string' || !/^[A-Za-z0-9_-]{6,20}$/.test(input.trackId)) return null;
  return {
    trackId: input.trackId,
    title: text(input.title, 200),
    artist: text(input.artist, 200),
    artworkUrl: /^https:\/\//.test(input.artworkUrl ?? '') ? text(input.artworkUrl, 500) : '',
    durationMs: num(input.durationMs),
    positionMs: num(input.positionMs),
    playing: input.playing === true,
    // "Let friends listen along" (friends.md §4.3); off: friends see the song but can't follow it.
    allowAlong: input.allowAlong !== false,
  };
}

/** The friend this device is listening along to (private: only that friend is told), or null. */
const cleanAlong = (value) => (typeof value === 'string' && CODE.test(value) ? value : null);

/** Friends this person hides from (they see them as offline); at most 200 codes. */
const cleanHidden = (value) => (Array.isArray(value) ? value.filter((c) => typeof c === 'string' && CODE.test(c)).slice(0, 200) : []);

export const envelope = (type, body = {}, ts = Date.now()) => JSON.stringify({ v: 1, type, ts, body });

/**
 * @param {object} deps
 * @param {string} deps.code this hub's user
 * @param {() => Array<{send(data: string): void, state: object}>} deps.sockets open connections
 * @param {() => Promise<string[]>} deps.friendCodes accepted friends
 * @param {(code: string, event: object) => Promise<number|void>} deps.sendToHub deliver an event to another user's hub;
 *   resolves to how many devices that user has connected (unknown → treated as online)
 * @param {(code: string, from: string) => Promise<object|null>} deps.askHub read a friend's presence
 */
export function createHub({ code, sockets, friendCodes, sendToHub, askHub, now = () => Date.now() }) {
  let friendCache = null;
  let lastSeen = null; // { presence, at } after the last device goes offline
  let lastFanoutAt = 0;
  let lastFanoutKey = '';
  // Friends with a device connected, learned from full fan-outs and their own presence events.
  // Position ticks only go to them; null until known (e.g. after the hub woke from hibernation).
  let onlineFriends = null;
  let onlineAt = 0;
  // Normal clients send a few messages a second at most (pings, presence ticks).
  const gate = createMessageGate({ ratePerSecond: 5, burst: 20, maxBytes: 8 * 1024 });

  async function friends() {
    if (!friendCache || now() - friendCache.at > FRIEND_CACHE_MS) friendCache = { at: now(), codes: await friendCodes() };
    return friendCache.codes;
  }

  /** Whether [friend] is hidden from by any of this user's devices. */
  const hiddenFrom = (friend) => sockets().some((s) => s.state.hiddenFrom?.includes(friend)) || lastSeen?.hiddenFrom?.includes(friend) === true;

  /** The friend this user is listening along to right now (newest device first), or null. */
  function alongWith() {
    const live = sockets().map((s) => s.state).filter((st) => st.alongWith).sort((x, y) => y.updatedAt - x.updatedAt)[0];
    return live?.alongWith ?? null;
  }

  /**
   * What [viewer] sees: the most recently updated sharing device, or nothing. A friend this user
   * hides from sees them as offline; only the friend being listened along to is told so.
   */
  function currentPresence(viewer = null) {
    const open = sockets();
    if (viewer && hiddenFrom(viewer)) return { online: false, presence: null, lastSeenAt: null };
    if (open.some((s) => s.state.sharing === false)) return { online: false, presence: null, lastSeenAt: null };
    const along = viewer !== null && alongWith() === viewer;
    if (along) {
      const live = open.map((s) => s.state).filter((st) => st.presence).sort((x, y) => y.updatedAt - x.updatedAt)[0];
      if (live) return { online: true, presence: { ...live.presence, at: live.updatedAt }, lastSeenAt: null, listeningAlong: true };
    }
    const live = open.map((s) => s.state).filter((st) => st.presence).sort((x, y) => y.updatedAt - x.updatedAt)[0];
    // `at`: server time the position was reported, so followers know where the song is now.
    if (live) return { online: true, presence: { ...live.presence, at: live.updatedAt }, lastSeenAt: null };
    if (open.length > 0) return { online: true, presence: null, lastSeenAt: null };
    return { online: false, presence: lastSeen?.presence ?? null, lastSeenAt: lastSeen?.at ?? null };
  }

  async function fanOut(force = false, seek = false) {
    const snapshot = currentPresence();
    const hidden = new Set(sockets().flatMap((s) => s.state.hiddenFrom ?? []));
    const along = alongWith();
    const key = JSON.stringify([snapshot.online, snapshot.presence?.trackId, snapshot.presence?.playing, snapshot.presence?.allowAlong, along, [...hidden].sort()]);
    // Position ticks are rate-limited; track and play/pause changes go out at once.
    if (!force && key === lastFanoutKey && now() - lastFanoutAt < (seek ? SEEK_MIN_INTERVAL_MS : PRESENCE_MIN_INTERVAL_MS)) return;
    const changed = key !== lastFanoutKey;
    lastFanoutAt = now();
    lastFanoutKey = key;
    // Most friends get the same event; a hidden friend sees you offline, and the friend
    // you listen along to is the only one told so.
    const eventFor = (friend) => ({
      type: 'presence.friend',
      body: { code, ...(hidden.has(friend) || friend === along ? currentPresence(friend) : snapshot) },
    });
    const everyone = await friends();
    // Song, play/pause and online changes reach every friend; position ticks only friends who are online
    // (an offline friend's hub would wake just to drop it; they read presence when they connect).
    const full = force || changed || !onlineFriends || now() - onlineAt > ONLINE_REFRESH_MS;
    const targets = full ? everyone : everyone.filter((friend) => onlineFriends.has(friend));
    const results = await Promise.all(targets.map((friend) => sendToHub(friend, eventFor(friend)).then((devices) => [friend, devices], () => [friend, undefined])));
    if (full) {
      onlineFriends = new Set(results.filter(([, devices]) => typeof devices !== 'number' || devices > 0).map(([friend]) => friend));
      onlineAt = now();
    }
  }

  return {
    async onConnect(socket) {
      socket.state.sharing ??= true;
      socket.state.presence ??= null;
      socket.state.updatedAt ??= 0;
      socket.state.alongWith ??= null;
      socket.state.hiddenFrom ??= [];
      socket.state.typingAt ??= 0;
      const list = await friends();
      const presences = await Promise.all(list.map(async (friend) => {
        const p = await askHub(friend, code).catch(() => null);
        return p ? { code: friend, ...p } : null;
      }));
      onlineFriends = new Set(presences.filter((p) => p?.online).map((p) => p.code));
      onlineAt = now();
      socket.send(envelope('hello', { code, friends: presences.filter(Boolean) }, now()));
      await fanOut(true);
    },

    async onMessage(socket, raw) {
      const verdict = gate.check(socket, raw, now());
      if (verdict !== 'ok') {
        socket.send(envelope('error', { code: verdict }, now()));
        return;
      }
      let message;
      try {
        message = JSON.parse(typeof raw === 'string' ? raw : new TextDecoder().decode(raw));
      } catch {
        socket.send(envelope('error', { code: 'bad_json' }, now()));
        return;
      }
      switch (message?.type) {
        case 'ping':
          socket.send(envelope('pong', { t: message.body?.t ?? null }, now()));
          return;
        case 'presence.update': {
          socket.state.presence = message.body?.cleared ? null : cleanPresence(message.body);
          socket.state.alongWith = socket.state.presence ? cleanAlong(message.body?.alongWith) : null;
          socket.state.updatedAt = now();
          await fanOut(false, message.body?.seek === true);
          return;
        }
        case 'settings.update': {
          // "Share what I'm listening to": off makes you appear offline to friends.
          if (typeof message.body?.sharing === 'boolean') socket.state.sharing = message.body.sharing;
          // "Hide from …": those friends see you offline (friends.md §4.4).
          if (Array.isArray(message.body?.hiddenFrom)) socket.state.hiddenFrom = cleanHidden(message.body.hiddenFrom);
          await fanOut(true);
          return;
        }
        case 'chat.typing': {
          // A live hint to one friend that you are typing to them; never stored.
          const to = message.body?.to;
          if (typeof to !== 'string' || !CODE.test(to) || now() - socket.state.typingAt < TYPING_MIN_INTERVAL_MS) return;
          if (!(await friends()).includes(to) || hiddenFrom(to)) return;
          socket.state.typingAt = now();
          await sendToHub(to, { type: 'chat.typing', body: { from: code } }).catch(() => {});
          return;
        }
        case 'along.react': {
          // A quick reaction to the friend you listen along with (or who listens along with
          // you), floated over their cover. Live only, never stored; one emoji, one a second.
          const to = message.body?.to;
          const emoji = message.body?.emoji;
          const okEmoji = typeof emoji === 'string' && emoji.length > 0 && emoji.length <= 16 && !/[A-Za-z0-9]/.test(emoji);
          if (typeof to !== 'string' || !CODE.test(to) || !okEmoji || now() - (socket.state.reactAt ?? 0) < 1000) return;
          if (!(await friends()).includes(to) || hiddenFrom(to)) return;
          socket.state.reactAt = now();
          await sendToHub(to, { type: 'along.react', body: { from: code, emoji } }).catch(() => {});
          return;
        }
        default:
          socket.send(envelope('error', { code: 'unknown_type', type: String(message?.type ?? '') }, now()));
      }
    },

    /** Called after [closing] left; `sockets()` must no longer include it. */
    async onClose(closing) {
      if (sockets().length === 0) {
        const last = closing.state;
        lastSeen = last.sharing !== false && last.presence
          ? { presence: { ...last.presence, playing: false }, at: now(), hiddenFrom: last.hiddenFrom ?? [] }
          : lastSeen;
      }
      await fanOut(true);
    },

    /** Events from the API or other hubs, forwarded to every open device. */
    async onEvent(event) {
      if (event.type === 'friend.accepted' || event.type === 'friend.removed') friendCache = null;
      if (event.type === 'presence.friend' && onlineFriends && event.body?.code) {
        if (event.body.online) onlineFriends.add(event.body.code);
        else onlineFriends.delete(event.body.code);
      }
      const data = envelope(event.type, event.body ?? {}, now());
      for (const socket of sockets()) {
        try { socket.send(data); } catch { /* closed meanwhile */ }
      }
      // A new friend should see what you're playing straight away.
      if (event.type === 'friend.accepted') await fanOut(true);
    },

    /** A friend's hub asking what this user is playing; strangers get nothing. */
    async presenceFor(requester) {
      if (!(await friends()).includes(requester)) return null;
      onlineFriends?.add(requester); // a friend asking has just connected
      return currentPresence(requester);
    },
  };
}
