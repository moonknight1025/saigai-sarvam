// Unit tests for the proxy handler. Sarvam is always mocked: no credits are
// spent and no network call is made. Run with `npm test` in proxy/.

import test from 'node:test';
import assert from 'node:assert/strict';

import { handleRequest, consumeQuota } from '../src/handler.js';
import { LIMITS } from '../src/limits.js';

const NOW = 1_700_000_000_000; // fixed clock so minute/day keys are deterministic

function makeEnv(overrides = {}) {
  const store = new Map();
  const env = {
    SARVAM_API_KEY: 'test-key-do-not-leak',
    USAGE: {
      async get(key) {
        return store.has(key) ? store.get(key) : null;
      },
      async put(key, value) {
        store.set(key, String(value));
      },
    },
    ...overrides,
  };
  env.__store = store;
  return env;
}

function recordingFetch(respondWith) {
  const calls = [];
  const impl = async (url, init) => {
    calls.push({ url: String(url), init });
    return respondWith(url, init);
  };
  impl.calls = calls;
  return impl;
}

const audioResponse = (payload = 'MP3-BYTES') =>
  new Response(JSON.stringify({ audios: [btoa(payload)] }), {
    status: 200,
    headers: { 'content-type': 'application/json' },
  });

const req = (path, init = {}) => new Request(`https://proxy.test${path}`, init);

const postJson = (path, body, headers = {}) =>
  req(path, {
    method: 'POST',
    headers: { 'content-type': 'application/json', ...headers },
    body: JSON.stringify(body),
  });

const run = (request, env, deps = {}) =>
  handleRequest(request, env, { now: NOW, fetchImpl: recordingFetch(() => audioResponse()), ...deps });

// --- routing -----------------------------------------------------------------

test('GET /health reports the configured limits', async () => {
  const response = await run(req('/health'), makeEnv());
  assert.equal(response.status, 200);
  const body = await response.json();
  assert.equal(body.ok, true);
  assert.equal(body.limits.dailyTotal, LIMITS.dailyTotal);
  assert.equal(body.limits.perIpPerMinute, 20);
});

test('unknown route is 404 and does not touch quota', async () => {
  const env = makeEnv();
  const response = await run(postJson('/v1/nope', {}), env);
  assert.equal(response.status, 404);
  assert.equal(env.__store.size, 0);
});

test('a missing KV binding fails closed with 503', async () => {
  const env = makeEnv({ USAGE: undefined });
  const response = await run(postJson('/v1/chat', { messages: [{ role: 'user', content: 'hi' }] }), env);
  assert.equal(response.status, 503);
  assert.equal((await response.json()).error, 'usage_binding_missing');
});

test('APP_TOKEN, when configured, is enforced', async () => {
  const env = makeEnv({ APP_TOKEN: 'shared' });
  const denied = await run(postJson('/v1/chat', { messages: [{ role: 'user', content: 'hi' }] }), env);
  assert.equal(denied.status, 401);
  const allowed = await run(
    postJson('/v1/chat', { messages: [{ role: 'user', content: 'hi' }] }, { 'x-app-token': 'shared' }),
    env,
    { fetchImpl: recordingFetch(() => new Response(JSON.stringify({ choices: [{ message: { content: 'ok' } }] }), { status: 200 })) },
  );
  assert.equal(allowed.status, 200);
});

// --- quota -------------------------------------------------------------------

test('the per-minute limit returns 429 with Retry-After', async () => {
  const env = makeEnv();
  const minute = Math.floor(NOW / 60_000);
  env.__store.set(`min:unknown:${minute}`, String(LIMITS.perIpPerMinute));
  const response = await run(postJson('/v1/chat', { messages: [{ role: 'user', content: 'hi' }] }), env);
  assert.equal(response.status, 429);
  assert.equal((await response.json()).error, 'rate_limited');
  assert.ok(Number(response.headers.get('retry-after')) > 0);
});

test('the daily cap refuses work', async () => {
  const env = makeEnv();
  env.__store.set(`day:${new Date(NOW).toISOString().slice(0, 10)}`, String(LIMITS.dailyTotal));
  const response = await run(postJson('/v1/chat', { messages: [{ role: 'user', content: 'hi' }] }), env);
  assert.equal(response.status, 429);
  assert.equal((await response.json()).error, 'daily_cap_reached');
});

