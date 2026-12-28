// Request handling for the Saigai proxy.
//
// Design rules this file enforces:
//  - The Sarvam key is read from `env.SARVAM_API_KEY` and is never put in a
//    response body, an error message, or a log line.
//  - If the KV usage binding is missing, requests fail CLOSED (503). A missing
//    binding must not silently disable the daily cap.
//  - Every response is JSON except a successful /v1/tts, which is audio bytes.
//  - Four Sarvam products are proxied: Bulbul (tts), Saaras (stt), 105B (chat),
//    Mayura Translate (translate).

import { ALLOWED_LANGUAGES, ALLOWED_MODELS, LIMITS } from './limits.js';

const SARVAM_BASE = 'https://api.sarvam.ai';
const KEY_HEADER = 'api-subscription-key';

const json = (body, status = 200, headers = {}) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { 'content-type': 'application/json; charset=utf-8', ...headers },
  });

const fail = (status, error, detail) =>
  json(detail === undefined ? { error } : { error, detail }, status);

async function readJson(request, maxBytes) {
  const text = await request.text();
  if (text.length > maxBytes) return { tooBig: true };
  try {
    return { value: JSON.parse(text) };
  } catch {
    return { invalid: true };
  }
}

/**
 * Count one request against the per-client minute bucket and the global daily
 * cap. Returns { allowed: false, status, error } when the request is refused.
 *
 * KV is eventually consistent, so these counters are approximate under
 * concurrency. That is documented rather than papered over.
 */
export async function consumeQuota(env, clientId, nowMs) {
  if (!env.USAGE) {
    return { allowed: false, status: 503, error: 'usage_binding_missing' };
  }

  const minute = Math.floor(nowMs / 60_000);
  const day = new Date(nowMs).toISOString().slice(0, 10);
  const minuteKey = `min:${clientId}:${minute}`;
  const dayKey = `day:${day}`;

  const [minuteRaw, dayRaw] = await Promise.all([
    env.USAGE.get(minuteKey),
    env.USAGE.get(dayKey),
  ]);
  const minuteCount = Number(minuteRaw ?? 0);
  const dayCount = Number(dayRaw ?? 0);

  if (dayCount >= LIMITS.dailyTotal) {
    return {
      allowed: false,
      status: 429,
      error: 'daily_cap_reached',
      detail: `Daily cap of ${LIMITS.dailyTotal} requests reached (resets 00:00 UTC).`,
    };
  }
  if (minuteCount >= LIMITS.perIpPerMinute) {
    return {
      allowed: false,
      status: 429,
      error: 'rate_limited',
      retryAfter: 60 - Math.floor((nowMs % 60_000) / 1000),
      detail: `Limit is ${LIMITS.perIpPerMinute} requests per minute per client.`,
    };
  }

  await Promise.all([
    env.USAGE.put(minuteKey, String(minuteCount + 1), { expirationTtl: 120 }),
    env.USAGE.put(dayKey, String(dayCount + 1), { expirationTtl: 172_800 }),
  ]);

  return { allowed: true };
}

/**
 * Forward a Sarvam failure without leaking credentials. Upstream auth problems
 * become a generic 502: the app has no business seeing our key's status.
 */
async function relayError(upstream) {
  if (upstream.status === 401 || upstream.status === 403) {
    return fail(502, 'upstream_auth_failed');
  }
  const text = await upstream.text();
  let body;
  try {
    body = JSON.parse(text);
  } catch {
    body = { error: 'upstream_error' };
  }
  const status = upstream.status === 429 ? 429 : upstream.status >= 500 ? 502 : 400;
  return json(body, status);
}

function decodeBase64(b64) {
  const binary = atob(b64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) bytes[i] = binary.charCodeAt(i);
  return bytes;
}

