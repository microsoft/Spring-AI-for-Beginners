const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

// Streams the given SSE chunks through callPatternStreaming and resolves with the
// raw text the page has accumulated once it reports the stream as complete.
function streamThroughPage(chunks) {
    const elements = new Map();
    const element = id => {
        if (!elements.has(id)) elements.set(id, { style: {}, innerHTML: '', textContent: '', disabled: false });
        return elements.get(id);
    };
    let clock = 0;
    const context = vm.createContext({
        document: { getElementById: element },
        TextDecoder,
        setTimeout,
        requestAnimationFrame: callback => setTimeout(() => callback(clock += 20), 0),
        fetch: async () => {
            const queue = chunks.map(chunk => new TextEncoder().encode(chunk));
            return {
                ok: true,
                body: {
                    getReader: () => ({
                        read: async () => (queue.length ? { done: false, value: queue.shift() } : { done: true })
                    })
                }
            };
        }
    });
    vm.runInContext(fs.readFileSync(path.resolve(__dirname, '../../main/resources/static/js/pattern-demo.js'), 'utf8'), context);
    vm.runInContext('callPatternStreaming("focused", { problem: "example" })', context);
    return new Promise((resolve, reject) => {
        const deadline = Date.now() + 2000;
        (function waitForCompletion() {
            if (element('stream-status').textContent.startsWith('Complete')) {
                resolve(vm.runInContext('lastRawResponse', context));
            } else if (Date.now() > deadline) {
                reject(new Error('Stream did not complete: ' + element('stream-status').textContent));
            } else {
                setTimeout(waitForCompletion, 5);
            }
        })();
    });
}

test('tokens keep their own leading space after the SSE field separator is dropped', async () => {
    // Spring writes "data: <token>", so the token " world" arrives as "data:  world".
    const text = await streamThroughPage(['data: Hello\n\ndata:  world\n\n', 'data: !\n\n']);
    assert.equal(text, 'Hello world!');
});
