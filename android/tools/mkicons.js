// يكتب أيقونات الإطلاق (PNG) من lib/app-icons.js إلى مجلدات mipmap — تُشغَّل في سكربت البناء فقط، ولا تُحفظ الصور في المستودع
const fs = require('fs'), path = require('path');
const icons = require('../../lib/app-icons');
const res = path.join(__dirname, '..', 'app', 'src', 'main', 'res');
const map = { mdpi: '48', hdpi: '72', xhdpi: '96', xxhdpi: '144', xxxhdpi: '192' };
for (const [d, s] of Object.entries(map)) {
  const dir = path.join(res, 'mipmap-' + d); fs.mkdirSync(dir, { recursive: true });
  fs.writeFileSync(path.join(dir, 'ic_launcher.png'), Buffer.from(icons[s], 'base64'));
}
console.log('launcher icons written');