async function handleTts(request, env, fetchImpl) {
  const parsed = await readJson(request, LIMITS.maxJsonBytes);
  if (parsed.tooBig) return fail(413, 'body_too_large', `Max ${LIMITS.maxJsonBytes} bytes.`);
  if (parsed.invalid) return fail(400, 'invalid_json');

  const { text, language_code, speaker } = parsed.value ?? {};
  if (typeof text !== 'string' || text.trim() === '') return fail(400, 'text_required');
  if (text.length > LIMITS.maxTtsChars) {
    return fail(413, 'text_too_long', `Bulbul accepts at most ${LIMITS.maxTtsChars} characters.`);
  }
  if (!ALLOWED_LANGUAGES.has(language_code)) {
    return fail(400, 'language_not_allowed', [...ALLOWED_LANGUAGES].join(', '));
  }
  if (typeof speaker !== 'string' || speaker.trim() === '') {
    // Sarvam docs: always pass `speaker` explicitly; the API default depends on
    // the model and is not guaranteed to be a voice we chose.
    return fail(400, 'speaker_required');
  }

  const upstream = await fetchImpl(`${SARVAM_BASE}/text-to-speech`, {
    method: 'POST',
    headers: { [KEY_HEADER]: env.SARVAM_API_KEY, 'content-type': 'application/json' },
    body: JSON.stringify({
      model: 'bulbul:v4-flash',
      text,
      language_code,
      speaker,
      output_audio_codec: 'mp3',
    }),
  });

  if (!upstream.ok) return relayError(upstream);

  const data = await upstream.json();
  const audio = Array.isArray(data?.audios) ? data.audios[0] : undefined;
  if (typeof audio !== 'string') return fail(502, 'upstream_no_audio');

  return new Response(decodeBase64(audio), {
    status: 200,
    headers: { 'content-type': 'audio/mpeg', 'cache-control': 'no-store' },
  });
}

async function handleStt(request, env, fetchImpl) {
  const contentType = request.headers.get('content-type') ?? '';
  if (!contentType.includes('multipart/form-data')) return fail(415, 'expected_multipart');

  let form;
  try {
    form = await request.formData();
  } catch {
    return fail(400, 'invalid_multipart');
  }

  const file = form.get('file');
  if (!(file instanceof File) || file.size === 0) return fail(400, 'file_required');
  if (file.size > LIMITS.maxAudioBytes) {
    return fail(413, 'audio_too_large', `Max ${LIMITS.maxAudioBytes} bytes.`);
  }

  const language_code = form.get('language_code');
  if (!ALLOWED_LANGUAGES.has(language_code)) {
    return fail(400, 'language_not_allowed', [...ALLOWED_LANGUAGES].join(', '));
  }

  const upstreamForm = new FormData();
  upstreamForm.set('model', 'saaras:v4');
  upstreamForm.set('mode', 'transcribe');
  upstreamForm.set('language_code', language_code);
  upstreamForm.set('file', file, file.name || 'audio.wav');

  const upstream = await fetchImpl(`${SARVAM_BASE}/speech-to-text`, {
    method: 'POST',
    headers: { [KEY_HEADER]: env.SARVAM_API_KEY },
    body: upstreamForm,
  });

  if (!upstream.ok) return relayError(upstream);

  const data = await upstream.json();
  return json({
    transcript: typeof data?.transcript === 'string' ? data.transcript : '',
    language_code: data?.language_code ?? language_code,
  });
}

async function handleChat(request, env, fetchImpl) {
  const parsed = await readJson(request, LIMITS.maxJsonBytes);
  if (parsed.tooBig) return fail(413, 'body_too_large', `Max ${LIMITS.maxJsonBytes} bytes.`);
  if (parsed.invalid) return fail(400, 'invalid_json');

  const { messages, model = 'sarvam-105b-conversations', max_tokens: maxTokens } = parsed.value ?? {};

  if (!ALLOWED_MODELS.has(model)) {
    return fail(400, 'model_not_allowed', [...ALLOWED_MODELS].join(', '));
  }
  if (!Array.isArray(messages) || messages.length === 0 || messages.length > 20) {
    return fail(400, 'messages_invalid', 'Send 1-20 messages.');
  }

  let characters = 0;
  for (const message of messages) {
    if (!message || typeof message.content !== 'string') return fail(400, 'message_invalid');
    if (!['user', 'system', 'assistant'].includes(message.role)) {
      return fail(400, 'message_invalid', 'role must be user, system or assistant.');
    }
    characters += message.content.length;
  }
  if (characters > LIMITS.maxPromptChars) {
    return fail(413, 'prompt_too_long', `Max ${LIMITS.maxPromptChars} characters across messages.`);
  }

  const requested = Number.isFinite(maxTokens) ? Math.floor(maxTokens) : LIMITS.maxOutputTokens;
  const cappedTokens = Math.max(1, Math.min(requested, LIMITS.maxOutputTokens));

  const upstream = await fetchImpl(`${SARVAM_BASE}/v2/chat/completions`, {
    method: 'POST',
    headers: { [KEY_HEADER]: env.SARVAM_API_KEY, 'content-type': 'application/json' },
    body: JSON.stringify({ model, messages, max_tokens: cappedTokens }),
  });

  if (!upstream.ok) return relayError(upstream);

  const data = await upstream.json();
  return json({
    content: data?.choices?.[0]?.message?.content ?? '',
    model: data?.model ?? model,
  });
}


