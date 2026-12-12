import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import express from "express";
import twilio from "twilio";
import { GoogleGenAI, Type } from "@google/genai";

const PORT = Number(process.env.PORT || 8080);
const GEMINI_API_KEY = process.env.GEMINI_API_KEY || "";
const QUIETRELAY_SYNC_KEY = process.env.QUIETRELAY_SYNC_KEY || "";
const TWILIO_AUTH_TOKEN = process.env.TWILIO_AUTH_TOKEN || "";

const ai = GEMINI_API_KEY ? new GoogleGenAI({ apiKey: GEMINI_API_KEY }) : null;

const DATA_DIR = path.resolve("./data");
const STATE_FILE = path.join(DATA_DIR, "state.json");

const defaultConfig = {
  isBusyShieldActive: true,
  activeMode: "In a Meeting",
  customContextNote: "I am currently busy and cannot pick up right now.",
  returnTimeLabel: "in about 30 minutes",
  preferredLanguage: "Hindi",
  languageBcp47: "hi-IN",
  languageInstruction: "Speak strictly in natural, polite Hindi.",
  replyTone: "Warm",
  replyToneInstruction: "Friendly, polite, and concise.",
  updatedAt: Date.now()
};

function loadState() {
  try {
    if (fs.existsSync(STATE_FILE)) {
      const parsed = JSON.parse(fs.readFileSync(STATE_FILE, "utf8"));
      return {
        config: { ...defaultConfig, ...(parsed.config || {}) },
        calls: Array.isArray(parsed.calls) ? parsed.calls.slice(0, 100) : []
      };
    }
  } catch (err) {
    console.warn("Could not read persisted state; starting fresh:", err.message);
  }
  return { config: { ...defaultConfig }, calls: [] };
}

function saveState(state) {
  try {
    fs.mkdirSync(DATA_DIR, { recursive: true });
    fs.writeFileSync(STATE_FILE, JSON.stringify(state, null, 2), "utf8");
  } catch (err) {
    console.warn("Could not persist state:", err.message);
  }
}

const state = loadState();
const activeCallSessions = new Map(); // CallSid -> { callerNumber, transcript: [] }

function escapeXml(text) {
  return String(text || "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&apos;");
}

function pickTwilioVoice(bcp47) {
  const map = {
    "hi-IN": { voice: "Google.hi-IN-Standard-A", language: "hi-IN" },
    "en-US": { voice: "Google.en-US-Standard-C", language: "en-US" },
    "bn-IN": { voice: "Google.bn-IN-Standard-A", language: "bn-IN" },
    "ta-IN": { voice: "Google.ta-IN-Standard-A", language: "ta-IN" },
    "te-IN": { voice: "Google.te-IN-Standard-A", language: "te-IN" },
    "es-ES": { voice: "Google.es-ES-Standard-A", language: "es-ES" },
    "fr-FR": { voice: "Google.fr-FR-Standard-A", language: "fr-FR" },
    "de-DE": { voice: "Google.de-DE-Standard-A", language: "de-DE" },
    "ar-SA": { voice: "Google.ar-XA-Standard-A", language: "ar-SA" },
    "pt-BR": { voice: "Google.pt-BR-Standard-A", language: "pt-BR" },
    "ja-JP": { voice: "Google.ja-JP-Standard-A", language: "ja-JP" }
  };
  return map[bcp47] || { voice: "Google.en-US-Standard-C", language: "en-US" };
}

function requireSyncKey(req, res, next) {
  if (!QUIETRELAY_SYNC_KEY) return next();
  const provided = String(req.header("x-quietrelay-key") || "");
  const expected = Buffer.from(QUIETRELAY_SYNC_KEY);
  const actual = Buffer.from(provided);
  if (expected.length !== actual.length || !crypto.timingSafeEqual(expected, actual)) {
    return res.status(401).json({ error: "Invalid QuietRelay sync key" });
  }
  return next();
}

function maybeValidateTwilio(req, res, next) {
  if (!TWILIO_AUTH_TOKEN) return next();
  return twilio.webhook({ validate: true })(req, res, next);
}

const receptionistResponseSchema = {
  type: Type.OBJECT,
  properties: {
    aiSpokenReply: { type: Type.STRING },
    callPurpose: { type: Type.STRING },
    notificationHeadline: { type: Type.STRING },
    intentCategory: {
      type: Type.STRING,
      enum: ["URGENT", "SCHEDULING", "WORK", "DELIVERY", "PERSONAL", "SPAM", "FOLLOW_UP"]
    },
    urgencyScore: { type: Type.INTEGER },
    shouldEscalate: { type: Type.BOOLEAN },
    conversationComplete: { type: Type.BOOLEAN }
  },
  required: [
    "aiSpokenReply",
    "callPurpose",
    "notificationHeadline",
    "intentCategory",
    "urgencyScore",
    "shouldEscalate",
    "conversationComplete"
  ]
};

