const PAIRING_WINDOW_MS = 10 * 60 * 1000;
const MAX_LEASE_MS = 45_000;
const DEVICE_TOKEN = /^[a-f0-9]{64}$/;
const PAIRING_CODE = /^[A-F0-9]{16}$/;

function json(body, status = 200) {
    return Response.json(body, {status, headers: {'Cache-Control': 'no-store'}});
}

function randomHex(bytes) {
    return toHex(crypto.getRandomValues(new Uint8Array(bytes)));
}

function toHex(bytes) {
    return Array.from(bytes, byte => byte.toString(16).padStart(2, '0')).join('');
}

async function digest(value) {
    return toHex(new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(value))));
}

function bearer(request) {
    return request.headers.get('Authorization')?.match(/^Bearer ([a-f0-9]{64})$/)?.[1];
}

function grant(account, now) {
    if (!account) return json({state: 'unlinked'}, 401);
    if (account.suspended) return json({state: 'suspended'}, 403);
    if (account.expires_at_ms <= now) return json({state: 'expired'}, 403);
    return json({
        state: 'active',
        validForMs: Math.min(account.expires_at_ms - now, MAX_LEASE_MS),
    });
}

async function payload(request) {
    const reader = request.body?.getReader();
    if (!reader) return null;
    let bytes = 0;
    let body = '';
    const decoder = new TextDecoder();
    try {
        for (;;) {
            const part = await reader.read();
            if (part.done) break;
            bytes += part.value.byteLength;
            if (bytes > 2048) return null;
            body += decoder.decode(part.value, {stream: true});
        }
        const value = JSON.parse(body + decoder.decode());
        return value && typeof value === 'object' && !Array.isArray(value) ? value : null;
    } catch {
        return null;
    } finally {
        await reader.cancel().catch(() => {});
    }
}

async function admin(request, env, pathname, now) {
    const secret = env.PLAYER_ADMIN_TOKEN;
    const token = bearer(request);
    if (!secret || !DEVICE_TOKEN.test(secret) || !token) return json({state: 'forbidden'}, 403);
    const expected = await digest(secret);
    const received = await digest(token);
    const same = Array.from(expected).reduce((diff, char, i) => diff | (char.charCodeAt(0) ^ received.charCodeAt(i)), 0);
    if (same !== 0) return json({state: 'forbidden'}, 403);

    const match = /^\/v1\/admin\/accounts\/([a-zA-Z0-9_-]{1,64})(\/code)?$/.exec(pathname);
    if (!match) return json({state: 'not_found'}, 404);
    const [, id, codePath] = match;
    if (request.method === 'PUT' && !codePath) {
        const value = await payload(request);
        if (!Number.isSafeInteger(value?.expiresAtMs) || value.expiresAtMs <= 0 || typeof value.suspended !== 'boolean') {
            return json({state: 'invalid_request'}, 400);
        }
        await env.PLAYER_DB.prepare(`
            INSERT INTO player_accounts(id, expires_at_ms, suspended) VALUES (?, ?, ?)
            ON CONFLICT(id) DO UPDATE SET expires_at_ms = excluded.expires_at_ms, suspended = excluded.suspended
        `).bind(id, value.expiresAtMs, value.suspended ? 1 : 0).run();
        return json({state: 'saved'});
    }
    if (request.method === 'POST' && codePath) {
        const code = randomHex(8).toUpperCase();
        const row = await env.PLAYER_DB.prepare(`
            UPDATE player_accounts SET activation_hash = ?, activation_until_ms = ?
            WHERE id = ? AND suspended = 0 AND expires_at_ms > ? RETURNING id
        `).bind(await digest(code), now + PAIRING_WINDOW_MS, id, now).first();
        return row ? json({code}) : json({state: 'no_active_account'}, 409);
    }
    return json({state: 'not_found'}, 404);
}

export default {
    async fetch(request, env) {
        const pathname = new URL(request.url).pathname;
        const now = Date.now();
        try {
            if (pathname.startsWith('/v1/admin/')) return await admin(request, env, pathname, now);
            if (request.method !== 'POST') return json({state: 'not_found'}, 404);
            const token = bearer(request);
            if (pathname === '/v1/status' && token) {
                const row = await env.PLAYER_DB.prepare(`
                    SELECT expires_at_ms, suspended FROM player_accounts WHERE device_token_hash = ?
                `).bind(await digest(token)).first();
                return grant(row, Date.now());
            }
            if (pathname === '/v1/pair' && token) {
                const value = await payload(request);
                if (typeof value?.code !== 'string' || !PAIRING_CODE.test(value.code)) return json({state: 'invalid_code'}, 400);
                const tokenHash = await digest(token);
                const row = await env.PLAYER_DB.prepare(`
                    UPDATE player_accounts
                    SET device_token_hash = ?, activation_hash = NULL, activation_until_ms = NULL,
                        expires_at_ms = CASE WHEN initial_duration_ms IS NULL THEN expires_at_ms ELSE ? + initial_duration_ms END,
                        initial_duration_ms = NULL
                    WHERE activation_hash = ? AND activation_until_ms > ? AND expires_at_ms > ? AND suspended = 0
                        AND NOT EXISTS (SELECT 1 FROM player_accounts WHERE device_token_hash = ?)
                    RETURNING expires_at_ms, suspended
                `).bind(tokenHash, now, await digest(value.code), now, now, tokenHash).first();
                return grant(row, Date.now());
            }
            return json({state: 'unlinked'}, 401);
        } catch {
            return json({state: 'unavailable'}, 503);
        }
    }
};
