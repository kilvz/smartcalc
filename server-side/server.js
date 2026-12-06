#!/usr/bin/env node
/**
 * Sichat - aplikasi messenger mirip WhatsApp (video call + tambah teman by nomor HP)
 * Chat otomatis terhapus setelah 6 jam.
 *
 * Server: Express + Socket.io + WebRTC signaling
 * Penyimpanan: data.json (lokal)
 */
const express = require('express');
const http = require('http');
const { Server } = require('socket.io');
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');

const DATA_FILE = path.join(__dirname, 'data.json');
const AUTO_DELETE_MS = 6 * 60 * 60 * 1000; // 6 jam

function loadData() {
  try {
    if (fs.existsSync(DATA_FILE)) {
      const d = JSON.parse(fs.readFileSync(DATA_FILE, 'utf8'));
      if (!d.users) d.users = {};
      if (!d.friends) d.friends = {};
      if (!d.messages) d.messages = [];
      if (!d.statuses) d.statuses = {};
      if (!d.groups) d.groups = {};
      if (!d.statusViews) d.statusViews = {};
      if (!d.accounts) d.accounts = {};
      return d;
    }
  } catch (e) {
    console.error('[data] gagal memuat data.json:', e.message);
  }
  return { users: {}, friends: {}, messages: [], accounts: {}, statuses: {}, groups: {}, statusViews: {} };
}

function saveData() {
  try {
    fs.writeFileSync(DATA_FILE, JSON.stringify(data, null, 2));
  } catch (e) {
    console.error('[data] gagal menyimpan:', e.message);
  }
}

let data = loadData();

// ---- TURN config (opsional) ----
const TURN_FILE = path.join(__dirname, 'turn.json');
function loadTurnConfig() {
  try {
    if (fs.existsSync(TURN_FILE)) {
      const cfg = JSON.parse(fs.readFileSync(TURN_FILE, 'utf8'));
      return cfg;
    }
  } catch (e) {
    console.error('[turn] gagal memuat turn.json:', e.message);
  }
  return null;
}
// Default iceServers: Google STUN (gratis, reliable).
// Tambah TURN gratis (freeturn.net) atau akun ExpressTURN/Metered Open Relay
// di turn.json untuk media relay cross-internet.
function getIceServers() {
  const turn = loadTurnConfig();
  const servers = [
    { urls: 'stun:stun.l.google.com:19302' },
    { urls: 'stun:stun1.l.google.com:19302' },
  ];
  if (turn && Array.isArray(turn.iceServers)) {
    servers.push(...turn.iceServers);
  }
  return servers;
}


// ---- Auto-delete chat ----
// Pesan dengan TTL dihapus tepat waktu dari kedua pihak lewat timer.
const timers = new Map();

function publicMessage(m) {
  return {
    id: m.id,
    clientId: m.clientId || '',
    from: m.from,
    to: m.to,
    text: m.text || '',
    type: m.type || 'text',
    data: m.data || '',
    ts: m.ts,
    ttl: m.ttl || 0,
    viewLimit: m.viewLimit || 0,
    viewsLeft: m.viewsLeft || 0,
    edited: !!m.edited,
    editedAt: m.editedAt || 0,
    replyId: m.replyId || '',
    replyFrom: m.replyFrom || '',
    replyText: m.replyText || '',
    replyType: m.replyType || 'text',
    reactions: m.reactions || {},
    deliveredAt: m.deliveredAt || 0,
    status: m.readAt ? 'read' : (m.deliveredAt ? 'delivered' : 'sent'),
    readAt: m.readAt || 0,
  };
}

function recipientsOf(m) {
  if (m && typeof m.to === 'string' && m.to.startsWith('g_')) {
    const g = data.groups[m.to];
    return g ? [...g.members] : recipientsOf(m);
  }
  return recipientsOf(m);
}
function emitToPhones(phones, event, payload) {
  for (const p of phones || []) {
    const s2 = onlineUsers.get(p);
    if (s2) io.to(s2).emit(event, payload);
  }
}

function scheduleExpiry(message) {
  if (!message.ttl || message.ttl <= 0) return;
  const delay = Math.max(1000, message.ts + message.ttl - Date.now());
  const timer = setTimeout(() => removeMessage(message.id), delay);
  timers.set(message.id, timer);
}

function removeMessage(id) {
  const idx = data.messages.findIndex((m) => m.id === id);
  if (idx < 0) return;
  const [m] = data.messages.splice(idx, 1);
  const t = timers.get(id);
  if (t) {
    clearTimeout(t);
    timers.delete(id);
  }
  saveData();
  const payload = { id, from: m.from, to: m.to };
  for (const p of recipientsOf(m)) {
    const s = onlineUsers.get(p);
    if (s) io.to(s).emit('message-deleted', payload);
  }
}