async function runGeminiTurn({ callerNumber, transcript, latestCallerSpeech }) {
  if (!ai) {
    throw new Error("GEMINI_API_KEY is not configured on the server.");
  }

  const cfg = state.config;
  const historyText =
    transcript.length === 0
      ? "(Call just connected — greet the caller and ask who is calling and why.)"
      : transcript.map((t) => `${t.isAi ? "AI" : "Caller"}: ${t.text}`).join("\n");

  const prompt = `
You are QuietRelay AI Call Receptionist answering a live forwarded phone call on the phone owner's behalf.
Speak naturally and politely in 1-2 short spoken sentences (no markdown, no emojis, no quotes).

Owner's Current Status:
- Busy Mode: ${cfg.activeMode}
- Context: "${cfg.customContextNote}"
- Available ETA: "${cfg.returnTimeLabel}"
- Tone: ${cfg.replyTone} (${cfg.replyToneInstruction})
- REQUIRED LANGUAGE: ${cfg.preferredLanguage} — ${cfg.languageInstruction}
- Caller Number: ${callerNumber}

Conversation So Far:
${historyText}

${
  latestCallerSpeech
    ? `Caller just said: "${latestCallerSpeech}". Confirm you will notify the owner immediately with their exact message/purpose, mention when the owner will be free, say goodbye, and set conversationComplete=true (unless they only said hello without giving a reason).`
    : "Opening turn: Politely inform the caller that the owner is currently busy, introduce yourself as their AI assistant, and ask who is calling and what the purpose of the call is. Set conversationComplete=false."
}
`.trim();

  const response = await ai.models.generateContent({
    model: "gemini-2.5-flash",
    contents: prompt,
    config: {
      responseMimeType: "application/json",
      responseSchema: receptionistResponseSchema,
      temperature: 0.4
    }
  });

  const parsed = JSON.parse(response.text || "{}");
  return {
    aiSpokenReply: String(parsed.aiSpokenReply || "").trim(),
    callPurpose: String(parsed.callPurpose || "Caller spoke with QuietRelay Cloud AI.").trim(),
    notificationHeadline: String(parsed.notificationHeadline || "Cloud AI handled call").slice(0, 60),
    intentCategory: String(parsed.intentCategory || "FOLLOW_UP").toUpperCase(),
    urgencyScore: Math.max(1, Math.min(10, Number(parsed.urgencyScore || 5))),
    shouldEscalate: Boolean(parsed.shouldEscalate),
    conversationComplete: Boolean(parsed.conversationComplete)
  };
}

function recordCallReport({ callSid, callerNumber, transcript, turn }) {
  const entry = {
    id: callSid || `call_${Date.now()}`,
    callerName: callerNumber || "Incoming Caller",
    callerNumber: callerNumber || "Unknown",
    callPurpose: turn.callPurpose,
    notificationHeadline: turn.notificationHeadline,
    intentCategory: turn.intentCategory,
    urgencyScore: turn.urgencyScore,
    shouldEscalate: turn.shouldEscalate,
    transcript: transcript.map((t) => `${t.isAi ? "AI" : "Caller"}: ${t.text}`).join("\n"),
    lastAiReply: turn.aiSpokenReply,
    language: state.config.preferredLanguage,
    timestamp: Date.now()
  };

  state.calls = [entry, ...state.calls.filter((c) => c.id !== entry.id)].slice(0, 100);
  saveState(state);
}

const app = express();
app.set("trust proxy", true);
app.use(express.json({ limit: "256kb" }));
app.use(express.urlencoded({ extended: false }));

app.get("/api/quietrelay/health", (_req, res) => {
  res.json({
    status: ai ? "ok" : "missing_gemini_api_key",
    language: state.config.preferredLanguage,
    mode: state.config.activeMode,
    storedCalls: state.calls.length
  });
});

app.post("/api/quietrelay/config", requireSyncKey, (req, res) => {
  const body = req.body || {};
  state.config = {
    ...state.config,
    isBusyShieldActive: Boolean(body.isBusyShieldActive ?? state.config.isBusyShieldActive),
    activeMode: String(body.activeMode || state.config.activeMode).slice(0, 80),
    customContextNote: String(body.customContextNote || state.config.customContextNote).slice(0, 400),
    returnTimeLabel: String(body.returnTimeLabel || state.config.returnTimeLabel).slice(0, 120),
    preferredLanguage: String(body.preferredLanguage || state.config.preferredLanguage).slice(0, 40),
    languageBcp47: String(body.languageBcp47 || state.config.languageBcp47).slice(0, 16),
    languageInstruction: String(body.languageInstruction || state.config.languageInstruction).slice(0, 240),
    replyTone: String(body.replyTone || state.config.replyTone).slice(0, 40),
    replyToneInstruction: String(body.replyToneInstruction || state.config.replyToneInstruction).slice(0, 200),
    updatedAt: Date.now()
  };
  saveState(state);
  res.json({ ok: true, config: state.config });
});

