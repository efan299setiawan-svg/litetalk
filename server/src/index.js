import express from 'express';
import http from 'node:http';
import cors from 'cors';
import helmet from 'helmet';
import bcrypt from 'bcryptjs';
import rateLimit from 'express-rate-limit';
import { randomUUID } from 'node:crypto';
import jwt from 'jsonwebtoken';
import { Server } from 'socket.io';
import { z } from 'zod';
import { pool, migrate } from './db.js';
import { makeToken, requireAuth } from './auth.js';

const app = express();
const server = http.createServer(app);
const io = new Server(server, { cors: { origin: false }, maxHttpBufferSize: 64 * 1024 });
app.disable('x-powered-by');
app.use(helmet());
app.use(cors({ origin: (process.env.CORS_ORIGIN || '').split(',').filter(Boolean) }));
app.use(express.json({ limit: '64kb' }));
app.use('/api/auth', rateLimit({ windowMs: 15 *  60 * 1000, limit: 20, standardHeaders: true, legacyHeaders: false }));

app.get('/health', (_req, res) => res.json({ ok: true, service: 'litetalk' }));

const registerSchema = z.object({
  username: z.string().trim().min(2).max(24).regex(/^[a-zA-Z0-9_]+$/),
  password: z.string().min(10).max(128)
});
app.post('/api/auth/register', async (req, res) => {
  const parsed = registerSchema.safeParse(req.body);
  if (!parsed.success) return res.status(400).json({ error: 'Invalid username or password (minimum 10 characters).' });
  const client = await pool.connect();
  try {
    await client.query('BEGIN');
    const seq = await client.query("SELECT nextval('lite_id_seq') AS n");
    const liteId = `LT-${String(seq.rows[0].n).padStart(6, '0')}`;
    const hash = await bcrypt.hash(parsed.data.password, 12);
    const result = await client.query(
      'INSERT INTO users(lite_id, username, password_hash) VALUES($1,$2,$3) RETURNING id,lite_id,username',
      [liteId, parsed.data.username, hash]
    );
    await client.query('COMMIT');
    const user = result.rows[0];
    res.status(201).json({ user, token: makeToken(user) });
  } catch (e) {
    await client.query('ROLLBACK');
    if (e.code === '23505') return res.status(409).json({ error: 'Username already taken.' });
    console.error('register failed', e.message);
    res.status(500).json({ error: 'Registration failed.' });
  } finally { client.release(); }
});

app.post('/api/auth/login', async (req, res) => {
  const schema = z.object({ liteId: z.string().regex(/^LT-\d{6,}$/), password: z.string().min(1).max(128) });
  const parsed = schema.safeParse(req.body);
  if (!parsed.success) return res.status(400).json({ error: 'Invalid credentials.' });
  const result = await pool.query('SELECT * FROM users WHERE lite_id=$1', [parsed.data.liteId]);
  const user = result.rows[0];
  if (!user || !(await bcrypt.compare(parsed.data.password, user.password_hash)))
    return res.status(401).json({ error: 'Invalid credentials.' });
  res.json({ user: { lite_id: user.lite_id, username: user.username }, token: makeToken(user) });
});

app.get('/api/me', requireAuth, async (req, res) => {
  const r = await pool.query('SELECT lite_id,username,created_at FROM users WHERE id=$1', [req.auth.sub]);
  if (!r.rowCount) return res.status(404).json({ error: 'User not found.' });
  res.json({ user: r.rows[0] });
});

app.get('/api/users/:liteId', requireAuth, async (req, res) => {
  const r = await pool.query('SELECT lite_id,username FROM users WHERE lite_id=$1', [req.params.liteId]);
  if (!r.rowCount) return res.status(404).json({ error: 'User not found.' });
  res.json({ user: r.rows[0] });
});

