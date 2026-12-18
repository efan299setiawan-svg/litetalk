import jwt from 'jsonwebtoken';

export function makeToken(user) {
  return jwt.sign({ sub: String(user.id), liteId: user.lite_id },
    process.env.JWT_SECRET, { expiresIn: '7d', issuer: 'litetalk' });
}

export function requireAuth(req, res, next) {
  const value = req.headers.authorization || '';
  const token = value.startsWith('Bearer ') ? value.slice(7) : '';
  if (!token) return res.status(401).json({ error: 'Authentication required' });
  try {
    req.auth = jwt.verify(token, process.env.JWT_SECRET, { issuer: 'litetalk' });
    next();
  } catch {
    return res.status(401).json({ error: 'Invalid or expired token' });
  }
}