function pruneMessages() {
  const now = Date.now();
  const before = data.messages.length;
  const keep = [];
  for (const m of data.messages) {
    const expiredByTtl = m.ttl > 0 && now - m.ts >= m.ttl;
    const expiredByDefault = now - m.ts >= AUTO_DELETE_MS;
    if (expiredByTtl || expiredByDefault) {
      const t = timers.get(m.id);
      if (t) {
        clearTimeout(t);
        timers.delete(m.id);
      }
    } else {
      keep.push(m);
    }
  }
  data.messages = keep;
  if (data.messages.length !== before) {
    console.log(`[auto-delete] menghapus ${before - data.messages.length} pesan kedaluwarsa`);
    saveData();
  }
}
setInterval(pruneMessages, 60 * 1000);
pruneMessages();

const app = express();
const server = http.createServer(app);
const io = new Server(server, {
  cors: { origin: '*' },
  pingTimeout: 60000,
});

app.use(express.json());
// Landing page + APK (folder ~/www) di root, web client di /sichat.
app.use(express.static(path.join(__dirname, '..', 'www')));
app.use('/sichat', express.static(path.join(__dirname, 'public')));
// ICE/TURN config untuk WebRTC (dipakai client saat call)
app.get('/api/config', (req, res) => {
  res.json({ iceServers: getIceServers() });
});

// Info update APK Android (auto-update dari dalam aplikasi)
app.get('/api/app/latest', (req, res) => {
  try {
    const latest = JSON.parse(fs.readFileSync(path.join(__dirname, 'latest.json'), 'utf8'));
    res.set('Cache-Control', 'no-cache');
    res.json(latest);
  } catch (e) {
    res.status(404).json({ error: 'latest.json belum tersedia' });
  }
});


// ---------- Akun (onboarding + login PIN) ----------
// Klien mengirim hash SHA-256; server tidak pernah menerima PIN/password asli.
function normPhone(p) {
  return String(p || '').replace(/[^\d+]/g, '').replace(/^\+/, '');
}

app.post('/api/account/register', (req, res) => {
  const { pinHash, passHash } = req.body || {};
  const phone = normPhone(req.body && req.body.phone);
  const name = String((req.body && req.body.name) || phone);
  if (!/^[1-9]\d{6,14}$/.test(phone)) return res.status(400).json({ error: 'Nomor HP tidak valid' });
  if (!pinHash) return res.status(400).json({ error: 'PIN wajib diisi' });
  if (data.accounts[phone]) return res.status(409).json({ error: 'Akun sudah ada', exists: true });

  data.accounts[phone] = {
    phone,
    pinHash: String(pinHash),
    passHash: String(passHash),
    token: crypto.randomUUID(),
    createdAt: Date.now(),
  };
  if (!data.users[phone]) {
    data.users[phone] = { phone, name, createdAt: Date.now(), online: false };
    data.friends[phone] = data.friends[phone] || {};
  }
  saveData();
  res.json({ ok: true, token: data.accounts[phone].token, user: data.users[phone] });
});

app.post('/api/account/login', (req, res) => {
  const phone = normPhone(req.body && req.body.phone);
  const pinHash = String((req.body && req.body.pinHash) || '');
  const acc = data.accounts[phone];
  if (!acc) return res.json({ ok: false, reason: 'not_found' });
  if (acc.pinHash !== pinHash) return res.json({ ok: false, reason: 'pin_mismatch' });
  res.json({ ok: true, token: acc.token, user: data.users[phone] || { phone, name: phone } });
});

app.post('/api/account/reset', (req, res) => {
  const phone = normPhone(req.body && req.body.phone);
  const pinHash = String((req.body && req.body.pinHash) || '');
  const passHash = String((req.body && req.body.passHash) || '');
  const name = String((req.body && req.body.name) || phone);
  if (!/^[1-9]\d{6,14}$/.test(phone)) return res.status(400).json({ error: 'Nomor HP tidak valid' });
  if (!pinHash) return res.status(400).json({ error: 'PIN wajib diisi' });
  const existing = data.accounts[phone];
  if (existing && existing.passHash && existing.passHash !== passHash) {
    return res.status(403).json({ error: 'Password pemulihan salah. Isi password yang dulu dipakai saat mendaftar.' });
  }

  // Hapus semua data chat milik nomor ini (kedua arah).
  data.messages = data.messages.filter((m) => m.from !== phone && m.to !== phone);
  for (const other of Object.keys(data.friends)) {
    if (data.friends[other]) delete data.friends[other][phone];
  }
  data.friends[phone] = data.users[phone] ? {} : {};
  data.users[phone] = { phone, name, createdAt: Date.now(), online: false };
  data.accounts[phone] = {
    phone,
    pinHash,
    passHash,
    token: crypto.randomUUID(),
    createdAt: Date.now(),
  };
  saveData();
  res.json({ ok: true, token: data.accounts[phone].token, wiped: true, user: data.users[phone] });
});

app.post('/api/account/pin', (req, res) => {
  const phone = normPhone(req.body && req.body.phone);
  const oldPinHash = String((req.body && req.body.oldPinHash) || '');
  const newPinHash = String((req.body && req.body.newPinHash) || '');
  const acc = data.accounts[phone];
  if (!acc) return res.status(404).json({ error: 'Akun tidak ditemukan' });
  if (acc.pinHash !== oldPinHash) return res.status(403).json({ error: 'PIN lama salah' });
  if (!newPinHash) return res.status(400).json({ error: 'PIN baru wajib' });
  acc.pinHash = newPinHash;
  saveData();
  res.json({ ok: true });
});