async function handleTranslate(request, env, fetchImpl) {
  const parsed = await readJson(request, LIMITS.maxJsonBytes);
  if (parsed.tooBig) return fail(413, 'body_too_large', `Max ${LIMITS.maxJsonBytes} bytes.`);
  if (parsed.invalid) return fail(400, 'invalid_json');

  const { input, source_language_code, target_language_code } = parsed.value ?? {};
  if (typeof input !== 'string' || input.trim() === '') return fail(400, 'input_required');
  if (input.length > LIMITS.maxTranslateChars) {
    return fail(413, 'text_too_long', `Translate accepts at most ${LIMITS.maxTranslateChars} characters.`);
  }
  if (!ALLOWED_LANGUAGES.has(source_language_code)) {
    return fail(400, 'language_not_allowed', [...ALLOWED_LANGUAGES].join(', '));
  }
  if (!ALLOWED_LANGUAGES.has(target_language_code)) {
    return fail(400, 'language_not_allowed', [...ALLOWED_LANGUAGES].join(', '));
  }

  const upstream = await fetchImpl(`${SARVAM_BASE}/translate`, {
    method: 'POST',
    headers: { [KEY_HEADER]: env.SARVAM_API_KEY, 'content-type': 'application/json' },
    body: JSON.stringify({
      input,
      source_language_code,
      target_language_code,
      model: 'mayura:v1',
    }),
  });

  if (!upstream.ok) return relayError(upstream);

  const data = await upstream.json();
  if (typeof data?.translated_text !== 'string') return fail(502, 'upstream_no_translation');
  return json({
    translated_text: data.translated_text,
    source_language_code: data.source_language_code ?? source_language_code,
  });
}

const ROUTES = {
  '/v1/tts': handleTts,
  '/v1/stt': handleStt,
  '/v1/chat': handleChat,
  '/v1/translate': handleTranslate,
};

export async function handleRequest(request, env, deps = {}) {
  const fetchImpl = deps.fetchImpl ?? fetch;
  const now = deps.now ?? Date.now();
  const { pathname } = new URL(request.url);

  if (pathname === '/health') {
    if (request.method !== 'GET') return fail(405, 'method_not_allowed');
    return json({ ok: true, limits: LIMITS });
  }

  const route = ROUTES[pathname];
  if (!route) return fail(404, 'not_found');
  if (request.method !== 'POST') return fail(405, 'method_not_allowed');

  // Optional shared token. It ships inside the APK, so it is NOT a secret: it
  // only deters casual use of the endpoint. The real protection is the quota.
  if (env.APP_TOKEN) {
    if (request.headers.get('x-app-token') !== env.APP_TOKEN) return fail(401, 'unauthorized');
  }

  const clientId = request.headers.get('cf-connecting-ip') ?? 'unknown';
  const quota = await consumeQuota(env, clientId, now);
  if (!quota.allowed) {
    const headers = quota.retryAfter ? { 'retry-after': String(quota.retryAfter) } : {};
    return json({ error: quota.error, detail: quota.detail }, quota.status, headers);
  }

  return route(request, env, fetchImpl);
}