app.get("/api/quietrelay/calls", requireSyncKey, (req, res) => {
  const since = Number(req.query.since || 0);
  const calls = state.calls
    .filter((c) => c.timestamp > since)
    .sort((a, b) => a.timestamp - b.timestamp);
  res.json({ calls });
});

// Twilio Voice Webhook: Incoming forwarded call entry point
app.post("/twilio/voice", maybeValidateTwilio, async (req, res) => {
  const callSid = String(req.body.CallSid || `sid_${Date.now()}`);
  const callerNumber = String(req.body.From || "Unknown Caller");
  const { voice, language } = pickTwilioVoice(state.config.languageBcp47);

  try {
    const turn = await runGeminiTurn({
      callerNumber,
      transcript: [],
      latestCallerSpeech: null
    });

    activeCallSessions.set(callSid, {
      callerNumber,
      transcript: [{ isAi: true, text: turn.aiSpokenReply }]
    });

    const twiml = `<?xml version="1.0" encoding="UTF-8"?>
<Response>
  <Gather input="speech" language="${escapeXml(language)}" speechTimeout="auto" action="/twilio/gather" method="POST">
    <Say voice="${escapeXml(voice)}" language="${escapeXml(language)}">${escapeXml(turn.aiSpokenReply)}</Say>
  </Gather>
  <Say voice="${escapeXml(voice)}" language="${escapeXml(language)}">${escapeXml(turn.aiSpokenReply)}</Say>
  <Hangup/>
</Response>`;

    res.type("text/xml").send(twiml);
  } catch (err) {
    console.error("Error handling /twilio/voice:", err);
    const fallbackXml = `<?xml version="1.0" encoding="UTF-8"?>
<Response>
  <Say voice="Google.en-US-Standard-C" language="en-US">The person you are calling is currently busy. Please try again later.</Say>
  <Hangup/>
</Response>`;
    res.type("text/xml").send(fallbackXml);
  }
});

// Twilio Voice Webhook: Handles caller's spoken reply and speaks Gemini's response back on the phone line
app.post("/twilio/gather", maybeValidateTwilio, async (req, res) => {
  const callSid = String(req.body.CallSid || `sid_${Date.now()}`);
  const callerNumber = String(req.body.From || "Unknown Caller");
  const speechResult = String(req.body.SpeechResult || "").trim();
  const { voice, language } = pickTwilioVoice(state.config.languageBcp47);

  const session = activeCallSessions.get(callSid) || {
    callerNumber,
    transcript: []
  };

  if (speechResult) {
    session.transcript.push({ isAi: false, text: speechResult });
  }

  try {
    const turn = await runGeminiTurn({
      callerNumber: session.callerNumber,
      transcript: session.transcript,
      latestCallerSpeech: speechResult || "(Caller stayed silent)"
    });

    session.transcript.push({ isAi: true, text: turn.aiSpokenReply });
    activeCallSessions.set(callSid, session);

    const callerTurns = session.transcript.filter((t) => !t.isAi).length;
    const shouldEnd = turn.conversationComplete || callerTurns >= 2;

    if (shouldEnd) {
      recordCallReport({
        callSid,
        callerNumber: session.callerNumber,
        transcript: session.transcript,
        turn
      });
      activeCallSessions.delete(callSid);

      const twiml = `<?xml version="1.0" encoding="UTF-8"?>
<Response>
  <Say voice="${escapeXml(voice)}" language="${escapeXml(language)}">${escapeXml(turn.aiSpokenReply)}</Say>
  <Hangup/>
</Response>`;
      return res.type("text/xml").send(twiml);
    }

    const twiml = `<?xml version="1.0" encoding="UTF-8"?>
<Response>
  <Gather input="speech" language="${escapeXml(language)}" speechTimeout="auto" action="/twilio/gather" method="POST">
    <Say voice="${escapeXml(voice)}" language="${escapeXml(language)}">${escapeXml(turn.aiSpokenReply)}</Say>
  </Gather>
  <Hangup/>
</Response>`;
    return res.type("text/xml").send(twiml);
  } catch (err) {
    console.error("Error handling /twilio/gather:", err);
    activeCallSessions.delete(callSid);
    const fallbackXml = `<?xml version="1.0" encoding="UTF-8"?>
<Response>
  <Say voice="Google.en-US-Standard-C" language="en-US">Thank you, I will pass your message along. Goodbye.</Say>
  <Hangup/>
</Response>`;
    return res.type("text/xml").send(fallbackXml);
  }
});

app.listen(PORT, () => {
  console.log(`QuietRelay Cloud Voice Server listening on port ${PORT}`);
});