app.post('/api/account/password', (req, res) => {
  const phone = normPhone(req.body && req.body.phone);
  const oldPassHash = String((req.body && req.body.oldPassHash) || '');
  const newPassHash = String((req.body && req.body.newPassHash) || '');
  const acc = data.accounts[phone];
  if (!acc) return res.status(404).json({ error: 'Akun tidak ditemukan' });
  if ((acc.passHash || '') !== oldPassHash) return res.status(403).json({ error: 'Password lama salah' });
  if (!newPassHash) return res.status(400).json({ error: 'Password baru wajib' });
  acc.passHash = newPassHash;
  saveData();
  res.json({ ok: true });
});

app.post('/api/account/rename', (req, res) => {
  const phone = normPhone(req.body && req.body.phone);
  const pinHash = String((req.body && req.body.pinHash) || '');
  const name = String((req.body && req.body.name) || '').slice(0, 60);
  const acc = data.accounts[phone];
  if (!acc) return res.status(404).json({ error: 'Akun tidak ditemukan' });
  if (acc.pinHash !== pinHash) return res.status(403).json({ error: 'PIN salah' });
  if (!name) return res.status(400).json({ error: 'Nama wajib diisi' });
  if (!data.users[phone]) data.users[phone] = { phone, name, createdAt: Date.now(), online: false };
  data.users[phone].name = name;
  saveData();
  res.json({ ok: true, user: data.users[phone] });
});

app.post('/api/account/change-phone', (req, res) => {
  const oldPhone = normPhone(req.body && req.body.oldPhone);
  const newPhone = normPhone(req.body && req.body.newPhone);
  const pinHash = String((req.body && req.body.pinHash) || '');
  const acc = data.accounts[oldPhone];
  if (!acc) return res.status(404).json({ error: 'Akun tidak ditemukan' });
  if (acc.pinHash !== pinHash) return res.status(403).json({ error: 'PIN salah' });
  if (!/^[1-9]\d{6,14}$/.test(newPhone)) return res.status(400).json({ error: 'Nomor baru tidak valid' });
  if (data.accounts[newPhone]) return res.status(409).json({ error: 'Nomor baru sudah terdaftar' });
  const newPinHash = String((req.body && req.body.newPinHash) || '');
  const newPassHash = String((req.body && req.body.newPassHash) || '');
  if (newPinHash) acc.pinHash = newPinHash;
  if (newPassHash) acc.passHash = newPassHash;
  const oldUser = data.users[oldPhone] || { phone: oldPhone, name: oldPhone, createdAt: Date.now(), online: false };
  delete data.accounts[oldPhone];
  acc.phone = newPhone;
  data.accounts[newPhone] = acc;
  delete data.users[oldPhone];
  oldUser.phone = newPhone;
  data.users[newPhone] = oldUser;
  const oldFriends = data.friends[oldPhone] || {};
  delete data.friends[oldPhone];
  data.friends[newPhone] = oldFriends;
  for (const other of Object.keys(data.friends)) {
    if (other === newPhone) continue;
    const map = data.friends[other];
    if (map && map[oldPhone]) {
      map[newPhone] = map[oldPhone];
      delete map[oldPhone];
    }
  }
  for (const m of data.messages) {
    if (m.from === oldPhone) m.from = newPhone;
    if (m.to === oldPhone) m.to = newPhone;
  }
  saveData();
  res.json({ ok: true, token: acc.token, user: data.users[newPhone] });
});

app.post('/api/account/delete', (req, res) => {
  const phone = normPhone(req.body && req.body.phone);
  const pinHash = String((req.body && req.body.pinHash) || '');
  const acc = data.accounts[phone];
  if (!acc) return res.status(404).json({ error: 'Akun tidak ditemukan' });
  if (acc.pinHash !== pinHash) return res.status(403).json({ error: 'PIN salah' });
  data.messages = data.messages.filter((m) => m.from !== phone && m.to !== phone);
  for (const other of Object.keys(data.friends)) {
    if (data.friends[other]) delete data.friends[other][phone];
  }
  delete data.friends[phone];
  delete data.users[phone];
  delete data.accounts[phone];
  saveData();
  res.json({ ok: true, wiped: true });
});

// ---------- REST API ----------
app.get('/api/health', (req, res) => res.json({ ok: true, time: Date.now() }));

// Registrasi dengan nomor HP
app.post('/api/register', (req, res) => {
  const { phone, name } = req.body || {};
  if (!phone) return res.status(400).json({ error: 'Nomor HP wajib diisi' });
  const normalized = String(phone).replace(/[^\d+]/g, '');
  if (!/^\+?[1-9]\d{6,14}$/.test(normalized)) return res.status(400).json({ error: 'Nomor HP tidak valid' });
  if (!data.users[normalized]) {
    data.users[normalized] = { phone: normalized, name: name || normalized, createdAt: Date.now(), online: false };
    data.friends[normalized] = data.friends[normalized] || {};
    saveData();
  }
  res.json({ ok: true, user: data.users[normalized] });
});

