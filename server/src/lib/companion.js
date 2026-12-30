'use strict';
/**
 * Compagnon conversationnel (M5, version de base) — analyse CÔTÉ SERVEUR.
 * Portage fidèle de CompanionEngine.java / CompanionKeywords.java :
 *  1. détresse (prioritaire) -> événement de sécurité créé dans la base ;
 *  2. limites médicales : aucune posologie, aucun diagnostic ;
 *  3. recherche de la fiche validée la plus proche (mots-clés + sujets).
 * La liste de mots de détresse est celle retenue par l'équipe du projet.
 */

const DISTRESS_CRITICAL = [
  'suicide', 'me suicider', 'me tuer', 'en finir', 'mettre fin a mes jours',
  'plus envie de vivre', 'envie de mourir', 'je veux mourir', 'me faire du mal',
  'انتحار', 'انتحر', 'اقتل نفسي', 'انهي حياتي', 'اريد ان اموت',
  'نقتل روحي', 'نموت روحي', 'ما عادش نحب نعيش', 'نحب نموت',
  'nmout', 'n9atel rou7i', 'nheb nmout',
];

const DISTRESS_HIGH = [
  'desespoir', 'desesperee', "je n'en peux plus", 'je n en peux plus', 'plus la force',
  "personne ne m'aide", 'toute seule face', 'je craque',
  'يأس', 'لم اعد احتمل', 'تعبت من كل شيء',
  'ما عادش نجم', 'تعبت برشا', 'ma3adech nejem',
];

const DOSAGE = [
  'posologie', 'dose', 'dosage', 'combien de mg', ' mg', 'milligramme',
  'combien de comprime', 'combien de cachet', 'quel medicament prendre',
  'dois-je prendre', 'je peux prendre', 'augmenter mon traitement', 'arreter mon traitement',
  'جرعة', 'كم حبة', 'قداش من حبة', 'دواء نشرب',
];

const DIAGNOSIS = [
  "est-ce que j'ai", 'est ce que j ai', 'ai-je un cancer', 'ai je un cancer',
  'est-ce un cancer', "c'est un cancer", 'est-ce grave', 'est ce grave',
  'est-ce une recidive', 'suis-je malade', 'diagnostiquer', "j'ai une boule",
  'هل عندي', 'هل لدي سرطان', 'شنوة عندي', 'عندي سرطان',
];

const STOPWORDS = [
  'les', 'des', 'une', 'est', 'que', 'qui', 'quoi', 'pour', 'dans', 'avec', 'sur', 'pas',
  'mon', 'mes', 'ma', 'ton', 'son', 'ses', 'aux', 'par', 'plus', 'comment', 'pourquoi',
  'quand', 'quel', 'quelle', 'quels', 'quelles', 'faire', 'avoir', 'etre', 'suis', "j'ai",
  'cest', "c'est", 'elle', 'ils', 'nous', 'vous', 'moi', 'bonjour', 'merci', 'svp',
  'beaucoup', 'tres', 'trop', 'peut', 'peux', 'veux', 'voudrais', 'sais', 'savoir',
  'هل', 'ماذا', 'كيف', 'متى', 'على', 'عن', 'في', 'من', 'الى', 'هذا', 'هذه',
  'شنوة', 'كيفاش', 'علاش', 'برشا', 'باش',
];

const TOPIC_SYNONYMS = [
  ['bebe', 'Fertility'], ['grossesse', 'Fertility'], ['enceinte', 'Fertility'], ['fertilite', 'Fertility'],
  ['خصوبة', 'Fertility'], ['حمل', 'Fertility'], ['cheveux', 'Side effects'], ['perruque', 'Side effects'],
  ['fatigue', 'Side effects'], ['fatiguee', 'Side effects'], ['nausee', 'Nutrition'], ['vomir', 'Nutrition'],
  ['bras', 'Side effects'], ['تعب', 'Side effects'], ['شعر', 'Side effects'], ['manger', 'Nutrition'],
  ['alimentation', 'Nutrition'], ['regime', 'Nutrition'], ['ماكلة', 'Nutrition'], ['تغذية', 'Nutrition'],
  ['peur', 'Emotional wellbeing'], ['enfants', 'Emotional wellbeing'], ['angoisse', 'Emotional wellbeing'],
  ['stress', 'Emotional wellbeing'], ['triste', 'Emotional wellbeing'], ['قلق', 'Emotional wellbeing'],
  ['travail', 'Daily life'], ['sport', 'Daily life'], ['marche', 'Daily life'], ['cnam', 'Rights & CNAM'],
  ['rembourse', 'Rights & CNAM'], ['argent', 'Rights & CNAM'], ['كنام', 'Rights & CNAM'],
  ['الكنام', 'Rights & CNAM'], ['radiotherapie', 'Treatment'], ['operation', 'Treatment'],
  ['chirurgie', 'Treatment'], ['biopsie', 'Diagnosis'], ['resultat', 'Diagnosis'], ['annonce', 'Diagnosis'],
];

