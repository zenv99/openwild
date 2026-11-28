// Input checks for the OpenWild upload relay. Everything the relay writes is built here from checked
// values, so a request can never choose a path outside the inbox layout the app has always used.

export const LIMITS = {
  photoBytes: 4 * 1024 * 1024, // one re-encoded JPEG (the app sends at most 1600 px on the long side)
  jsonBytes: 256 * 1024, // a report with its embeddings is well under this
  photosPerUpload: { submission: 12, report: 12, scan: 6 },
  maxKeys: 64,
  maxString: 8000, // a review may carry up to 4000 characters
  maxDepth: 4,
};

export const TYPES = ["submission", "report", "scan"];

const REGION = /^[A-Z]{2}(-[A-Z0-9]{1,3})?$/;
const TAG = /^[a-z][a-z0-9_]{0,23}$/;
const KIND = /^[a-z][a-z0-9_]{0,23}$/;
const KEY = /^[a-z][a-z0-9_]{0,39}$/;
const VERSION = /^[0-9A-Za-z.+-]{1,32}$/;
export const SCAN_ID = /^[0-9a-f]{16}$/;

export class BadRequest extends Error {
  constructor(message, status = 400) {
    super(message);
    this.status = status;
  }
}

const fail = (m) => {
  throw new BadRequest(m);
};

/** Same rule the app has always used for folder names. */
export function slug(s) {
  return String(s).toLowerCase().replace(/[^a-z0-9]+/g, "_").replace(/^_+|_+$/g, "");
}

export function region(v) {
  if (typeof v !== "string" || !REGION.test(v)) fail("bad region");
  return v;
}

/**
 * A plant name. Free text is allowed (a report may carry the person's own guess), but it only ever
 * reaches a path through slug(), which keeps [a-z0-9_] and nothing else.
 */
export function plantName(v, { optional = false } = {}) {
  if (optional && (v === undefined || v === null || String(v).trim() === "")) return "";
  if (typeof v !== "string") fail("bad name");
  const s = v.replace(/[\u0000-\u001f\u007f]/g, "").trim();
  if (s.length < 1 || s.length > 200) fail("bad name");
  if (!slug(s)) {
    if (optional) return "";
    fail("bad name");
  }
  return s;
}

/** Folder name for a plant, capped so paths stay short. */
export function plantSlug(name, fallback = "unknown") {
  return slug(name).slice(0, 100).replace(/_+$/g, "") || fallback;
}

export function tag(v) {
  if (typeof v !== "string" || !TAG.test(v)) fail("bad tag");
  return v;
}

export function kind(v) {
  if (typeof v !== "string" || !KIND.test(v)) fail("bad kind");
  return v;
}

export function appVersion(v) {
  if (v === undefined || v === null || v === "") return "unknown";
  if (typeof v !== "string" || !VERSION.test(v)) fail("bad app_version");
  return v;
}

export function credit(v) {
  if (v === undefined || v === null) return "Anonymous";
  if (typeof v !== "string") fail("bad credit");
  const s = v.replace(/[\u0000-\u001f\u007f]/g, "").trim().slice(0, 60);
  return s || "Anonymous";
}

export function shortText(v, max = 200) {
  if (v === undefined || v === null) return "";
  if (typeof v !== "string") fail("bad text");
  return v.slice(0, max);
}

/** Free-form fields of a report or feedback: a flat-ish JSON object with sane keys and sizes. */
export function fields(v, reserved = []) {
  if (v === undefined || v === null) return {};
  if (typeof v !== "object" || Array.isArray(v)) fail("bad fields");
  const keys = Object.keys(v);
  if (keys.length > LIMITS.maxKeys) fail("too many fields");
  const out = {};
  for (const k of keys) {
    if (!KEY.test(k)) fail("bad field name");
    if (reserved.includes(k)) continue;
    out[k] = value(v[k], 1);
  }
  return out;
}

function value(v, depth) {
  if (depth > LIMITS.maxDepth) fail("fields nested too deep");
  if (v === null || typeof v === "boolean") return v;
  if (typeof v === "number") {
    if (!Number.isFinite(v)) fail("bad number");
    return v;
  }
  if (typeof v === "string") {
    if (v.length > LIMITS.maxString) fail("field too long");
    return v;
  }
  if (Array.isArray(v)) {
    if (v.length > 4096) fail("list too long"); // an embedding row is at most a few thousand numbers
    return v.map((x) => value(x, depth + 1));
  }
  if (typeof v === "object") {
    const keys = Object.keys(v);
    if (keys.length > LIMITS.maxKeys) fail("too many fields");
    const o = {};
    for (const k of keys) {
      if (!KEY.test(k)) fail("bad field name");
      o[k] = value(v[k], depth + 1);
    }
    return o;
  }
  fail("bad field value");
}

/** Photo number within an upload (1-based) and its stage or part. */
export function photoSlot(type, n, t) {
  const num = Number(n);
  if (!Number.isInteger(num) || num < 1 || num > LIMITS.photosPerUpload[type]) fail("bad photo number");
  return { n: num, file: `${num}_${tag(t)}.jpg`, tag: t };
}

/** The photo list in a finish request, as [{n, tag}], checked and numbered like the files. */
export function photoList(type, list) {
  if (!Array.isArray(list)) fail("bad photos");
  if (list.length > LIMITS.photosPerUpload[type]) fail("too many photos");
  const seen = new Set();
  return list.map((p) => {
    if (!p || typeof p !== "object") fail("bad photos");
    const s = photoSlot(type, p.n, p.tag);
    if (seen.has(s.n)) fail("duplicate photo number");
    seen.add(s.n);
    return s;
  });
}

/** A real JPEG: starts with SOI + a marker and ends with EOI. */
export function isJpeg(bytes) {
  const n = bytes.length;
  return n > 200 && bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff && bytes[n - 2] === 0xff && bytes[n - 1] === 0xd9;
}
