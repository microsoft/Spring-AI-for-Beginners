const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

function harness(responses) {
    const ids = ['input', 'response', 'loading', 'submit-btn', 'advisor-logs', 'approval', 'approval-question', 'approval-note'];
    const elements = new Map(ids.map(id => [id, { style: {}, innerHTML: '', textContent: '', value: '', disabled: false }]));
    const calls = [];
    const streams = [];
    class FakeEventSource {
        constructor() {
            this.listeners = new Map();
            streams.push(this);
        }
        addEventListener(name, listener) { this.listeners.set(name, listener); }
        close() { this.closed = true; }
    }
    const context = vm.createContext({
        document: { getElementById: id => elements.get(id) },
        EventSource: FakeEventSource,
        setTimeout: () => 1,
        clearTimeout: () => {},
        alert: () => {},
        fetch: async (url, options) => {
            calls.push({ url, body: JSON.parse(options.body) });
            return { ok: true, json: async () => responses.shift() };
        }
    });
    for (const script of ['pattern-demo.js', 'rebooking-demo.js']) {
        vm.runInContext(fs.readFileSync(path.resolve(__dirname, '../../main/resources/static/js', script), 'utf8'), context);
    }
    vm.runInContext('displayResponse = () => {}; displayError = () => {};', context);
    return { context, elements, calls, streams };
}

test('a paused run shows its question, and approving resumes it on the same log stream', async () => {
    const state = harness([
        { status: 'AWAITING_APPROVAL', runId: 'run 1', question: 'Book MA 427?', result: 'Waiting' },
        { status: 'BOOKED', result: 'Booked' }
    ]);
    state.elements.get('input').value = 'My flight was cancelled';

    const started = vm.runInContext('submitRebooking()', state.context);
    state.streams[0].listeners.get('ready')();
    await started;

    assert.equal(state.elements.get('approval').style.display, 'block');
    assert.equal(state.elements.get('approval-question').textContent, 'Book MA 427?');

    state.elements.get('approval-note').value = 'Fine by the passenger';
    await vm.runInContext('decide(true)', state.context);

    assert.equal(state.streams.length, 1);
    assert.equal(state.calls[1].url, '/api/agents/showcase/rebook/run%201/approval');
    assert.deepEqual(state.calls[1].body, { approved: true, note: 'Fine by the passenger' });
    assert.equal(state.elements.get('approval').style.display, 'none');
});
