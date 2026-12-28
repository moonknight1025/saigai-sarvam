// Request handling for the Saigai proxy.
//
// Design rules this file enforces:
//  - The Sarvam key is read from `env.SARVAM_API_KEY` and is never put in a
//    response body, an error message, or a log line.
//  - If the KV usage binding is missing, requests fail CLOSED (503). A missing
//    binding must not silently disable the daily cap.
//  - Every response is JSON except a successful /v1/tts, which is audio bytes.
//  - Seven Sarvam products are proxied: Bulbul (tts), Saaras (stt), 105B (chat),
//    Token Factory (chat fallback), Mayura Translate (translate), Prism (check)
//    and Document AI / Sarvam Vision (doc).

import {
  ALLOWED_DOC_TYPES,
  ALLOWED_LANGUAGES,
  ALLOWED_MODELS,
  CHECK_MODEL,
  DOC_MODEL,
  FALLBACK_MODEL,
  LIMITS,
} from './limits.js';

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

  const callChat = (chosen) =>
    fetchImpl(`${SARVAM_BASE}/v2/chat/completions`, {
      method: 'POST',
      headers: { [KEY_HEADER]: env.SARVAM_API_KEY, 'content-type': 'application/json' },
      body: JSON.stringify({ model: chosen, messages, max_tokens: cappedTokens }),
    });

  let usedModel = model;
  let fallback = false;
  let upstream;
  try {
    upstream = await callChat(model);
  } catch {
    upstream = undefined; // network failure reaching Sarvam: try the fallback
  }

  // 105B overloaded (429) or down (5xx, unreachable): retry once on an
  // open-weight Token Factory model. A 4xx is a bad request, which the fallback
  // would refuse too, so it is relayed as is.
  if (!upstream || upstream.status === 429 || upstream.status >= 500) {
    try {
      const second = await callChat(FALLBACK_MODEL);
      if (second.ok || !upstream) {
        upstream = second;
        usedModel = FALLBACK_MODEL;
        fallback = true;
      }
    } catch {
      if (!upstream) return fail(502, 'upstream_unreachable');
    }
  }

  if (!upstream.ok) return relayError(upstream);

  const data = await upstream.json();
  return json({
    content: data?.choices?.[0]?.message?.content ?? '',
    model: data?.model ?? usedModel,
    fallback,
  });
}

// Prism questions. They are fixed here so the app can only ask about meaning,
// never send its own decision prompt.
const CHECK_QUESTIONS = {
  rewrite: {
    state: (source, candidate) => ({ original: source, rewrite: candidate }),
    instructions:
      'The rewrite is a simplified version of the original, which a hospital or bank ' +
      'counter clerk said to a Deaf person. Does the rewrite keep the same meaning and ' +
      'every instruction, number, dose, amount, date, time and name of the original, ' +
      'without adding any advice, cause, warning or fact that the original does not contain?',
  },
  chips: {
    state: (source, candidate) => ({ selected_meanings: source, sentence: candidate }),
    instructions:
      'A Deaf person chose the selected meanings to tell a counter clerk something. ' +
      'Does the sentence say only those meanings, as a need or a request, without ' +
      'adding details, greetings or advice, and without claiming that anything cures, ' +
      'prevents, treats or guarantees an outcome?',
  },
};

async function handleCheck(request, env, fetchImpl) {
  const parsed = await readJson(request, LIMITS.maxJsonBytes);
  if (parsed.tooBig) return fail(413, 'body_too_large', `Max ${LIMITS.maxJsonBytes} bytes.`);
  if (parsed.invalid) return fail(400, 'invalid_json');

  const { kind, source, candidate } = parsed.value ?? {};
  const question = Object.hasOwn(CHECK_QUESTIONS, kind) ? CHECK_QUESTIONS[kind] : undefined;
  if (!question) return fail(400, 'kind_not_allowed', Object.keys(CHECK_QUESTIONS).join(', '));
  if (typeof source !== 'string' || source.trim() === '') return fail(400, 'source_required');
  if (typeof candidate !== 'string' || candidate.trim() === '') return fail(400, 'candidate_required');
  if (source.length + candidate.length > LIMITS.maxCheckChars) {
    return fail(413, 'text_too_long', `Max ${LIMITS.maxCheckChars} characters in total.`);
  }

  const upstream = await fetchImpl(`${SARVAM_BASE}/v2/systemone`, {
    method: 'POST',
    headers: { [KEY_HEADER]: env.SARVAM_API_KEY, 'content-type': 'application/json' },
    body: JSON.stringify({
      model: CHECK_MODEL,
      state: question.state(source, candidate),
      questions: {
        same_meaning: { type: 'noul', instructions: question.instructions },
      },
    }),
  });

  if (!upstream.ok) return relayError(upstream);

  const data = await upstream.json();
  const probability = data?.answers?.same_meaning?.noul;
  if (typeof probability !== 'number' || !Number.isFinite(probability)) {
    return fail(502, 'upstream_no_decision');
  }
  return json({
    pass: probability >= LIMITS.checkPassProbability,
    probability,
    threshold: LIMITS.checkPassProbability,
    model: data?.model ?? CHECK_MODEL,
  });
}

// --- Document AI (Sarvam Vision) ---------------------------------------------

const DOC_BASE = `${SARVAM_BASE}/doc-ai/v1/job`;
const JOB_ID = /^[A-Za-z0-9-]{8,64}$/;
const DONE = new Set(['completed', 'partially_completed']);
const FAILED = new Set(['failed', 'rejected']);