test('consumeQuota increments both counters', async () => {
  const env = makeEnv();
  assert.equal((await consumeQuota(env, '1.2.3.4', NOW)).allowed, true);
  const minute = Math.floor(NOW / 60_000);
  const day = new Date(NOW).toISOString().slice(0, 10);
  assert.equal(env.__store.get(`min:1.2.3.4:${minute}`), '1');
  assert.equal(env.__store.get(`day:${day}`), '1');
});

// --- TTS ---------------------------------------------------------------------

test('TTS forwards to Bulbul v4 Flash and returns audio bytes', async () => {
  const fetchImpl = recordingFetch(() => audioResponse('MP3-BYTES'));
  const response = await run(
    postJson('/v1/tts', { text: 'வணக்கம்', language_code: 'ta-IN', speaker: 'ishita' }),
    makeEnv(),
    { fetchImpl },
  );
  assert.equal(response.status, 200);
  assert.equal(response.headers.get('content-type'), 'audio/mpeg');
  assert.equal(await response.text(), 'MP3-BYTES');

  const [call] = fetchImpl.calls;
  assert.equal(call.url, 'https://api.sarvam.ai/text-to-speech');
  const sent = JSON.parse(call.init.body);
  assert.equal(sent.model, 'bulbul:v4-flash');
  assert.equal(sent.language_code, 'ta-IN');
  assert.equal(sent.speaker, 'ishita');
  assert.equal(sent.output_audio_codec, 'mp3');
  assert.equal(call.init.headers['api-subscription-key'], 'test-key-do-not-leak');
});

test('TTS refuses over-long text, missing speaker and unsupported language', async () => {
  const env = makeEnv();
  const tooLong = await run(
    postJson('/v1/tts', { text: 'x'.repeat(LIMITS.maxTtsChars + 1), language_code: 'ta-IN', speaker: 'ishita' }),
    env,
  );
  assert.equal(tooLong.status, 413);

  const noSpeaker = await run(postJson('/v1/tts', { text: 'hi', language_code: 'ta-IN' }), env);
  assert.equal(noSpeaker.status, 400);
  assert.equal((await noSpeaker.json()).error, 'speaker_required');

  const badLang = await run(postJson('/v1/tts', { text: 'hi', language_code: 'fr-FR', speaker: 'ishita' }), env);
  assert.equal(badLang.status, 400);
  assert.equal((await badLang.json()).error, 'language_not_allowed');
});

test('the Sarvam key never appears in a success or error response', async () => {
  const ok = await run(
    postJson('/v1/tts', { text: 'hi', language_code: 'en-IN', speaker: 'ishita' }),
    makeEnv(),
    { fetchImpl: recordingFetch(() => audioResponse()) },
  );
  assert.ok(!(await ok.text()).includes('test-key-do-not-leak'));

  const failed = await run(
    postJson('/v1/chat', { messages: [{ role: 'user', content: 'hi' }] }),
    makeEnv(),
    { fetchImpl: recordingFetch(() => new Response('bad key', { status: 403 })) },
  );
  assert.equal(failed.status, 502);
  const text = await failed.text();
  assert.equal(JSON.parse(text).error, 'upstream_auth_failed');
  assert.ok(!text.includes('test-key-do-not-leak'));
});

// --- STT ---------------------------------------------------------------------

function multipartRequest({ file, language_code = 'ta-IN' }) {
  const form = new FormData();
  if (file) form.set('file', file, 'clip.wav');
  form.set('language_code', language_code);
  return req('/v1/stt', { method: 'POST', body: form });
}

test('STT requires a non-empty file', async () => {
  const response = await run(multipartRequest({}), makeEnv());
  assert.equal(response.status, 400);
  assert.equal((await response.json()).error, 'file_required');
});

test('STT refuses a file over the size limit', async () => {
  const big = new File([new Uint8Array(LIMITS.maxAudioBytes + 1)], 'big.wav');
  const response = await run(multipartRequest({ file: big }), makeEnv());
  assert.equal(response.status, 413);
  assert.equal((await response.json()).error, 'audio_too_large');
});

