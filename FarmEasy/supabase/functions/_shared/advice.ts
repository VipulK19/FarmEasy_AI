const guidance: Record<string, string> = {
  English: "I can’t safely confirm this treatment. Ask a local agricultural officer to check the crop and product label before using any chemical.",
  Hindi: "इस उपचार की पुष्टि नहीं हो सकी। कोई रसायन इस्तेमाल करने से पहले स्थानीय कृषि अधिकारी से फसल और लेबल की जाँच करवाएँ।",
  Marathi: "या उपचाराची खात्री करता येत नाही. रसायन वापरण्यापूर्वी स्थानिक कृषी अधिकाऱ्यांकडून पीक आणि लेबल तपासून घ्या."
};

// Keep free-text provider output separate from application commands. No dose
// recommendations, links or contact information are accepted in this channel.
// Remove the whole URL (including private path, query and fragment). End a
// phone match at the last digit so following whitespace remains intact.
const contact = /(?:https?:\/\/|www\.)[^\s<>"']*|[\w.+-]+@[\w.-]+\.[a-z]{2,}|\+?\p{N}(?:[ .()-]*\p{N}){9,}/iu;
const chemicals = /pesticide|herbicide|fungicide|insecticide|spray|dose|dosage|glyphosate|chlorpyrifos|mancozeb|imidacloprid|कीटनाश|कीटकनाश|बुरशीनाश|फवार|छिड़क|छिडक|खुराक|मात्रा|डोस|रसायन|दवा/iu;
const measure = /\p{N}\s*(?:%|ml|mg|kg|grams?|lit(?:er|re)|मिली|मि\.ली|ग्राम|किलो|लिटर|लीटर|ग्रॅम)|(?:ml|mg|grams?|litres?|मिली|ग्राम|ग्रॅम)\s*(?:per|\/|प्रति)/iu;

export function redact(text:string) {
  return text.normalize("NFKC").replace(/[\u200B-\u200F\uFEFF]/g,"")
    .replace(new RegExp(contact.source,"giu"),"[removed]");
}

export function checkAdvice(text:string, language:string) {
  const normalized = text.normalize("NFKC").replace(/[\u200B-\u200F\uFEFF]/g,"").trim();
  const reject = !normalized || normalized.length>5000 || contact.test(normalized) ||
    chemicals.test(normalized) || measure.test(normalized) ||
    /<[^>]+>|\b(?:guaranteed cure|100% safe|definitely diagnosed)\b/i.test(normalized);
  return reject ? guidance[language] ?? guidance.English : normalized;
}