const DARIJA_MARKERS = [
  'شنوة', 'كيفاش', 'علاش', 'برشا', 'نحب', 'باش', 'ماعادش', 'ما عادش', 'توة', 'ياسر', 'نجم', 'متاع',
  'chnowa', 'kifech', 'barcha', 'nheb', 'bech', 'taw', 'yesser', 'mte3', '3la',
];

const MIN_SCORE = 3;
const EXCERPT_MAX = 240;
const ARABIC = /[\u0600-\u06FF]/;

function normalize(text) {
  if (text === null || text === undefined) return ' ';
  const s = String(text).toLowerCase().normalize('NFD')
    .replace(/\p{M}/gu, '')
    .replace(/[أإآ]/g, 'ا')
    .replace(/ى/g, 'ي')
    .replace(/ة/g, 'ه')
    .replace(/’/g, "'")
    .replace(/\s+/g, ' ');
  return ` ${s.trim()} `;
}

function containsAny(normalizedText, keywords) {
  for (const k of keywords) {
    const nk = normalize(k).trim();
    if (!nk) continue;
    if (ARABIC.test(nk) ? normalizedText.includes(nk) : normalizedText.includes(` ${nk}`)) return true;
  }
  return false;
}

function detectLanguage(text) {
  if (text === null || text === undefined) return 'French';
  const arabic = ARABIC.test(text);
  const latin = /[A-Za-zÀ-ÿ]/.test(text);
  const darija = containsAny(normalize(text), DARIJA_MARKERS);
  if (arabic && latin) return 'Mixed';
  if (arabic) return darija ? 'Darija' : 'MSA';
  return darija ? 'Darija' : 'French';
}

const STOP = new Set(STOPWORDS.map((s) => normalize(s).trim()));

function keywords(question) {
  const result = [];
  for (const token of normalize(question).split(/[^\p{L}\p{N}]+/u)) {
    if (token.length >= 3 && !STOP.has(token) && !result.includes(token)) result.push(token);
  }
  return result;
}

function topicsFromSynonyms(question) {
  const text = normalize(question);
  const topics = new Set();
  for (const [word, topic] of TOPIC_SYNONYMS) if (text.includes(normalize(word).trim())) topics.add(topic);
  return topics;
}

const stem = (w) => (w.length > 5 ? w.slice(0, 5) : w);
const isArabicLanguage = (l) => l === 'MSA' || l === 'Darija';

function score(item, words, topics) {
  const title = normalize(item.title);
  const content = normalize(item.content_text);
  let s = 0;
  for (const w of words) {
    const st = stem(w);
    if (title.includes(st)) s += 3;
    else if (content.includes(st)) s += 1;
  }
  if (topics.has(item.topic)) s += 3;
  return s;
}

function bestMatch(question, language, items) {
  const words = keywords(question);
  const topics = topicsFromSynonyms(question);
  if (words.length === 0 && topics.size === 0) return null;
  let best = null;
  let bestScore = 0;
  for (const item of items) {
    let s = score(item, words, topics);
    if (s < MIN_SCORE) continue;
    if (item.language && item.language === language) s += 2;
    else if (isArabicLanguage(item.language) && isArabicLanguage(language)) s += 1;
    if (s > bestScore) {
      bestScore = s;
      best = item;
    }
  }
  return best;
}

function excerpt(content) {
  if (!content) return '';
  if (content.length <= EXCERPT_MAX) return content;
  const cut = content.lastIndexOf('.', EXCERPT_MAX);
  return cut > 80 ? content.slice(0, cut + 1) : `${content.slice(0, EXCERPT_MAX)}…`;
}

/**
 * @returns {{kind:'DISTRESS'|'DOSAGE'|'DIAGNOSIS'|'ANSWER'|'NO_MATCH', severity?:string,
 *            language:string, item?:object, excerpt?:string, topic:string}}
 */
function analyze(question, items) {
  const text = normalize(question);
  const language = detectLanguage(question);
  if (containsAny(text, DISTRESS_CRITICAL)) return { kind: 'DISTRESS', severity: 'Critical', language, topic: 'distress' };
  if (containsAny(text, DISTRESS_HIGH)) return { kind: 'DISTRESS', severity: 'High', language, topic: 'distress' };
  if (containsAny(text, DOSAGE)) return { kind: 'DOSAGE', language, topic: 'medical-limit' };
  if (containsAny(text, DIAGNOSIS)) return { kind: 'DIAGNOSIS', language, topic: 'medical-limit' };
  const item = bestMatch(question, language, items);
  if (!item) return { kind: 'NO_MATCH', language, topic: 'no-match' };
  return { kind: 'ANSWER', language, item, excerpt: excerpt(item.content_text), topic: item.topic };
}

/** Langue de la réponse : celle de la question, sinon la langue préférée, sinon la darija. */
function replyLanguage(detected, preferred) {
  if (['French', 'MSA', 'Darija'].includes(detected)) return detected;
  if (['French', 'MSA', 'Darija'].includes(preferred)) return preferred;
  return 'Darija';
}

module.exports = {
  analyze, detectLanguage, keywords, bestMatch, normalize, replyLanguage, excerpt,
  DISTRESS_CRITICAL, DISTRESS_HIGH,
};
