import pg from 'pg';
import fs from 'node:fs/promises';
const { Pool } = pg;

export const pool = new Pool({ connectionString: process.env.DATABASE_URL });

export async function migrate() {
  const sql = await fs.readFile(new URL('../migrations/001_init.sql', import.meta.url), 'utf8');
  await pool.query(sql);
}