test('STT forwards saaras:v4 and returns the transcript', async () => {
  const fetchImpl = recordingFetch(
    () => new Response(JSON.stringify({ transcript: 'எனக்கு வலி', language_code: 'ta-IN' }), { status: 200 }),
  );
  const file = new File([new Uint8Array([1, 2, 3, 4])], 'clip.wav');
  const response = await run(multipartRequest({ file }), makeEnv(), { fetchImpl });
  assert.equal(response.status, 200);
  assert.equal((await response.json()).transcript, 'எனக்கு வலி');

  const [call] = fetchImpl.calls;
  assert.equal(call.url, 'https://api.sarvam.ai/speech-to-text');
  const forwarded = call.init.body;
  assert.equal(forwarded.get('model'), 'saaras:v4');
  assert.equal(forwarded.get('mode'), 'transcribe');
  assert.equal(forwarded.get('language_code'), 'ta-IN');
});

// --- chat --------------------------------------------------------------------

test('chat refuses a model outside the allowlist', async () => {
  const response = await run(
    postJson('/v1/chat', { model: 'sarvam-m', messages: [{ role: 'user', content: 'hi' }] }),
    makeEnv(),
  );
  assert.equal(response.status, 400);
  assert.equal((await response.json()).error, 'model_not_allowed');
});

test('chat refuses an oversized prompt', async () => {
  const response = await run(
    postJson('/v1/chat', {
      messages: [{ role: 'user', content: 'x'.repeat(LIMITS.maxPromptChars + 1) }],
    }),
    makeEnv(),
  );
  assert.equal(response.status, 413);
});

test('chat caps max_tokens and returns the reply', async () => {
  const fetchImpl = recordingFetch(
    () => new Response(JSON.stringify({ model: 'sarvam-105b-conversations', choices: [{ message: { content: 'நல்வரவு' } }] }), { status: 200 }),
  );
  const response = await run(
    postJson('/v1/chat', { messages: [{ role: 'user', content: 'greet' }], max_tokens: 99999 }),
    makeEnv(),
    { fetchImpl },
  );
  assert.equal(response.status, 200);
  assert.equal((await response.json()).content, 'நல்வரவு');

  const sent = JSON.parse(fetchImpl.calls[0].init.body);
  assert.equal(sent.max_tokens, LIMITS.maxOutputTokens);
  assert.equal(fetchImpl.calls[0].url, 'https://api.sarvam.ai/v2/chat/completions');
});

test('chat rejects messages with a bad role', async () => {
  const response = await run(
    postJson('/v1/chat', { messages: [{ role: 'tool', content: 'x' }] }),
    makeEnv(),
  );
  assert.equal(response.status, 400);
  assert.equal((await response.json()).error, 'message_invalid');
});

// --- Translate (Mayura) ------------------------------------------------------

const translateResponse = (text = 'வணக்கம்') =>
  new Response(JSON.stringify({ translated_text: text, source_language_code: 'en-IN' }), {
    status: 200,
    headers: { 'content-type': 'application/json' },
  });

test('translate forwards to Mayura and returns the translated text', async () => {
  const fetchImpl = recordingFetch(() => translateResponse('வணக்கம்'));
  const response = await run(
    postJson('/v1/translate', {
      input: 'Hello',
      source_language_code: 'en-IN',
      target_language_code: 'ta-IN',
    }),
    makeEnv(),
    { fetchImpl },
  );
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), {
    translated_text: 'வணக்கம்',
    source_language_code: 'en-IN',
  });

  const [call] = fetchImpl.calls;
  assert.equal(call.url, 'https://api.sarvam.ai/translate');
  const sent = JSON.parse(call.init.body);
  assert.equal(sent.model, 'mayura:v1');
  assert.equal(sent.target_language_code, 'ta-IN');
  assert.equal(call.init.headers['api-subscription-key'], 'test-key-do-not-leak');
});

