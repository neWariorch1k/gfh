'use strict';
const assert = require('node:assert/strict');
const { server } = require('../server');
const ids = ['11111111-1111-4111-8111-111111111111', '22222222-2222-4222-8222-222222222222'];
const wait = ms => new Promise(r => setTimeout(r, ms));
async function main() {
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  const url = `ws://127.0.0.1:${server.address().port}`;
  function client(uuid, name) {
    const ws = new WebSocket(url), messages = [];
    ws.addEventListener('message', e => { try { messages.push(JSON.parse(e.data)); } catch {} });
    return new Promise((resolve, reject) => {
      ws.addEventListener('open', () => ws.send(JSON.stringify({ t: 'hello', uuid, name, channel: 'test' })));
      ws.addEventListener('error', reject);
      const poll = async () => { if (messages.some(m => m.t === 'ok')) resolve({ ws, messages }); else { await wait(10); poll(); } };
      poll();
    });
  }
  const a = await client(ids[0], 'alpha'), b = await client(ids[1], 'beta');
  const send = (c, obj) => c.ws.send(JSON.stringify(obj));
  const until = async (c, type) => { for (let i=0;i<100;i++) { const m=c.messages.find(x=>x.t===type && !x.__seen); if(m){m.__seen=true;return m;} await wait(10); } throw new Error(`timeout waiting ${type}`); };
  send(a, { t:'party', a:'create', name:'Test Party' });
  const state = await until(a, 'party_state');
  assert.equal(state.party.members.length, 1);
  send(a, { t:'party', a:'list' });
  const initialPlayers = await until(a, 'players');
  assert(initialPlayers.players.some(p => p.uuid === ids[0]));
  await wait(100); send(a, { t:'party', a:'invite', target:ids[1] });
  const invite = await until(b, 'party_invite');
  await wait(100); send(b, { t:'party', a:'respond', partyId:invite.invite.partyId, accept:true });
  const joined = await until(b, 'party_state');
  assert.equal(joined.party.members.length, 2);
  await wait(100); send(a, { t:'marker', a:'set', id:'test-marker', kind:1, x:10, y:64, z:-3, dim:'minecraft:overworld' });
  const marker = await until(b, 'marker_set');
  assert.equal(marker.marker.id, 'test-marker');
  await wait(300); send(a, { t:'party', a:'leave' });
  const afterLeave = await until(b, 'party_state');
  assert.equal(afterLeave.party.leader, ids[1]);
  a.ws.close(); b.ws.close();
  await new Promise(resolve => server.close(resolve));
  process.stdout.write('relay smoke test: OK\n');
}
main().catch(e => { console.error(e); server.close(); process.exitCode = 1; });