// Cari kontak by nomor HP
app.post('/api/search', (req, res) => {
  const { phone } = req.body || {};
  if (!phone) return res.status(400).json({ error: 'Nomor HP wajib diisi' });
  const normalized = String(phone).replace(/[^\d+]/g, '');
  const target = data.users[normalized];
  if (!target) return res.json({ found: false });
  res.json({ found: true, user: { phone: target.phone, name: target.name, online: target.online } });
});

// Tambah teman by nomor HP (mutual)
app.post('/api/add-friend', (req, res) => {
  const { phone, friendPhone } = req.body || {};
  if (!phone || !friendPhone) return res.status(400).json({ error: 'phone dan friendPhone wajib diisi' });
  const p = String(phone).replace(/[^\d+]/g, '');
  const fp = String(friendPhone).replace(/[^\d+]/g, '');
  if (!data.users[p]) return res.status(404).json({ error: 'Pengguna tidak ditemukan' });
  if (!data.users[fp]) return res.status(404).json({ error: 'Kontak tidak ditemukan' });
  if (p === fp) return res.status(400).json({ error: 'Tidak bisa menambah diri sendiri' });
  data.friends[p] = data.friends[p] || {};
  data.friends[fp] = data.friends[fp] || {};
  data.friends[p][fp] = { since: Date.now() };
  data.friends[fp][p] = { since: Date.now() };
  saveData();
  res.json({ ok: true, friends: Object.keys(data.friends[p]).map(fp2 => data.users[fp2]).filter(Boolean).map(u => ({ phone: u.phone, name: u.name, online: u.online })) });
});

// Hapus teman
app.post('/api/remove-friend', (req, res) => {
  const { phone, friendPhone } = req.body || {};
  if (!phone || !friendPhone) return res.status(400).json({ error: 'phone dan friendPhone wajib diisi' });
  const p = String(phone).replace(/[^\d+]/g, '');
  const fp = String(friendPhone).replace(/[^\d+]/g, '');
  if (data.friends[p]) delete data.friends[p][fp];
  if (data.friends[fp]) delete data.friends[fp][p];
  saveData();
  res.json({ ok: true });
});

// List teman
app.post('/api/friends', (req, res) => {
  const { phone } = req.body || {};
  const p = String(phone || '').replace(/[^\d+]/g, '');
  if (!data.friends[p]) return res.json({ friends: [] });
  const friends = Object.keys(data.friends[p])
    .map(fp => data.users[fp])
    .filter(Boolean)
    .map(u => ({ phone: u.phone, name: u.name, online: u.online }));
  res.json({ friends });
});

// Ambil pesan untuk percakapan (sebelum auto-delete)
app.post('/api/messages', (req, res) => {
  const { phone, withPhone: wp } = req.body || {};
  const p = String(phone || '').replace(/[^\d+]/g, '');
  const withPhone = String(wp || '').replace(/[^\d+]/g, '');
  if (!p || !withPhone) return res.status(400).json({ error: 'phone dan with wajib diisi' });
  const now = Date.now();
  const messages = data.messages
    .filter(m => (m.from === p && m.to === withPhone) || (m.from === withPhone && m.to === p))
    .filter(m => (now - m.ts) < AUTO_DELETE_MS)
    .slice(-100);
  res.json({ messages });
});

// ---------- WebSocket / Socket.io ----------
const onlineUsers = new Map(); // phone -> socketId

// Pulihkan timer TTL setelah server restart.
for (const m of data.messages) {
  if (m.ttl > 0) scheduleExpiry(m);
}