test('translate accepts the new language codes, refuses others and over-long input', async () => {
  for (const code of ['bn-IN', 'mr-IN', 'gu-IN', 'pa-IN', 'od-IN']) {
    const ok = await run(
      postJson('/v1/translate', { input: 'hi', source_language_code: 'en-IN', target_language_code: code }),
      makeEnv(),
      { fetchImpl: recordingFetch(() => translateResponse()) },
    );
    assert.equal(ok.status, 200, code);
  }
  const badSource = await run(
    postJson('/v1/translate', { input: 'hi', source_language_code: 'fr-FR', target_language_code: 'ta-IN' }),
    makeEnv(),
  );
  assert.equal(badSource.status, 400);
  assert.equal((await badSource.json()).error, 'language_not_allowed');

  const badTarget = await run(
    postJson('/v1/translate', { input: 'hi', source_language_code: 'en-IN', target_language_code: 'fr-FR' }),
    makeEnv(),
  );
  assert.equal(badTarget.status, 400);

  const tooLong = await run(
    postJson('/v1/translate', {
      input: 'x'.repeat(LIMITS.maxTranslateChars + 1),
      source_language_code: 'en-IN',
      target_language_code: 'ta-IN',
    }),
    makeEnv(),
  );
  assert.equal(tooLong.status, 413);

  const missing = await run(
    postJson('/v1/translate', { source_language_code: 'en-IN', target_language_code: 'ta-IN' }),
    makeEnv(),
  );
  assert.equal(missing.status, 400);
  assert.equal((await missing.json()).error, 'input_required');
});

test('translate upstream failure is relayed without leaking the key', async () => {
  const failed = await run(
    postJson('/v1/translate', { input: 'hi', source_language_code: 'en-IN', target_language_code: 'ta-IN' }),
    makeEnv(),
    { fetchImpl: recordingFetch(() => new Response('bad key', { status: 403 })) },
  );
  assert.equal(failed.status, 502);
  const text = await failed.text();
  assert.ok(!text.includes('test-key-do-not-leak'));
});

// --- chat fallback (Token Factory) -------------------------------------------

const chatOk = (model, content) =>
  new Response(JSON.stringify({ model, choices: [{ message: { content } }] }), { status: 200 });

test('chat falls back to the Token Factory model when 105B is overloaded', async () => {
  const fetchImpl = recordingFetch((url, init) => {
    const { model } = JSON.parse(init.body);
    return model === 'gemma4'
      ? chatOk('gemma4', 'I need medicine for the pain.')
      : new Response(JSON.stringify({ message: 'busy' }), { status: 503 });
  });
  const response = await run(
    postJson('/v1/chat', { messages: [{ role: 'user', content: 'pain, medicine' }] }),
    makeEnv(),
    { fetchImpl },
  );
  assert.equal(response.status, 200);
  const body = await response.json();
  assert.equal(body.content, 'I need medicine for the pain.');
  assert.equal(body.model, 'gemma4');
  assert.equal(body.fallback, true);
  assert.deepEqual(
    fetchImpl.calls.map((call) => JSON.parse(call.init.body).model),
    ['sarvam-105b-conversations', 'gemma4'],
  );
});

test('chat falls back when 105B cannot be reached at all', async () => {
  const fetchImpl = recordingFetch((url, init) => {
    if (JSON.parse(init.body).model !== 'gemma4') throw new TypeError('network down');
    return chatOk('gemma4', 'ok');
  });
  const response = await run(
    postJson('/v1/chat', { messages: [{ role: 'user', content: 'hi' }] }),
    makeEnv(),
    { fetchImpl },
  );
  assert.equal(response.status, 200);
  assert.equal((await response.json()).fallback, true);
});

test('chat does not fall back on a 4xx, and reports no fallback on success', async () => {
  const bad = recordingFetch(() => new Response(JSON.stringify({ message: 'bad' }), { status: 400 }));
  const refused = await run(
    postJson('/v1/chat', { messages: [{ role: 'user', content: 'hi' }] }),
    makeEnv(),
    { fetchImpl: bad },
  );
  assert.equal(refused.status, 400);
  assert.equal(bad.calls.length, 1);

  const good = recordingFetch(() => chatOk('sarvam-105b-conversations', 'hello'));
  const ok = await run(
    postJson('/v1/chat', { messages: [{ role: 'user', content: 'hi' }] }),
    makeEnv(),
    { fetchImpl: good },
  );
  assert.equal((await ok.json()).fallback, false);
  assert.equal(good.calls.length, 1);
});

