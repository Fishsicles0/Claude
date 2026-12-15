const mineflayer = require('mineflayer');
const { execSync } = require('child_process');
const fs = require('fs');
const sleep = ms => new Promise(r => setTimeout(r, ms));
function cmd(c) { fs.writeFileSync('/tmp/rig/console', c + '\n', { flag: 'a' }); }
function mk(name, version, port = 25565) {
  return new Promise((res, rej) => {
    const b = mineflayer.createBot({ host: '127.0.0.1', port, username: name, version, auth: 'offline', hideErrors: false, checkTimeoutInterval: 120000 });
    b.once('spawn', () => res(b));
    b.once('kicked', r => console.log(name, 'kicked', JSON.stringify(r)));
    b.once('error', e => { console.log(name, 'error', e.message); rej(e); });
    b.on('messagestr', m => { if (process.env.CHAT) console.log(`[${name} chat]`, m); });
  });
}
module.exports = { mk, cmd, sleep };