async function handleDocParse(request, env, fetchImpl) {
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
  if (file.size > LIMITS.maxDocBytes) {
    return fail(413, 'document_too_large', `Max ${LIMITS.maxDocBytes} bytes.`);
  }
  const type = (file.type || '').split(';')[0].trim().toLowerCase();
  if (!ALLOWED_DOC_TYPES.has(type)) {
    return fail(415, 'document_type_not_allowed', [...ALLOWED_DOC_TYPES].join(', '));
  }

  // Optional: a slip's language is the counter's, not the reader's. Without a
  // hint Sarvam Vision reads it as Indic (its default).
  const language_code = form.get('language_code');
  if (language_code !== null && !ALLOWED_LANGUAGES.has(language_code)) {
    return fail(400, 'language_not_allowed', [...ALLOWED_LANGUAGES].join(', '));
  }

  const upstreamForm = new FormData();
  upstreamForm.set('model', DOC_MODEL);
  if (language_code !== null) upstreamForm.set('language', language_code);
  upstreamForm.set('output_format', 'json');
  upstreamForm.set('file', file, file.name || (type === 'application/pdf' ? 'slip.pdf' : 'slip.jpg'));

  const upstream = await fetchImpl(`${DOC_BASE}/parse`, {
    method: 'POST',
    headers: { [KEY_HEADER]: env.SARVAM_API_KEY },
    body: upstreamForm,
  });

  if (!upstream.ok) return relayError(upstream);

  const data = await upstream.json();
  if (typeof data?.job_id !== 'string' || !JOB_ID.test(data.job_id)) {
    return fail(502, 'upstream_no_job');
  }
  return json({ job_id: data.job_id, status: 'pending' });
}

/**
 * Pulls the readable text out of a Document AI results payload.
 *
 * The results JSON holds text blocks with layout tags and reading order. Rather
 * than depend on one exact nesting, collect every object that carries a string
 * `text`, keep page and reading order when present, and join them in that order.
 * A block that only wraps other blocks is skipped so text is not repeated.
 */
export function extractDocText(results, maxChars = LIMITS.maxDocTextChars) {
  const blocks = [];
  let seen = 0;

  const walk = (node, page) => {
    if (Array.isArray(node)) {
      node.forEach((child) => walk(child, page));
      return;
    }
    if (!node || typeof node !== 'object') return;

    const pageHere = Number.isFinite(node.page_number)
      ? node.page_number
      : Number.isFinite(node.page)
        ? node.page
        : page;

    if (typeof node.text === 'string' && node.text.trim() !== '') {
      const order = [node.reading_order, node.order, node.index].find(Number.isFinite);
      blocks.push({ text: node.text.trim(), page: pageHere ?? 0, order, seq: seen });
      seen += 1;
      return; // a text block's children would repeat its text
    }
    for (const value of Object.values(node)) walk(value, pageHere);
  };

  walk(results, undefined);

  blocks.sort((a, b) =>
    a.page !== b.page
      ? a.page - b.page
      : a.order !== undefined && b.order !== undefined && a.order !== b.order
        ? a.order - b.order
        : a.seq - b.seq,
  );

  const text = blocks.map((block) => block.text).join('\n');
  return text.length > maxChars ? { text: text.slice(0, maxChars), truncated: true } : { text, truncated: false };
}

async function handleDocResult(request, env, fetchImpl, sleep) {
  const parsed = await readJson(request, LIMITS.maxJsonBytes);
  if (parsed.tooBig) return fail(413, 'body_too_large', `Max ${LIMITS.maxJsonBytes} bytes.`);
  if (parsed.invalid) return fail(400, 'invalid_json');

  const { job_id: jobId } = parsed.value ?? {};
  if (typeof jobId !== 'string' || !JOB_ID.test(jobId)) return fail(400, 'job_id_invalid');

  const headers = { [KEY_HEADER]: env.SARVAM_API_KEY };
  let status = 'pending';
  for (let attempt = 0; attempt < LIMITS.docStatusPolls; attempt += 1) {
    if (attempt > 0) await sleep(LIMITS.docStatusIntervalMs);
    const upstream = await fetchImpl(`${DOC_BASE}/${jobId}/status`, { method: 'GET', headers });
    if (!upstream.ok) return relayError(upstream);
    const data = await upstream.json();
    status = typeof data?.status === 'string' ? data.status : 'pending';
    if (DONE.has(status) || FAILED.has(status)) break;
  }

  if (FAILED.has(status)) return json({ status: 'failed' });
  if (!DONE.has(status)) return json({ status: 'pending' });

  const upstream = await fetchImpl(`${DOC_BASE}/${jobId}/results`, { method: 'GET', headers });
  if (!upstream.ok) return relayError(upstream);
  const { text, truncated } = extractDocText(await upstream.json());
  return json({
    status: 'completed',
    partial: status === 'partially_completed',
    truncated,
    text,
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
  // 'auto' lets Mayura detect the source, for text read off a slip whose
  // language the app cannot know. The target must still be a shipped pack.
  if (source_language_code !== 'auto' && !ALLOWED_LANGUAGES.has(source_language_code)) {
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
  '/v1/check': handleCheck,
  '/v1/doc/parse': handleDocParse,
  '/v1/doc/result': handleDocResult,
};

const realSleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

export async function handleRequest(request, env, deps = {}) {
  const fetchImpl = deps.fetchImpl ?? fetch;
  const sleep = deps.sleep ?? realSleep;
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

  return route(request, env, fetchImpl, sleep);
}