// Client publishes public material only. Never upload a private identity/session key.
app.post('/api/keys', requireAuth, async (req, res) => {
  const schema = z.object({
    identityKey: z.string().min(20).max(4096),
    signedPrekey: z.string().min(20).max(4096),
    oneTimePrekeys: z.array(z.string().min(20).max(4096)).max(100)
  });
  const p = schema.safeParse(req.body);
  if (!p.success) return res.status(400).json({ error: 'Invalid public key bundle.' });
  await pool.query(`INSERT INTO key_bundles(user_id,identity_key,signed_prekey,one_time_prekeys)
    VALUES($1,$2,$3,$4::jsonb) ON CONFLICT(user_id) DO UPDATE SET
    identity_key=EXCLUDED.identity_key,signed_prekey=EXCLUDED.signed_prekey,
    one_time_prekeys=EXCLUDED.one_time_prekeys,updated_at=NOW()`,
    [req.auth.sub, p.data.identityKey, p.data.signedPrekey, JSON.stringify(p.data.oneTimePrekeys)]);
  res.status(204).end();
});
app.get('/api/keys/:liteId', requireAuth, async (req, res) => {
  const r = await pool.query(`SELECT u.lite_id,k.identity_key,k.signed_prekey,k.one_time_prekeys
    FROM users u JOIN key_bundles k ON k.user_id=u.id WHERE u.lite_id=$1`, [req.params.liteId]);
  if (!r.rowCount) return res.status(404).json({ error: 'Public key bundle not found.' });
  res.json({ bundle: r.rows[0] });
});

// Opaque envelope relay. The server validates size/shape but cannot decrypt the payload.
app.post('/api/messages', requireAuth, async (req, res) => {
  const schema = z.object({
    recipientLiteId: z.string().regex(/^LT-\d{6,}$/),
    envelope: z.object({
      version: z.number().int().positive(),
      type: z.string().min(1).max(40),
      ciphertext: z.string().min(16).max(48000),
      header: z.record(z.string(), z.unknown()).optional()
    })
  });
  const p = schema.safeParse(req.body);
  if (!p.success) return res.status(400).json({ error: 'Invalid encrypted envelope.' });
  const recipient = await pool.query('SELECT id FROM users WHERE lite_id=$1', [p.data.recipientLiteId]);
  if (!recipient.rowCount) return res.status(404).json({ error: 'Recipient not found.' });
  if (String(recipient.rows[0].id) === String(req.auth.sub))
    return res.status(400).json({ error: 'Cannot message yourself.' });
  const id = randomUUID();
  await pool.query('INSERT INTO messages(id,sender_id,recipient_id,envelope) VALUES($1,$2,$3,$4)',
    [id, req.auth.sub, recipient.rows[0].id, JSON.stringify(p.data.envelope)]);
  const sender = await pool.query('SELECT lite_id,username FROM users WHERE id=$1', [req.auth.sub]);
  const event = { id, sender: sender.rows[0], envelope: p.data.envelope, createdAt: new Date().toISOString() };
  io.to(`user:${recipient.rows[0].id}`).emit('message:new', event);
  res.status(202).json({ id, accepted: true });
});

app.get('/api/messages/inbox', requireAuth, async (req, res) => {
  const r = await pool.query(`SELECT m.id,u.lite_id AS sender_lite_id,u.username AS sender_username,
    m.envelope,m.created_at FROM messages m JOIN users u ON u.id=m.sender_id
    WHERE m.recipient_id=$1 ORDER BY m.created_at DESC LIMIT 100`, [req.auth.sub]);
  res.json({ messages: r.rows });
});

io.use((socket, next) => {
  try {
    const token = socket.handshake.auth?.token;
    const claims = jwt.verify(token, process.env.JWT_SECRET, { issuer: 'litetalk' });
    socket.data.userId = claims.sub;
    next();
  } catch { next(new Error('unauthorized')); }
});
io.on('connection', socket => {
  socket.join(`user:${socket.data.userId}`);
});


const port = Number(process.env.PORT || 3000);
await migrate();
server.listen(port, '0.0.0.0', () => {
  console.log(`LiteTalk API listening on ${port}`);
});

process.on('SIGTERM', async () => {
  server.close();
  await pool.end();
  process.exit(0);
});
