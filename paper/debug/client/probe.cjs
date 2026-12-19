// Java Edition 26.1 and 26.1.2 both use protocol 775.
const mc = require('minecraft-protocol')
const nbt = require('prismarine-nbt')
const assert = require('node:assert/strict')
const { once } = require('node:events')
const basic = ['help', 'link', 'unlink', 'say', 'tag']
const management = ['status', 'panel', 'diagnose', 'metrics', 'reload', 'recover-history', 'queue', 'retry', 'abandon']

function text (c) {
  if (typeof c === 'string') return c
  if (Array.isArray(c)) return c.map(text).join('')
  return (c.text || c.translate || '') + text(c[''] || '') + text(c.with || '') + text(c.extra || '')
}

const conflict = process.argv.includes('--conflict')
async function probe (op, limited = false) {
  const username = limited ? 'G2Limited' : op ? 'G2Admin' : 'G2Guest'
  const client = mc.createClient({
    host: '127.0.0.1', port: 25593, username, auth: 'offline', version: '26.1',
    clientSettings: { locale: 'zh_tw', viewDistance: 3 }
  })
  client.on('error', err => { throw err })
  client.on('kick_disconnect', p => console.error('kick', p.reason))
  client.on('disconnect', p => console.error('disconnect', p.reason))
  client.on('position', ({ teleportId }) => client.write('teleport_confirm', { teleportId }))
  client.on('chunk_batch_finished', () => client.write('chunk_batch_received', { chunksPerTick: 4 }))
  const next = async event => (await once(client, event, { signal: AbortSignal.timeout(8000) }))[0]
  let id = 0
  const silent = new Map()
  client.on('tab_complete', p => {
    if (silent.has(p.transactionId)) {
      console.log('TAB reply', p.transactionId, silent.get(p.transactionId), p.matches)
      assert.deepEqual(p.matches, [])
      silent.delete(p.transactionId)
    }
  })
  async function tab (input, expected) {
    if (!expected.length) {
      silent.set(++id, input)
      console.log('TAB request', JSON.stringify(input), id)
      client.write('tab_complete', { transactionId: id, text: input })
      return
    }
    const response = next('tab_complete')
    client.write('tab_complete', { transactionId: ++id, text: input })
    const p = await response
    const words = p.matches.map(m => m.match).sort()
    console.log('TAB', JSON.stringify(input), p.transactionId, words.join(',') || '[]')
    assert.equal(p.transactionId, id)
    assert.deepEqual(words, [...expected].sort())
  }
  async function command (command, expected, menu = false) {
    const response = next('system_chat')
    client.write('chat_command', { command })
    const component = nbt.simplify((await response).content)
    const message = text(component).replace(/§./g, '')
    console.log('/' + command, JSON.stringify(message))
    assert.match(message, expected)
    if (menu) {
      const data = JSON.stringify(component)
      assert.ok(data.includes('suggest_command') && data.includes('點擊填入指令'))
      assert.equal(message.includes('help admin'), op)
      if (!op) assert.doesNotMatch(data, / (reload|status|panel|queue|diagnose|metrics|retry|recover-history|abandon)\b/)
    }
  }

  async function help (command, expected) {
    // Bukkit splits its help page across multiple system_chat packets.
    const lines = []
    const collect = p => lines.push(text(nbt.simplify(p.content)).replace(/§./g, ''))
    client.on('system_chat', collect)
    const first = next('system_chat')
    client.write('chat_command', { command })
    await first
    await next('update_time')
    client.off('system_chat', collect)
    console.log('/' + command, JSON.stringify(lines))
    assert.match(lines.join('\n'), expected)
  }

  try {
    await next('position')
    client.write('player_loaded', {})
    console.log('PLAY', username, require('minecraft-data')(client.version).version.version)
    if (conflict) {
      const expected = limited ? ['help'] : op ? basic.concat(management) : basic
      await tab('/playermeet:bridge ', expected)
      await tab('/playermeet ', expected)
      await command('discord', /G2 conflict owner/)
      if (limited) {
        await command('playermeet:bridge', /^PlayerMeet\s+·\s+跨服聊天$/)
        for (const action of ['link', 'unlink', 'tag hi hello', 'say 123 hi', 'reload']) {
          await command(`playermeet:bridge ${action}`, /你沒有權限執行這個指令/)
        }
      } else {
        await command('playermeet:bridge', /跨服聊天[\s\S]* link[\s\S]* say/, true)
        await command('playermeet:bridge status', op ? /Bridge not configured/ : /你沒有權限/)
      }
      console.log('PASS conflict', username)
      return
    }
    // A transaction round-trip also drains join notices before checking system_chat.
    const root = op ? basic.concat(management) : basic
    for (const alias of ['playermeet', 'bridge', 'discord', 'playermeet:bridge']) {
      await tab(`/${alias} `, root)
    }
    await tab('/bridge help ', op ? ['admin'] : [])
    await tab('/discord panel ', op ? ['list', 'refresh', 'stop'] : [])
    await tab('/playermeet re', op ? ['reload', 'recover-history', 'retry'] : [])
    if (!op) await tab('/playermeet l', ['link'])
    for (const cmd of ['playermeet', 'playermeet help', 'playermeet ?', 'bridge', 'discord', 'playermeet:bridge']) {
      await command(cmd, /跨服聊天[\s\S]* link[\s\S]* unlink[\s\S]* tag[\s\S]* say/, true)
    }
    await next('update_time')
    const denied = /你沒有權限執行這個指令|權限不足/
    await command('discord help admin', op ? /管理工具[\s\S]*\/discord reload/ : denied)
    await command('bridge status', op ? /Bridge not configured/ : denied)
    await command('playermeet reload', op ? /Bridge not configured/ : denied)
    await command('playermeet link', op ? /Bridge not configured/ : /跨服聊天尚未就緒/)
    await next('update_time')
    await next('update_time')
    await help('bukkit:help bridge', /開啟 PlayerMeet|\/bridge help/)
    await help('help', /Help|help|\/minecraft:|\/bukkit:|幫助|說明/)
    for (const input of silent.values()) console.log('NO REPLY (inconclusive)', JSON.stringify(input))
    console.log('PASS', username, 'unconfirmed:', silent.size)
  } finally {
    client.end()
  }
}

console.log('minecraft-protocol', require('minecraft-protocol/package.json').version,
  'minecraft-data', require('minecraft-data/package.json').version)
probe(false).then(() => probe(true)).then(() => conflict && probe(false, true)).catch(err => {
  console.error(err)
  process.exitCode = 1
})
