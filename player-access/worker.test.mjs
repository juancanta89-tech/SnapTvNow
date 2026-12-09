import assert from 'node:assert/strict';
import {randomBytes} from 'node:crypto';
import {readFileSync} from 'node:fs';
import {DatabaseSync} from 'node:sqlite';
import {test} from 'node:test';
import worker from './worker.mjs';

function fixture() {
    const db = new DatabaseSync(':memory:');
    db.exec(readFileSync(new URL('./schema.sql', import.meta.url), 'utf8'));
    const admin = randomBytes(32).toString('hex');
    const device = randomBytes(32).toString('hex');
    const other = randomBytes(32).toString('hex');
    const env = {
        PLAYER_ADMIN_TOKEN: admin,
        PLAYER_DB: {
            prepare(sql) {
                const stmt = db.prepare(sql);
                return {
                    bind(...args) {
                        return {
                            async first() { return stmt.get(...args); },
                            async run() { return stmt.run(...args); },
                        };
                    },
                };
            },
        },
    };

    async function call(method, path, key, body) {
        const result = await worker.fetch(new Request('https://localhost' + path, {
            method,
            headers: {Authorization: 'Bearer ' + key, 'Content-Type': 'application/json'},
            body: body === undefined ? undefined : JSON.stringify(body),
        }), env);
        assert.equal(result.headers.get('cache-control'), 'no-store');
        return [result.status, await result.json()];
    }
    const account = '/v1/admin/accounts/pilot';
    return {
        admin, device, other, call, db,
        save: (expiresAtMs, suspended = false) => call('PUT', account, admin, {expiresAtMs, suspended}),
        code: async () => (await call('POST', account + '/code', admin))[1].code,
        pair: (code, key = device) => call('POST', '/v1/pair', key, {code}),
        status: (key = device) => call('POST', '/v1/status', key),
    };
}

test('one-time pairing code is consumed atomically and credentials are hashed', async () => {
    const f = fixture();
    assert.deepEqual(await f.status(), [401, {state: 'unlinked'}]);
    assert.deepEqual(await f.call('PUT', '/v1/admin/accounts/pilot', f.other,
        {expiresAtMs: Date.now() + 90_000, suspended: false}), [403, {state: 'forbidden'}]);
    assert.equal((await f.save(Date.now() + 90_000))[0], 200);
    const code = await f.code();
    const results = await Promise.all([f.pair(code), f.pair(code, f.other)]);
    assert.deepEqual(results.map(r => r[0]).sort(), [200, 401]);
    const stored = f.db.prepare('SELECT * FROM player_accounts').get();
    assert.equal(stored.activation_hash, null);
    assert.match(stored.device_token_hash, /^[a-f0-9]{64}$/);
    assert.notEqual(stored.device_token_hash, f.device);
    assert.notEqual(stored.device_token_hash, f.other);
});

test('server expiry is enforced, suspension stops access, renewal keeps pairing', async () => {
    const f = fixture();
    const againstClock = Date.now() + 10_000;
    await f.save(againstClock);
    const [paired, first] = await f.pair(await f.code());
    assert.equal(paired, 200);
    assert.ok(first.validForMs > 0 && first.validForMs <= againstClock - Date.now() + 100);
    f.db.prepare('UPDATE player_accounts SET expires_at_ms = ?').run(Date.now());
    assert.deepEqual(await f.status(), [403, {state: 'expired'}]);
    await f.save(Date.now() + 100_000);
    assert.deepEqual(await f.status(), [200, {state: 'active', validForMs: 45_000}]);
    await f.save(Date.now() + 100_000, true);
    assert.deepEqual(await f.status(), [403, {state: 'suspended'}]);
});

test('expired codes and previous devices cannot reactivate a replaced link', async () => {
    const f = fixture();
    await f.save(Date.now() + 90_000);
    const old = await f.code();
    f.db.prepare('UPDATE player_accounts SET activation_until_ms = ?').run(Date.now());
    assert.deepEqual(await f.pair(old), [401, {state: 'unlinked'}]);
    assert.equal((await f.pair(await f.code()))[0], 200);
    const replacement = await f.code();
    assert.equal((await f.pair(replacement, f.other))[0], 200);
    assert.deepEqual(await f.status(), [401, {state: 'unlinked'}]);
    assert.equal((await f.status(f.other))[0], 200);
    assert.equal((await f.pair(replacement))[0], 401);
});

test('a one-time test duration starts when the device links', async () => {
    const f = fixture();
    await f.save(Date.now() + 3600_000);
    f.db.prepare('UPDATE player_accounts SET initial_duration_ms = ?').run(9_000);
    const [status, state] = await f.pair(await f.code());
    assert.equal(status, 200);
    assert.ok(state.validForMs > 0 && state.validForMs <= 9_000);
    assert.equal(f.db.prepare('SELECT initial_duration_ms FROM player_accounts').get().initial_duration_ms, null);
});
