import { MAX_QUOTE } from './protocol.js';

export function newMessageId(seq, randomHex) {
  return `${seq.toString(36)}${randomHex}`;
}

export function randomHex8() {
  const b = new Uint8Array(4);
  crypto.getRandomValues(b);
  let out = '';
  for (const x of b) out += x.toString(16).padStart(2, '0');
  return out;
}

export function findLine(lines, mid) {
  if (typeof mid !== 'string' || !mid) return null;
  for (let i = lines.length - 1; i >= 0; i--) if (lines[i].mid === mid) return lines[i];
  return null;
}

export function quoteOf(line) {
  const chars = [...(line.text ?? '')];
  const text = chars.length > MAX_QUOTE ? chars.slice(0, MAX_QUOTE).join('').trimEnd() : chars.join('');
  return { mid: line.mid, name: line.name, text, ...(line.att ? { k: line.att.k } : {}) };
}

export function hostOf(url) {
  try {
    return new URL(url).hostname.replace(/^www\./, '');
  } catch {
    return '';
  }
}

export function pushPreview(text, att) {
  if (text) return text;
  if (!att) return '';
  const host = hostOf(att.url);
  return `${att.k === 'image' ? '\u{1F5BC}\uFE0F' : '\u{1F517}'}${host ? ` ${host}` : ''}`;
}

export function fitLog(lines, budget) {
  let used = 0;
  let from = lines.length;
  for (let i = lines.length - 1; i >= 0; i--) {
    used += JSON.stringify(lines[i]).length + 1;
    if (used > budget) break;
    from = i;
  }
  return lines.slice(from);
}
