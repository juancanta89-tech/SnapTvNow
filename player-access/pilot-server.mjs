import {createServer} from 'node:http';
import {readFileSync} from 'node:fs';
import {DatabaseSync} from 'node:sqlite';
import worker from './worker.mjs';

const db = new DatabaseSync(':memory:');
db.exec(readFileSync(new URL('./schema.sql', import.meta.url), 'utf8'));

const env = {
    PLAYER_ADMIN_TOKEN: process.env.SNAP_PLAYER_TEST_ADMIN,
    PLAYER_DB: {
        prepare(sql) {
            const statement = db.prepare(sql);
            return {
                bind(...args) {
                    return {
                        async first() { return statement.get(...args) ?? null; },
                        async run() { return statement.run(...args); },
                    };
                },
            };
        },
    },
};

createServer(async (incoming, outgoing) => {
    try {
        const method = incoming.method;
        const body = method === 'GET' || method === 'HEAD' ? undefined : incoming;
        const request = new Request(new URL(incoming.url, 'http://127.0.0.1:8765'), {
            method, headers: incoming.headers, body, duplex: body ? 'half' : undefined,
        });
        const response = await worker.fetch(request, env);
        outgoing.writeHead(response.status, Object.fromEntries(response.headers));
        outgoing.end(await response.text());
    } catch {
        outgoing.writeHead(400).end();
    }
}).listen(8765, '127.0.0.1');