test('chat relays the first error when the fallback fails too, without the key', async () => {
  const fetchImpl = recordingFetch(
    () => new Response(JSON.stringify({ message: 'down' }), { status: 500 }),
  );
  const response = await run(
    postJson('/v1/chat', { messages: [{ role: 'user', content: 'hi' }] }),
    makeEnv(),
    { fetchImpl },
  );
  assert.equal(response.status, 502);
  assert.equal(fetchImpl.calls.length, 2);
  assert.ok(!(await response.text()).includes('test-key-do-not-leak'));
});

test('a client cannot pick the fallback model directly', async () => {
  const response = await run(
    postJson('/v1/chat', { model: 'gemma4', messages: [{ role: 'user', content: 'hi' }] }),
    makeEnv(),
  );
  assert.equal(response.status, 400);
  assert.equal((await response.json()).error, 'model_not_allowed');
});

// --- check (Prism) ------------------------------------------------------------

const prismAnswer = (noul) =>
  new Response(
    JSON.stringify({ model: 'sarvam-prism', answers: { same_meaning: { type: 'noul', noul } } }),
    { status: 200 },
  );

test('check asks Prism one yes/no question and passes above the threshold', async () => {
  const fetchImpl = recordingFetch(() => prismAnswer(0.97));
  const response = await run(
    postJson('/v1/check', {
      kind: 'rewrite',
      source: 'Take 500 mg twice a day after food.',
      candidate: 'Take 500 mg two times a day, after eating.',
    }),
    makeEnv(),
    { fetchImpl },
  );
  assert.equal(response.status, 200);
  const body = await response.json();
  assert.equal(body.pass, true);
  assert.equal(body.probability, 0.97);
  assert.equal(body.threshold, LIMITS.checkPassProbability);

  const [call] = fetchImpl.calls;
  assert.equal(call.url, 'https://api.sarvam.ai/v2/systemone');
  const sent = JSON.parse(call.init.body);
  assert.equal(sent.model, 'sarvam-prism');
  assert.deepEqual(sent.state, {
    original: 'Take 500 mg twice a day after food.',
    rewrite: 'Take 500 mg two times a day, after eating.',
  });
  assert.equal(sent.questions.same_meaning.type, 'noul');
  assert.equal(Object.keys(sent.questions).length, 1);
  assert.equal('temperature' in sent, false); // Prism refuses it with 422
});

test('check fails below the threshold', async () => {
  const fetchImpl = recordingFetch(() => prismAnswer(0.41));
  const response = await run(
    postJson('/v1/check', {
      kind: 'rewrite',
      source: 'Take this after food.',
      candidate: 'Take this before food.',
    }),
    makeEnv(),
    { fetchImpl },
  );
  const body = await response.json();
  assert.equal(body.pass, false);
});

test('check uses the word-chip question for kind chips', async () => {
  const fetchImpl = recordingFetch(() => prismAnswer(0.95));
  await run(
    postJson('/v1/check', { kind: 'chips', source: 'PAIN, MEDICINE', candidate: 'I need medicine for the pain.' }),
    makeEnv(),
    { fetchImpl },
  );
  const sent = JSON.parse(fetchImpl.calls[0].init.body);
  assert.deepEqual(sent.state, { selected_meanings: 'PAIN, MEDICINE', sentence: 'I need medicine for the pain.' });
  assert.match(sent.questions.same_meaning.instructions, /cures, prevents, treats/);
});

test('check refuses unknown kinds, blanks and over-long text without calling Sarvam', async () => {
  const fetchImpl = recordingFetch(() => prismAnswer(1));
  const cases = [
    [{ kind: 'anything', source: 'a', candidate: 'b' }, 'kind_not_allowed'],
    [{ kind: '__proto__', source: 'a', candidate: 'b' }, 'kind_not_allowed'],
    [{ kind: 'rewrite', source: ' ', candidate: 'b' }, 'source_required'],
    [{ kind: 'rewrite', source: 'a', candidate: '' }, 'candidate_required'],
    [{ kind: 'rewrite', source: 'x'.repeat(LIMITS.maxCheckChars), candidate: 'y' }, 'text_too_long'],
  ];
  for (const [payload, error] of cases) {
    const response = await run(postJson('/v1/check', payload), makeEnv(), { fetchImpl });
    assert.equal((await response.json()).error, error);
  }
  assert.equal(fetchImpl.calls.length, 0);
});

