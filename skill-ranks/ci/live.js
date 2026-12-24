// Real server, real (bot) players: joins, fights, commands. Started by ci/run.sh.
const fs = require('fs'), mineflayer = require('mineflayer')
const DIR = process.argv[2], CONFIG = DIR + '/plugins/SkillRanks/config.yml'
const sleep = ms => new Promise(r => setTimeout(r, ms))
const con = cmd => fs.writeFileSync(DIR + '/in', cmd + '\n')
const log = () => fs.readFileSync(DIR + '/paper.log', 'utf8')
let checks = 0
function ok (cond, what) { if (!cond) throw new Error('FAILED: ' + what); checks++; console.log('ok: ' + what) }
async function until (f, what, ms = 15000) {
  for (const end = Date.now() + ms; Date.now() < end; await sleep(100)) if (f()) return ok(true, what)
  ok(false, what)
}
async function console_ (cmd, regex, what) { const at = log().length; con(cmd); await until(() => regex.test(log().slice(at)), what) }
function join (name) {
  return new Promise((resolve, reject) => {
    const bot = mineflayer.createBot({ host: '127.0.0.1', port: 25565, username: name, version: '1.21.11', auth: 'offline' })
    bot.seen = []
    bot.on('message', m => bot.seen.push(m.toString()))
    bot._client.on('action_bar', p => bot.seen.push(JSON.stringify(p)))
    bot.on('error', reject); bot.on('kicked', r => reject(new Error(name + ' kicked: ' + JSON.stringify(r))))
    bot.once('spawn', () => resolve(bot))
  })
}
const saw = (bot, text, what) => until(() => bot.seen.some(s => s.includes(text)), what)
async function say (bot, cmd, text, what) { bot.seen.length = 0; bot.chat(cmd); await saw(bot, text, what) }
async function setConfig (from, to) {
  const t = fs.readFileSync(CONFIG, 'utf8'); if (!t.includes(from)) throw new Error('no ' + from)
  fs.writeFileSync(CONFIG, t.replace(from, to)); await console_('rank reload', /config reloaded/, 'reload with ' + to)
}
async function fight (killer, victim) {
  killer.seen.length = victim.seen.length = 0
  con(`tp ${killer.username} 0 -60 0 0 0`); con(`tp ${victim.username} 0 -60 2`); await sleep(1500)
  let dead = false; victim.once('death', () => { dead = true })
  for (let i = 0; i < 20 && !dead; i++) {
    const target = killer.players[victim.username]?.entity
    if (target) { await killer.lookAt(target.position.offset(0, 1, 0), true); killer.attack(target) }
    await sleep(700)
  }
  ok(dead, `${killer.username} killed ${victim.username}`); await sleep(1500)
}
async function main () {
  if (process.argv[3]) {
    await console_('rank Old_Timer', /Old_Timer: F tier, 100 points/, 'a 1.0.0 player with 100 points is now F')
    await console_('rank Old_Timer', /9 kills, 2 deaths/, 'and kept kills and deaths')
    con('rank reset Old_Timer')
  }
  const a = await join('Alpha'), b = await join('Beta')
  await saw(a, 'You start in F tier', 'a new player is told they start in F'); await saw(b, 'You start in F tier', 'and so is the second')
  await say(a, '/rank', 'Alpha: F tier, 0 points', '/rank shows F right away')
  con('gamemode survival @a'); con('give Alpha netherite_sword[enchantments={sharpness:5}]'); con('give Beta netherite_sword[enchantments={sharpness:5}]'); await sleep(1500)
  for (const x of [a, b]) x.setQuickBarSlot(0)
  const rearm = async x => { con(`clear ${x.username}`); con(`give ${x.username} netherite_sword[enchantments={sharpness:5}]`); await sleep(800) }

  await fight(a, b); await saw(a, 'same connection', 'no points for a kill on the same connection')
  await setConfig('block-same-ip: true', 'block-same-ip: false')
  await fight(a, b); await saw(a, 'too new', 'no points for killing a brand new player')
  await setConfig('victim-min-playtime-minutes: 30', 'victim-min-playtime-minutes: 0')
  await say(a, '/rank Alpha', '2 kills, 0 deaths', 'those kills still count as kills')
  await fight(a, b); await saw(a, '+20 points', 'an even kill gives 20')
  await fight(a, b); await saw(a, '+10 points', 'the second gives half')
  await fight(a, b); await saw(a, '+5 points', 'the third a quarter')
  await fight(a, b); await saw(a, 'too often', 'the fourth nothing')
  await say(b, '/rank Beta', '0 kills, 6 deaths', 'deaths are counted')

  await console_('rank set Alpha 70', /Alpha is now F tier with 70/, 'staff can set points from the console')
  await console_('rank set Beta 1110', /Beta is now S tier with 1110/, 'set to S')
  await rearm(b)
  con('rank reset Alpha'); await sleep(500); con('rank set Alpha 1110'); await sleep(500)
  await fight(b, a); await saw(b, '+20 points', 'S against S gives 20'); await saw(a, 'You dropped to A tier', 'losing drops a tier')
  con('rank set Beta 190'); await sleep(500)
  await fight(b, a); await saw(b, 'You climbed to D tier', 'beating a much stronger player climbs a tier')
  await setConfig('max-climb-per-day: 75', 'max-climb-per-day: 1')
  con('rank set Beta 500'); con('rank set Alpha 500'); await sleep(500); await setConfig('repeat-kill-worth: [1.0, 0.5, 0.25]', 'repeat-kill-worth: [1, 1, 1, 1, 1, 1]')
  await fight(b, a); await saw(b, '+1 points', 'the daily limit cuts the gain'); await fight(b, a); await saw(b, "today's climb limit", 'and then stops it')

  await sleep(6000); con('kill Alpha'); await sleep(1000); con('gamemode creative Beta'); await sleep(500)
  const before = log().length; con('rank Beta'); await sleep(800); const kills = /(\d+) kills/.exec(log().slice(before))[1]
  await rearm(b); await fight(b, a)
  await console_('rank Beta', new RegExp(`${kills} kills, 6 deaths`), 'kills in creative do not count')
  await say(a, '/rank reset Beta', "don't have permission", 'players cannot use staff commands')
  await say(a, '/rank top', '#1 Beta', '/rank top'); await say(a, '/rank help', 'How ranks work', '/rank help'); ok(!a.seen.some(s => / E tier|E tier/.test(s)), 'no E tier in the help')
  await say(a, '/rank nobodyhere', 'No rank found', 'unknown player'); await say(a, '/rank top 99', 'Pick a page', 'bad page')
  a.removeAllListeners('kicked'); b.removeAllListeners('kicked'); a.quit(); b.quit(); await sleep(1000)
  console.log(checks + ' live checks passed'); process.exit(0)
}
main().catch(e => { console.error(e); process.exit(1) })
