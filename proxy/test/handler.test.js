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
