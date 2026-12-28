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
  // Global cap per UTC day. 1,000 credits total is the whole budget, so this
  // leaves headroom for the audio that M2 generates once and bundles.
  dailyTotal: 300,
};

// Chat models the proxy will forward. Anything else is refused so a client
// cannot spend credits on a model we have not evaluated for this app.
export const ALLOWED_MODELS = new Set(['sarvam-105b', 'sarvam-105b-conversations']);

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