test('check reports a missing decision as an upstream failure, not a pass', async () => {
  const fetchImpl = recordingFetch(() => new Response(JSON.stringify({ answers: {} }), { status: 200 }));
  const response = await run(
    postJson('/v1/check', { kind: 'rewrite', source: 'a', candidate: 'b' }),
    makeEnv(),
    { fetchImpl },
  );
  assert.equal(response.status, 502);
  assert.equal((await response.json()).error, 'upstream_no_decision');
});

// --- Document AI (Sarvam Vision) ------------------------------------------------

function docRequest({ file, language_code = 'ta-IN' }) {
  const form = new FormData();
  if (file) form.set('file', file);
  form.set('language_code', language_code);
  return req('/v1/doc/parse', { method: 'POST', body: form });
}

const JOB = '019ff577-91b7-7dde-b128-c5f418d06881';

test('doc parse forwards an image to Sarvam Vision and returns the job id', async () => {
  const fetchImpl = recordingFetch(
    () => new Response(JSON.stringify({ job_id: JOB, status: 'pending', run_id: 'r' }), { status: 201 }),
  );
  const file = new File([new Uint8Array([0xff, 0xd8, 0xff])], 'slip.jpg', { type: 'image/jpeg' });
  const response = await run(docRequest({ file }), makeEnv(), { fetchImpl });
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { job_id: JOB, status: 'pending' });

  const [call] = fetchImpl.calls;
  assert.equal(call.url, 'https://api.sarvam.ai/doc-ai/v1/job/parse');
  assert.equal(call.init.body.get('model'), 'sarvam-vision-v1');
  assert.equal(call.init.body.get('language'), 'ta-IN');
  assert.equal(call.init.body.get('output_format'), 'json');
});

test('doc parse refuses missing, oversized and wrong-type files', async () => {
  const fetchImpl = recordingFetch(() => new Response('{}', { status: 201 }));
  const missing = await run(docRequest({}), makeEnv(), { fetchImpl });
  assert.equal((await missing.json()).error, 'file_required');

  const big = new File([new Uint8Array(LIMITS.maxDocBytes + 1)], 'big.jpg', { type: 'image/jpeg' });
  const tooBig = await run(docRequest({ file: big }), makeEnv(), { fetchImpl });
  assert.equal(tooBig.status, 413);

  const exe = new File([new Uint8Array([1])], 'x.exe', { type: 'application/octet-stream' });
  const wrong = await run(docRequest({ file: exe }), makeEnv(), { fetchImpl });
  assert.equal(wrong.status, 415);

  const jpg = new File([new Uint8Array([1])], 'x.jpg', { type: 'image/jpeg' });
  const lang = await run(docRequest({ file: jpg, language_code: 'xx-IN' }), makeEnv(), { fetchImpl });
  assert.equal((await lang.json()).error, 'language_not_allowed');

  assert.equal(fetchImpl.calls.length, 0);
});