io.on('connection', (socket) => {
  console.log('[ws] koneksi:', socket.id);

  socket.on('register', (phone) => {
    const normalized = String(phone || '').replace(/[^\d+]/g, '');
    if (!data.users[normalized]) return;
    socket.data.phone = normalized;
    onlineUsers.set(normalized, socket.id);
    data.users[normalized].online = true;
    data.users[normalized].lastSeen = Date.now();
    saveData();
    // Broadcast online status ke semua teman
    broadcastFriendsOnline(normalized, true);
    socket.emit('registered', { phone: normalized });
  });

  socket.on('message', (msg) => {
    const from = socket.data.phone;
    if (!from) return;
    const to = String(msg.to || '').replace(/[^\d+]/g, '');
    const allowedTypes = ['text', 'sticker', 'image', 'doc', 'audio', 'video', 'location', 'contact', 'poll', 'event', 'call'];
    const type = allowedTypes.includes(msg.type) ? msg.type : 'text';
    const text = String(msg.text || '').slice(0, 4000);
    const dataLimit = type === 'video' ? 8000000 : ((type === 'image' || type === 'doc' || type === 'audio') ? 3500000 : type === 'sticker' ? 700000 : 200000);
    const stickerData = type === 'text' ? '' : String(msg.data || '').slice(0, dataLimit);
    const ttl = Math.max(0, Math.min(Number(msg.ttl) || 0, 7 * 24 * 60 * 60 * 1000));
    const viewLimit = Math.max(0, Math.min(Number(msg.viewLimit) || 0, 99));
    const replyId = String(msg.replyId || '').slice(0, 80);
    const replyFrom = String(msg.replyFrom || '').replace(/[^\d+]/g, '');
    const replyText = String(msg.replyText || '').slice(0, 200);
    const replyType = msg.replyType === 'sticker' ? 'sticker' : 'text';
    if (!to) return;
    if (type === 'text' && !text) return;
    if ((type === 'sticker' || type === 'image' || type === 'doc' || type === 'audio' || type === 'video') && !stickerData) return;
    const isGroup = to.startsWith('g_');
    if (isGroup) {
      const g = data.groups[to];
      if (!g || !g.members.includes(from)) return;
    } else if (!data.users[to]) return;

    const message = {
      id: crypto.randomUUID(),
      clientId: String(msg.clientId || ''),
      from,
      to,
      text,
      type,
      data: stickerData,
      ts: Date.now(),
      ttl,
      viewLimit,
      viewsLeft: viewLimit,
      edited: false,
      editedAt: 0,
      replyId,
      replyFrom,
      replyText,
      replyType,
    };
    message.reactions = {};
    message.deliveredAt = 0;
    message.readAt = 0;
    data.messages.push(message);
    saveData();
    scheduleExpiry(message);
    const payload = { message: publicMessage(message) };
    socket.emit('message', payload);
    if (isGroup) {
      const g = data.groups[to];
      for (const mp of g.members) {
        if (mp === from) continue;
        const ms = onlineUsers.get(mp);
        if (ms) io.to(ms).emit('message', payload);
      }
    } else {
      const targetSocket = onlineUsers.get(to);
      if (targetSocket) {
        io.to(targetSocket).emit('message', payload);
      }
    }
  });

  socket.on('message-viewed', (payloadIn) => {
    const id = String((payloadIn && payloadIn.id) || '');
    const m = data.messages.find((x) => x.id === id);
    if (!m || !m.viewLimit) return;
    m.viewsLeft = Math.max(0, (m.viewsLeft || 1) - 1);
    if (m.viewsLeft <= 0) {
      removeMessage(id);
      return;
    }
    saveData();
    const out = { id, viewsLeft: m.viewsLeft, from: m.from, to: m.to };
    for (const p of recipientsOf(m)) {
      const s = onlineUsers.get(p);
      if (s) io.to(s).emit('message-viewed', out);
    }
  });

  socket.on('message-edit', (payloadIn) => {
    const id = String((payloadIn && payloadIn.id) || '');
    const text = String((payloadIn && payloadIn.text) || '').slice(0, 4000);
    if (!id || !text) return;
    const m = data.messages.find((x) => x.id === id);
    if (!m || m.from !== socket.data.phone || m.type !== 'text') return;
    m.text = text;
    m.edited = true;
    m.editedAt = Date.now();
    saveData();
    const out = { id, text, editedAt: m.editedAt, from: m.from, to: m.to };
    for (const p of recipientsOf(m)) {
      const s2 = onlineUsers.get(p);
      if (s2) io.to(s2).emit('message-edited', out);
    }
  });

  socket.on('message-delete', (payloadIn) => {
    const id = String((payloadIn && payloadIn.id) || '');
    const m = data.messages.find((x) => x.id === id);
    if (!m || m.from !== socket.data.phone) return;
    removeMessage(id);
  });

  // ---- Status (24 jam) ----
  const STATUS_TTL = 24 * 60 * 60 * 1000;
  function freshStatuses(phone) {
    return (data.statuses[phone] || []).filter((x) => Date.now() - x.ts < STATUS_TTL);
  }
  socket.on('status-post', (payload) => {
    const from = socket.data.phone;
    if (!from) return;
    const it = (payload && payload.item) || {};
    const type = ['text', 'image', 'voice', 'audio', 'video'].includes(it.type) ? it.type : 'text';
    const limits = { text: 0, voice: 1500000, audio: 3500000, image: 2000000, video: 12000000 };
    const itemData = String(it.data || '').slice(0, limits[type] || 0);
    if (type !== 'text' && !itemData) return;
    const excluded = Array.isArray(it.excluded) ? it.excluded.map((x) => String(x).replace(/[^\d+]/g, '')).filter(Boolean).slice(0, 500) : [];
    const item = {
      id: crypto.randomUUID(),
      from,
      type,
      text: String(it.text || '').slice(0, 1000),
      bg: Number(it.bg) || 0xFF375623,
      data: itemData,
      font: Math.max(0, Math.min(6, Number(it.font) || 0)),
      overlay: String(it.overlay || '').slice(0, 300),
      audioData: String(it.audioData || '').slice(0, 2000000),
      excluded,
      startMs: Math.max(0, Number(it.startMs) || 0),
      endMs: Math.max(0, Number(it.endMs) || 0),
      ts: Date.now(),
    };
    if (!data.statuses[from]) data.statuses[from] = [];
    data.statuses[from] = [item, ...freshStatuses(from)].slice(0, 20);
    saveData();
    const out = { from, item };
    socket.emit('status-updated', out);
    const fr = (data.friends[from] || {});
    for (const fp of Object.keys(fr)) {
      if (excluded.includes(fp)) continue;
      const s2 = onlineUsers.get(fp);
      if (s2) io.to(s2).emit('status-updated', out);
    }
  });
  socket.on('status-fetch', () => {
    const from = socket.data.phone;
    if (!from) return;
    const out = {};
    const phones = [from, ...Object.keys(data.friends[from] || {})];
    for (const ph of phones) {
      const list = freshStatuses(ph).filter((x) => !(Array.isArray(x.excluded) && x.excluded.includes(from)));
      if (list.length) out[ph] = list;
    }
    const myViews = {};
    for (const it of freshStatuses(from)) {
      const vs = (data.statusViews || {})[it.id];
      if (vs && vs.length) myViews[it.id] = vs;
    }
    socket.emit('status-list', { statuses: out, views: myViews });
  });
  socket.on('status-delete', (payload) => {
    const from = socket.data.phone;
    const id = String((payload && payload.id) || '');
    if (!from || !id) return;
    if (data.statuses[from]) data.statuses[from] = data.statuses[from].filter((x) => x.id !== id);
    saveData();
    const out = { from, id };
    socket.emit('status-deleted', out);
    const fr = (data.friends[from] || {});
    for (const fp of Object.keys(fr)) {
      const s2 = onlineUsers.get(fp);
      if (s2) io.to(s2).emit('status-deleted', out);
    }
  });

  socket.on('presence-fetch', () => {
    const from = socket.data.phone;
    if (!from) return;
    const fr = data.friends[from] || {};
    for (const fp of Object.keys(fr)) {
      socket.emit('online', { phone: fp, online: onlineUsers.has(fp), lastSeen: (data.users[fp] || {}).lastSeen || 0 });
    }
  });

  socket.on('message-react', (payload) => {
    const from = socket.data.phone;
    const id = String((payload && payload.id) || '');
    const emoji = String((payload && payload.emoji) || '').slice(0, 8);
    if (!from || !id) return;
    const m = data.messages.find((x) => x.id === id);
    if (!m) return;
    if (!recipientsOf(m).includes(from)) return;
    m.reactions = m.reactions || {};
    if (!emoji || m.reactions[from] === emoji) delete m.reactions[from];
    else m.reactions[from] = emoji;
    saveData();
    emitToPhones(recipientsOf(m), 'message-reacted', { id, reactions: m.reactions, from: m.from, to: m.to });
  });

  socket.on('message-delivered', (payload) => {
    const from = socket.data.phone;
    const id = String((payload && payload.id) || '');
    if (!from || !id) return;
    const m = data.messages.find((x) => x.id === id);
    if (!m || m.to !== from) return;
    if (!m.deliveredAt) m.deliveredAt = Date.now();
    if (m.status !== 'read') m.status = 'delivered';
    saveData();
    const senderSocket = onlineUsers.get(m.from);
    if (senderSocket) io.to(senderSocket).emit('message-delivered', { id, ts: m.deliveredAt, from: m.from });
  });

  socket.on('message-read', (payload) => {
    const from = socket.data.phone;
    const id = String((payload && payload.id) || '');
    if (!from || !id) return;
    const m = data.messages.find((x) => x.id === id);
    if (!m) return;
    const isParty = recipientsOf(m).includes(from);
    if (!isParty || m.from === from) return;
    if (!m.readAt) m.readAt = Date.now();
    if (!m.deliveredAt) m.deliveredAt = m.readAt;
    m.status = 'read';
    saveData();
    const senderSocket = onlineUsers.get(m.from);
    if (senderSocket) io.to(senderSocket).emit('message-read', { id, ts: m.readAt, from: m.from });
  });

  socket.on('status-view', (payload) => {
    const from = socket.data.phone;
    const statusId = String((payload && payload.statusId) || '');
    const emoji = String((payload && payload.emoji) || '').slice(0, 8);
    if (!from || !statusId) return;
    let owner = null;
    for (const ph of Object.keys(data.statuses || {})) {
      if ((data.statuses[ph] || []).some((x) => x.id === statusId)) { owner = ph; break; }
    }
    if (!owner || owner === from) return;
    data.statusViews = data.statusViews || {};
    const list = (data.statusViews[statusId] || []).filter((v) => v.from !== from);
    list.push({ from, ts: Date.now(), emoji });
    data.statusViews[statusId] = list;
    saveData();
    const out = { statusId, from, emoji, ts: Date.now() };
    const os = onlineUsers.get(owner);
    if (os) io.to(os).emit('status-viewed', out);
  });

  socket.on('profile-update', (payload) => {
    const from = socket.data.phone;
    if (!from || !data.users[from]) return;
    if (payload && typeof payload.photo === 'string') data.users[from].photo = payload.photo.slice(0, 300000);
    if (payload && typeof payload.about === 'string') data.users[from].about = payload.about.slice(0, 140);
    saveData();
    const out = { phone: from, photo: data.users[from].photo || '', about: data.users[from].about || '' };
    socket.emit('profile-updated', out);
    const fr = (data.friends[from] || {});
    for (const fp of Object.keys(fr)) {
      const s2 = onlineUsers.get(fp);
      if (s2) io.to(s2).emit('profile-updated', out);
    }
  });

  socket.on('profile-fetch', () => {
    const from = socket.data.phone;
    if (!from) return;
    const out = {};
    const phones = [from, ...Object.keys(data.friends[from] || {})];
    for (const ph of phones) {
      const u = data.users[ph];
      if (u && (u.photo || u.about)) out[ph] = { photo: u.photo || '', about: u.about || '' };
    }
    socket.emit('profile-list', { profiles: out });
  });

  // ---- Grup ----
  function groupPublic(g) {
    return { id: g.id, name: g.name, creator: g.creator, members: [...g.members], createdAt: g.createdAt };
  }
  function emitGroupToMembers(g, event, payload) {
    for (const mp of g.members) {
      const s2 = onlineUsers.get(mp);
      if (s2) io.to(s2).emit(event, payload);
    }
  }
  socket.on('group-create', (payload) => {
    const from = socket.data.phone;
    if (!from) return;
    const name = String((payload && payload.name) || '').trim().slice(0, 60);
    const membersIn = Array.isArray(payload && payload.members) ? payload.members : [];
    if (!name) return;
    const members = [...new Set([from, ...membersIn.map((x) => String(x).replace(/[^\d+]/g, '')).filter((x) => data.users[x])])];
    if (members.length < 2) return;
    const g = { id: 'g_' + crypto.randomUUID(), name, creator: from, members, createdAt: Date.now() };
    data.groups[g.id] = g;
    saveData();
    socket.emit('group-created', { group: groupPublic(g) });
    emitGroupToMembers(g, 'group-updated', { group: groupPublic(g) });
  });
  socket.on('group-fetch', () => {
    const from = socket.data.phone;
    if (!from) return;
    const mine = Object.values(data.groups || {}).filter((g) => g.members.includes(from)).map(groupPublic);
    socket.emit('group-list', { groups: mine });
  });
  socket.on('group-add', (payload) => {
    const from = socket.data.phone;
    const gid = String((payload && payload.groupId) || '');
    const phone = String((payload && payload.phone) || '').replace(/[^\d+]/g, '');
    const g = data.groups[gid];
    if (!g || g.creator !== from || !data.users[phone]) return;
    if (!g.members.includes(phone)) g.members.push(phone);
    saveData();
    emitGroupToMembers(g, 'group-updated', { group: groupPublic(g) });
  });
  socket.on('group-remove', (payload) => {
    const from = socket.data.phone;
    const gid = String((payload && payload.groupId) || '');
    const phone = String((payload && payload.phone) || '').replace(/[^\d+]/g, '');
    const g = data.groups[gid];
    if (!g || g.creator !== from || phone === g.creator) return;
    g.members = g.members.filter((x) => x !== phone);
    saveData();
    emitGroupToMembers(g, 'group-updated', { group: groupPublic(g) });
    const rs = onlineUsers.get(phone);
    if (rs) io.to(rs).emit('group-removed', { groupId: gid });
  });
  socket.on('group-leave', (payload) => {
    const from = socket.data.phone;
    const gid = String((payload && payload.groupId) || '');
    const g = data.groups[gid];
    if (!g || !g.members.includes(from)) return;
    g.members = g.members.filter((x) => x !== from);
    if (g.members.length === 0) delete data.groups[gid];
    saveData();
    socket.emit('group-removed', { groupId: gid });
    if (data.groups[gid]) emitGroupToMembers(data.groups[gid], 'group-updated', { group: groupPublic(data.groups[gid]) });
  });
  socket.on('group-rename', (payload) => {
    const from = socket.data.phone;
    const gid = String((payload && payload.groupId) || '');
    const name = String((payload && payload.name) || '').trim().slice(0, 60);
    const g = data.groups[gid];
    if (!g || g.creator !== from || !name) return;
    g.name = name;
    saveData();
    emitGroupToMembers(g, 'group-updated', { group: groupPublic(g) });
  });

  socket.on('poll-vote', (payloadIn) => {
    const id = String((payloadIn && payloadIn.id) || '');
    const idx = Number((payloadIn && payloadIn.index) || 0);
    const multi = !!(payloadIn && payloadIn.multi);
    const from = socket.data.phone;
    if (!from || !id) return;
    const m = data.messages.find((x) => x.id === id);
    if (!m || m.type !== 'poll') return;
    let poll;
    try { poll = JSON.parse(m.data || '{}'); } catch (e) { return; }
    if (!Array.isArray(poll.opts) || idx < 0 || idx >= poll.opts.length) return;
    poll.votes = poll.votes || {};
    const prev = poll.votes[from] || [];
    const next = multi ? (prev.includes(idx) ? prev.filter((x) => x !== idx) : [...prev, idx]) : (prev.includes(idx) ? [] : [idx]);
    poll.votes[from] = next;
    m.data = JSON.stringify(poll);
    saveData();
    const out = { id, data: m.data, from: m.from, to: m.to };
    for (const p of recipientsOf(m)) {
      const s2 = onlineUsers.get(p);
      if (s2) io.to(s2).emit('poll-updated', out);
    }
  });

  socket.on('typing', (payload) => {
    const from = socket.data.phone;
    if (!from) return;
    const to = String(payload.to || '').replace(/[^\d+]/g, '');
    const targetSocket = onlineUsers.get(to);
    if (targetSocket) io.to(targetSocket).emit('typing', { from, to });
  });

  // ---- Video call signaling ----
  socket.on('call-offer', (payload) => {
    const from = socket.data.phone;
    if (!from) return;
    const to = String(payload.to || '').replace(/[^\d+]/g, '');
    if (!to) return;
    const gid = String((payload && payload.groupId) || '').slice(0, 48);
    const grp = gid ? (data.groups || {})[gid] : null;
    const bothInGroup = !!grp && grp.members.includes(from) && grp.members.includes(to);
    if (!bothInGroup && !(data.friends[from] && data.friends[from][to])) return; // hanya teman / satu grup
    const members = Array.isArray(payload.members)
      ? payload.members.map((x) => String(x).replace(/[^\d+]/g, '')).filter(Boolean).slice(0, 16)
      : [];
    const targetSocket = onlineUsers.get(to);
    if (targetSocket) {
      io.to(targetSocket).emit('call-offer', { from, offer: payload.offer, video: payload.video !== false, groupId: gid, members, ts: Date.now() });
    } else {
      socket.emit('call-unavailable', { to });
    }
  });

  // Peserta panggilan grup mengumumkan dirinya bergabung (mesh WebRTC)
  socket.on('call-join', (payload) => {
    const from = socket.data.phone;
    if (!from) return;
    const gid = String((payload && payload.groupId) || '').slice(0, 48);
    let targets = [];
    const grp = gid ? (data.groups || {})[gid] : null;
    if (grp && grp.members.includes(from)) {
      targets = grp.members.filter((x) => x !== from);
    } else if (Array.isArray(payload && payload.targets)) {
      targets = payload.targets
        .map((x) => String(x).replace(/[^\d+]/g, ''))
        .filter((x) => x && x !== from && data.friends[from] && data.friends[from][x])
        .slice(0, 16);
    }
    for (const t of targets) {
      const s2 = onlineUsers.get(t);
      if (s2) io.to(s2).emit('call-join', { from, groupId: gid });
    }
  });

  socket.on('call-answer', (payload) => {
    const from = socket.data.phone;
    if (!from) return;
    const to = String(payload.to || '').replace(/[^\d+]/g, '');
    const targetSocket = onlineUsers.get(to);
    if (targetSocket) io.to(targetSocket).emit('call-answer', { from, answer: payload.answer, ts: Date.now() });
  });

  socket.on('ice-candidate', (payload) => {
    const from = socket.data.phone;
    if (!from) return;
    const to = String(payload.to || '').replace(/[^\d+]/g, '');
    const targetSocket = onlineUsers.get(to);
    if (targetSocket) io.to(targetSocket).emit('ice-candidate', { from, candidate: payload.candidate });
  });

  socket.on('call-end', (payload) => {
    const from = socket.data.phone;
    if (!from) return;
    const to = String(payload.to || '').replace(/[^\d+]/g, '');
    const targetSocket = onlineUsers.get(to);
    if (targetSocket) io.to(targetSocket).emit('call-end', { from, ts: Date.now() });
  });

  socket.on('call-declined', (payload) => {
    const from = socket.data.phone;
    if (!from) return;
    const to = String(payload.to || '').replace(/[^\d+]/g, '');
    const targetSocket = onlineUsers.get(to);
    if (targetSocket) io.to(targetSocket).emit('call-declined', { from, ts: Date.now() });
  });

  socket.on('disconnect', () => {
    const phone = socket.data.phone;
    if (phone) {
      onlineUsers.delete(phone);
      if (data.users[phone]) {
        data.users[phone].online = false;
        data.users[phone].lastSeen = Date.now();
        saveData();
      }
      broadcastFriendsOnline(phone, false);
      console.log('[ws] disconnect:', phone);
    }
  });

  socket.on('error', (err) => {
    console.error('[ws] error:', err);
  });
});

function broadcastFriendsOnline(phone, online) {
  const friendList = (data.friends[phone] || {});
  for (const fp of Object.keys(friendList)) {
    const targetSocket = onlineUsers.get(fp);
    if (targetSocket) {
      io.to(targetSocket).emit('online', { phone, online, lastSeen: Date.now() });
    }
  }
}

const PORT = process.env.PORT || 3000;
server.listen(PORT, () => {
  console.log(`\n🚀 Sichat berjalan di http://localhost:${PORT}\n`);
});

// Graceful shutdown
process.on('SIGINT', () => {
  saveData();
  process.exit(0);
});
