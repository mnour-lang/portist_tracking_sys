// أيقونة التطبيق PNG: /api/icon?s=192|512 (من lib/app-icons.js — نص base64 مُولَّد من شعار النظام)
const ICONS = require('../lib/app-icons');
module.exports = (req, res) => {
  const s = String(new URL(req.url, 'http://x').searchParams.get('s') || '512');
  const b = ICONS[s] || ICONS['512'];
  res.statusCode = 200;
  res.setHeader('Content-Type', 'image/png');
  res.setHeader('Cache-Control', 'public, max-age=86400');
  res.end(Buffer.from(b, 'base64'));
};