test('doc result waits for the job, then returns its text in reading order', async () => {
  let statusCalls = 0;
  const fetchImpl = recordingFetch((url) => {
    if (String(url).endsWith('/status')) {
      statusCalls += 1;
      return new Response(JSON.stringify({ status: statusCalls < 3 ? 'running' : 'completed' }), { status: 200 });
    }
    return new Response(
      JSON.stringify({
        pages: [
          {
            page_number: 1,
            blocks: [
              { text: 'Paracetamol 500 mg', reading_order: 2, layout_tag: 'paragraph' },
              { text: 'Dr. R. Kumar', reading_order: 1, layout_tag: 'header' },
              { text: '   ', reading_order: 3 },
            ],
          },
        ],
      }),
      { status: 200 },
    );
  });
  const sleeps = [];
  const response = await run(postJson('/v1/doc/result', { job_id: JOB }), makeEnv(), {
    fetchImpl,
    sleep: async (ms) => sleeps.push(ms),
  });
  assert.equal(response.status, 200);
  const body = await response.json();
  assert.equal(body.status, 'completed');
  assert.equal(body.text, 'Dr. R. Kumar\nParacetamol 500 mg');
  assert.equal(body.partial, false);
  assert.equal(statusCalls, 3);
  assert.deepEqual(sleeps, [LIMITS.docStatusIntervalMs, LIMITS.docStatusIntervalMs]);
  assert.equal(fetchImpl.calls.at(-1).url, `https://api.sarvam.ai/doc-ai/v1/job/${JOB}/results`);
});

test('doc result says pending after the poll budget and failed for a failed job', async () => {
  const pending = recordingFetch(() => new Response(JSON.stringify({ status: 'running' }), { status: 200 }));
  const waiting = await run(postJson('/v1/doc/result', { job_id: JOB }), makeEnv(), {
    fetchImpl: pending,
    sleep: async () => {},
  });
  assert.deepEqual(await waiting.json(), { status: 'pending' });
  assert.equal(pending.calls.length, LIMITS.docStatusPolls);

  const failed = recordingFetch(() => new Response(JSON.stringify({ status: 'rejected' }), { status: 200 }));
  const dead = await run(postJson('/v1/doc/result', { job_id: JOB }), makeEnv(), {
    fetchImpl: failed,
    sleep: async () => {},
  });
  assert.deepEqual(await dead.json(), { status: 'failed' });
});

test('doc result refuses a job id that could change the upstream path', async () => {
  const fetchImpl = recordingFetch(() => new Response('{}', { status: 200 }));
  for (const job_id of ['../../v2/chat', 'abc', 'a/b/c/d/e/f/g/h', 42]) {
    const response = await run(postJson('/v1/doc/result', { job_id }), makeEnv(), { fetchImpl });
    assert.equal((await response.json()).error, 'job_id_invalid');
  }
  assert.equal(fetchImpl.calls.length, 0);
});

test('extractDocText does not repeat nested text and caps the length', async () => {
  const { extractDocText } = await import('../src/handler.js');
  const nested = { sections: [{ text: 'Account 1234', children: [{ text: 'Account 1234' }] }, { text: 'Balance' }] };
  assert.equal(extractDocText(nested).text, 'Account 1234\nBalance');

  const long = extractDocText({ text: 'x'.repeat(50) }, 10);
  assert.equal(long.text.length, 10);
  assert.equal(long.truncated, true);
});

test('translate accepts auto source detection but never an auto target', async () => {
  const fetchImpl = recordingFetch(
    () => new Response(JSON.stringify({ translated_text: 'காலை 1 மாத்திரை', source_language_code: 'en-IN' }), { status: 200 }),
  );
  const ok = await run(
    postJson('/v1/translate', { input: '1 tablet in the morning', source_language_code: 'auto', target_language_code: 'ta-IN' }),
    makeEnv(),
    { fetchImpl },
  );
  assert.equal(ok.status, 200);
  assert.equal(JSON.parse(fetchImpl.calls[0].init.body).source_language_code, 'auto');

  const bad = await run(
    postJson('/v1/translate', { input: 'x', source_language_code: 'en-IN', target_language_code: 'auto' }),
    makeEnv(),
    { fetchImpl },
  );
  assert.equal((await bad.json()).error, 'language_not_allowed');
});

test('doc parse without a language hint leaves Sarvam Vision on its default', async () => {
  const fetchImpl = recordingFetch(
    () => new Response(JSON.stringify({ job_id: JOB, status: 'pending' }), { status: 201 }),
  );
  const form = new FormData();
  form.set('file', new File([new Uint8Array([1])], 'slip.png', { type: 'image/png' }));
  const response = await run(req('/v1/doc/parse', { method: 'POST', body: form }), makeEnv(), { fetchImpl });
  assert.equal(response.status, 200);
  assert.equal(fetchImpl.calls[0].init.body.get('language'), null);
});
