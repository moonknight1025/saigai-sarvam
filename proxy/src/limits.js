// Every tunable limit for the Saigai proxy lives here so the numbers can be
// cited in the README and asserted in tests without hunting through the handler.

export const LIMITS = {
  // Audio accepted by /v1/stt. Sarvam's REST STT caps a request at 30 seconds;
  // 30 s of 16 kHz mono 16-bit PCM is ~960 KB, so 5 MB is a generous ceiling that
  // still refuses a whole album.
  maxAudioBytes: 5 * 1024 * 1024,
  // JSON request bodies (TTS and chat) are small by construction.
  maxJsonBytes: 32 * 1024,
  // Bulbul v4 Flash REST accepts 2,500 characters per request.
  maxTtsChars: 2500,
  // Total characters across all chat messages. Keeps a prompt from consuming the
  // 32K context of sarvam-105b-conversations (and the budget) by accident.
  maxPromptChars: 4000,
  // Reply length cap for /v1/chat; simplification needs one short sentence.
  maxOutputTokens: 512,
  // Text accepted by /v1/translate; sentences and short captions only.
  maxTranslateChars: 1000,
  // Per-client burst control, per minute.
  perIpPerMinute: 20,
  // Text accepted by /v1/check (Prism) across source + candidate.
  maxCheckChars: 2000,
  // Prism must say "same meaning" with at least this probability, or the
  // generated text is not used. Sarvam's docs suggest 0.9 for automation.
  checkPassProbability: 0.9,
  // Image or PDF accepted by /v1/doc/parse. A phone photo of one slip, not a book.
  maxDocBytes: 4 * 1024 * 1024,
  // Text returned by /v1/doc/result; a slip, not a document dump.
  maxDocTextChars: 4000,
  // /v1/doc/result waits inside the Worker for the parse job, so the app makes
  // few calls against the per-minute limit: this many status checks, this far apart.
  docStatusPolls: 5,
  docStatusIntervalMs: 3000,
  // Global cap per UTC day. 1,000 credits total is the whole budget, so this
  // leaves headroom for the audio that M2 generates once and bundles.
  dailyTotal: 300,
};

// Chat models the proxy will forward. Anything else is refused so a client
// cannot spend credits on a model we have not evaluated for this app.
export const ALLOWED_MODELS = new Set(['sarvam-105b', 'sarvam-105b-conversations']);

// Token Factory open-weight model used when 105B is overloaded or down. It is
// never chosen by the client: the proxy falls back to it on a 429 or 5xx only,
// so the app keeps working without spending credits on a model it picked itself.
export const FALLBACK_MODEL = 'gemma4';

// Prism model for /v1/check. The questions live in the proxy, not the app, so a
// client cannot spend credits on arbitrary decision prompts.
export const CHECK_MODEL = 'sarvam-prism';

// Document AI model for /v1/doc/parse.
export const DOC_MODEL = 'sarvam-vision-v1';

// Upload types /v1/doc/parse forwards to Sarvam Vision.
export const ALLOWED_DOC_TYPES = new Set(['image/jpeg', 'image/png', 'application/pdf']);

// Language codes with a shipped pack (10 Indian languages + English).
// Others are refused until a pack exists, so a typo cannot spend credits on a
// language we cannot display.
export const ALLOWED_LANGUAGES = new Set([
  'ta-IN',
  'en-IN',
  'hi-IN',
  'kn-IN',
  'te-IN',
  'ml-IN',
  'bn-IN',
  'mr-IN',
  'gu-IN',
  'pa-IN',
  'od-IN',
]);
