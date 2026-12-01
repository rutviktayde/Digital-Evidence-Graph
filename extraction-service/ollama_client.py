import json
import os
import re
import time
from typing import Dict, Any, List, Optional, Tuple
import requests

from span_verifier import verify_and_locate_span

OLLAMA_URL = os.environ.get("OLLAMA_URL", "http://localhost:11434")
DEFAULT_OLLAMA_MODEL = os.environ.get("OLLAMA_MODEL", "qwen3.5:4b")
OLLAMA_MODEL = DEFAULT_OLLAMA_MODEL

SYSTEM_PROMPT = """You are a rigorous digital evidence extraction engine.
Analyze the provided document text chunk and extract structured information strictly as JSON:
{
  "entities": [
    { "name": "Exact Canonical Name", "type": "PERSON|ORGANIZATION|PRODUCT|LOCATION|DATE|OTHER", "aliases": ["Alt Name", "Abbreviation"] }
  ],
  "claims": [
    { "subject": "Entity Name", "predicate": "CANONICAL_PREDICATE", "object": "Entity Name or Value", "polarity": "POSITIVE|NEGATIVE", "date": "Date if applicable or null", "exact_span": "verbatim text span from chunk", "confidence": 0.90 }
  ],
  "events": [
    { "label": "Event description", "date": "Date if mentioned", "participants": ["Entity Name"] }
  ],
  "citations": [
    "Cited document, report, exhibit, or case reference"
  ]
}
Rules:
1. Every entity must be explicitly referenced in the text. Include both subjects and objects of claims in entities when they are named entities (people, orgs, products, locations, dates, monetary values).
2. Normalize predicates to concise UPPER_SNAKE_CASE verbs (e.g. ACQUIRED, CEO_OF, HEADQUARTERED_IN, LAUNCH_DATE, PAID, STATED, DENIED, APPOINTED, SUED, PARTNERED_WITH).
3. Set polarity to NEGATIVE if the claim denies, refutes, rejects, or negates an action/fact.
4. exact_span in claims must be a verbatim substring copied directly from the chunk text.
5. Output valid JSON only, without markdown formatting or preamble.
"""

_active_model: Optional[str] = None


def get_best_available_model() -> str:
    """
    Queries Ollama to check available models and selects the requested qwen3.5:4b,
    or falls back to any installed model (e.g. qwen2.5:4b, llama, etc.).
    """
    global _active_model
    if _active_model:
        return _active_model

    try:
        resp = requests.get(f"{OLLAMA_URL}/api/tags", timeout=3)
        if resp.status_code == 200:
            models = [m.get("name", "") for m in resp.json().get("models", [])]
            print(f"[Ollama Server] Connected! Available models: {models}")
            for m in models:
                if "qwen3.5" in m.lower():
                    _active_model = m
                    return _active_model
            for m in models:
                if "qwen" in m.lower():
                    _active_model = m
                    return _active_model
            if models:
                _active_model = models[0]
                return _active_model
    except Exception:
        pass

    _active_model = DEFAULT_OLLAMA_MODEL
    return _active_model


def _parse_llm_json(raw_output: str) -> Tuple[Optional[Dict[str, Any]], Optional[str]]:
    """Parse JSON from LLM output, tolerating code fences or <think> wrappers if needed."""
    if not raw_output or not raw_output.strip():
        return None, "Empty response from Ollama"

    try:
        parsed = json.loads(raw_output)
        if isinstance(parsed, dict):
            return parsed, None
        return None, "JSON decode error: Top-level JSON value must be an object"
    except json.JSONDecodeError as first_err:
        # Strip <think>...</think> blocks or markdown fences that some models emit
        cleaned = re.sub(r"<think>.*?</think>", "", raw_output, flags=re.DOTALL | re.IGNORECASE).strip()
        fence_match = re.search(r"```(?:json)?\s*(\{.*\})\s*```", cleaned, flags=re.DOTALL | re.IGNORECASE)
        if fence_match:
            cleaned = fence_match.group(1)
        else:
            start = cleaned.find("{")
            end = cleaned.rfind("}")
            if start != -1 and end > start:
                cleaned = cleaned[start : end + 1]
        try:
            parsed = json.loads(cleaned)
            if isinstance(parsed, dict):
                return parsed, None
        except json.JSONDecodeError:
            pass
        return None, f"JSON decode error: {first_err}"


def _locate_whitespace_normalized_span(chunk_text: str, surface_text: str) -> Optional[Dict[str, int]]:
    """
    Case-sensitive fallback span locator for claims when PDF/OCR line wraps or
    multi-spaces cause exact_span to differ only in internal whitespace runs.
    Rejects leading/trailing whitespace differences or multiple matches.
    """
    if not chunk_text or not surface_text or not surface_text.strip():
        return None
    if surface_text != surface_text.strip():
        return None

    # Build a mapping from collapsed-whitespace index -> original chunk_text index
    norm_chars: List[str] = []
    orig_indices: List[int] = []
    in_ws = False
    for idx, ch in enumerate(chunk_text):
        if ch.isspace():
            if norm_chars and not in_ws:
                norm_chars.append(" ")
                orig_indices.append(idx)
            in_ws = True
        else:
            norm_chars.append(ch)
            orig_indices.append(idx)
            in_ws = False

    norm_chunk = "".join(norm_chars).rstrip()
    norm_surface = re.sub(r"\s+", " ", surface_text)

    pos = norm_chunk.find(norm_surface)
    if pos == -1:
        return None
    if norm_chunk.find(norm_surface, pos + 1) != -1:
        return None

    start_orig = orig_indices[pos]
    end_norm_idx = pos + len(norm_surface) - 1
    end_orig = orig_indices[end_norm_idx] + 1
    return {"start": start_orig, "end": end_orig}


def extract_from_chunk_ollama(chunk_text: str, model: Optional[str] = None) -> Dict[str, Any]:
    """
    Calls local Ollama instance with structured JSON prompt.
    Falls back to deterministic NLP/regex extraction if Ollama is unreachable or fails.
    """
    target_model = model or get_best_available_model()
    t0 = time.time()
    raw_output = ""
    parsed_json = None
    parse_error = None

    if not chunk_text or not chunk_text.strip():
        return {
            "entities": [],
            "claims": [],
            "events": [],
            "citations": [],
            "trace": {
                "promptVersion": "v1.3",
                "model": target_model,
                "extractionMethod": "HEURISTIC",
                "rawOutput": "",
                "parsed": False,
                "parseError": "Empty chunk text",
                "latencyMs": 0,
            },
        }

    try:
        print(f"[Ollama LLM] Sending {len(chunk_text)} chars to model '{target_model}'...")
        payload: Dict[str, Any] = {
            "model": target_model,
            "prompt": f"{SYSTEM_PROMPT}\n\nDocument Chunk Text:\n\"\"\"{chunk_text}\"\"\"\n\nJSON Output:",
            "stream": False,
            "format": "json",
            "think": False,
            "options": {
                "temperature": 0.0,
                "top_p": 0.9,
                "num_ctx": 4096,
                "num_predict": 1500,
            },
        }
        response = requests.post(
            f"{OLLAMA_URL}/api/generate",
            json=payload,
            timeout=120,
        )
        # Compatibility retry if older Ollama server rejects unknown "think" field
        if response.status_code == 400 and "think" in response.text.lower():
            payload.pop("think", None)
            response = requests.post(
                f"{OLLAMA_URL}/api/generate",
                json=payload,
                timeout=120,
            )

        if response.status_code == 200:
            raw_output = response.json().get("response", "")
            parsed_json, parse_error = _parse_llm_json(raw_output)
            if parsed_json is not None:
                print(f"[Ollama LLM] Model '{target_model}' responded in {int((time.time() - t0) * 1000)}ms")
        else:
            parse_error = f"Ollama HTTP {response.status_code}: {response.text[:200]}"
    except requests.exceptions.Timeout as toe:
        parse_error = f"Ollama timeout after 120s: {toe}"
    except requests.exceptions.ConnectionError as ce:
        parse_error = f"Ollama connection error: {ce}"
    except Exception as ex:
        parse_error = f"Ollama unexpected error: {ex}"

    latency_ms = int((time.time() - t0) * 1000)

    ollama_success = parsed_json is not None and isinstance(parsed_json, dict) and not parse_error
    if not ollama_success:
        print(f"[Ollama Notice] {parse_error or 'No response'}. Using NLP extraction fallback.")
        parsed_json = heuristic_extract(chunk_text)

    # Post-process: verify and ground spans
    verified_entities: List[Dict[str, Any]] = []
    verified_claims: List[Dict[str, Any]] = []
    if ollama_success:
        for ent in parsed_json.get("entities", []):
            if not isinstance(ent, dict):
                continue
            name = ent.get("name", "")
            if not isinstance(name, str) or not name:
                continue
            span = verify_and_locate_span(chunk_text, name)
            ent["span"] = span
            if not isinstance(ent.get("aliases"), list):
                ent["aliases"] = []
            verified_entities.append(ent)

        for cl in parsed_json.get("claims", []):
            if not isinstance(cl, dict):
                continue
            span_text = cl.get("exact_span", "")
            span = verify_and_locate_span(chunk_text, span_text) if isinstance(span_text, str) and span_text else None
            if span is None and isinstance(span_text, str) and span_text:
                span = _locate_whitespace_normalized_span(chunk_text, span_text)
                if span is not None:
                    cl["exact_span"] = chunk_text[span["start"]:span["end"]]
            cl["span"] = span
            verified_claims.append(cl)
    else:
        for ent in parsed_json.get("entities", []):
            ent["span"] = None
            verified_entities.append(ent)
        for cl in parsed_json.get("claims", []):
            cl["span"] = None
            verified_claims.append(cl)

    print(f"[Extraction Complete] {len(verified_entities)} entities, {len(verified_claims)} claims in {latency_ms}ms")

    return {
        "entities": verified_entities,
        "claims": verified_claims,
        "events": parsed_json.get("events", []) if isinstance(parsed_json.get("events"), list) else [],
        "citations": parsed_json.get("citations", []) if isinstance(parsed_json.get("citations"), list) else [],
        "trace": {
            "promptVersion": "v1.3",
            "model": target_model,
            "extractionMethod": "OLLAMA" if ollama_success else "HEURISTIC",
            "rawOutput": raw_output[:2000],
            "parsed": bool(ollama_success),
            "parseError": parse_error,
            "latencyMs": latency_ms,
        },
    }


_SENTENCE_LEADING_STOPWORDS = {
    "the", "a", "an", "this", "that", "these", "those", "however", "furthermore",
    "moreover", "meanwhile", "additionally", "therefore", "thus", "consequently",
    "according", "although", "though", "because", "since", "while", "when", "where",
    "after", "before", "during", "under", "over", "between", "among", "through",
    "within", "without", "including", "regarding", "following", "despite", "unlike",
    "until", "unless", "once", "here", "there", "some", "many", "most", "all",
    "each", "every", "both", "neither", "either", "several", "other", "another",
    "such", "note", "section", "chapter", "table", "figure", "page", "total",
    "summary", "conclusion", "introduction", "overview", "background", "appendix",
    "document", "exhibit", "report", "citing", "yes", "no", "not", "none",
    "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
    "january", "february", "march", "april", "may", "june", "july", "august",
    "september", "october", "november", "december", "if", "in", "on", "at", "by",
    "for", "from", "to", "with", "as", "of", "and", "but", "or", "yet", "so",
    "its", "their", "his", "her", "our", "your", "my", "it", "they", "we", "he", "she",
}

_ACRONYM_BLACKLIST = {
    "PDF", "DOCX", "TXT", "CSV", "HTML", "HTTP", "HTTPS", "JSON", "XML", "SQL",
    "URL", "URI", "ID", "FAQ", "TBD", "TBA", "ETA", "UTC", "GMT", "AM", "PM",
    "USD", "EUR", "GBP", "INR", "II", "III", "IV", "VI", "VII", "VIII", "IX",
    "CEO", "CFO", "COO", "CTO", "VP", "SVP", "EVP", "MD", "PHD", "DR", "MR", "MS",
    "REF", "DOC", "FIG", "NO", "VOL", "PP", "SEC",
}

_ORG_TERMS = {
    "corp", "corporation", "inc", "incorporated", "ltd", "limited", "llc", "llp",
    "plc", "gmbh", "group", "bank", "agency", "department", "ministry", "commission",
    "bureau", "authority", "association", "organization", "organisation", "institute",
    "university", "college", "foundation", "trust", "fund", "partners", "ventures",
    "holdings", "technologies", "technology", "systems", "solutions", "labs",
    "industries", "enterprises", "company", "co", "court", "committee", "council",
    "board", "hospital", "network", "media", "airlines", "motors", "capital",
}

_LOC_TERMS = {
    "city", "street", "avenue", "road", "boulevard", "county", "state", "province",
    "country", "island", "river", "district", "region", "valley", "bay", "port",
    "california", "delaware", "texas", "florida", "new york", "boston", "london",
    "paris", "berlin", "tokyo", "india", "china", "europe", "north america",
    "united states", "united kingdom", "canada", "australia", "germany", "france",
    "singapore", "dubai", "mumbai", "delhi", "bangalore", "seattle", "chicago",
    "san francisco", "washington", "dover", "austin",
}

_TITLE_PREFIXES = (
    r"(?:Dr|Mr|Mrs|Ms|Prof|Chief\s+Executive(?:\s+Officer)?|Chief\s+Operating\s+Officer|"
    r"Chief\s+Financial\s+Officer|President|Vice\s+President|Senator|Judge|Justice|"
    r"Chairman|Director|CEO|CFO|COO|CTO)\s*\.?\s+"
)

_DATE_REGEX = re.compile(
    r"\b(?:"
    r"(?:January|February|March|April|May|June|July|August|September|October|November|December|"
    r"Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)\.?\s+\d{1,2}(?:st|nd|rd|th)?(?:,\s*|\s+)\d{4}"
    r"|\d{1,2}\s+(?:January|February|March|April|May|June|July|August|September|October|November|December|"
    r"Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)\.?\s+\d{4}"
    r"|(?:January|February|March|April|May|June|July|August|September|October|November|December)\s+\d{4}"
    r"|\d{4}-\d{2}-\d{2}"
    r"|\d{1,2}/\d{1,2}/\d{2,4}"
    r"|Q[1-4]\s+\d{4}"
    r"|FY\s*\d{2,4}"
    r"|(?:in|during|since|by|before|after)\s+(?:19\d\d|20\d\d)"
    r")\b",
    re.IGNORECASE,
)

_MONEY_OR_PCT_REGEX = re.compile(
    r"(?:[$€£₹]\s?\d+(?:[.,]\d+)?(?:\s*(?:million|billion|trillion|thousand|[MBKT]))?|\b\d+(?:\.\d+)?%)",
    re.IGNORECASE,
)

_RELATION_VERBS = [
    # Acquisitions / Corporate / Financial (past + base forms for did not / will / to)
    ("acquired", "ACQUIRED"),
    ("acquire", "ACQUIRED"),
    ("purchased", "ACQUIRED"),
    ("purchase", "ACQUIRED"),
    ("bought", "ACQUIRED"),
    ("buy", "ACQUIRED"),
    ("merged with", "MERGED_WITH"),
    ("merge with", "MERGED_WITH"),
    ("invested in", "INVESTED_IN"),
    ("invest in", "INVESTED_IN"),
    ("funded", "FUNDED"),
    ("fund", "FUNDED"),
    ("transferred", "TRANSFERRED"),
    ("transfer", "TRANSFERRED"),
    ("paid", "PAID"),
    ("pay", "PAID"),
    ("owed", "OWED"),
    ("owned by", "OWNED_BY"),
    ("subsidiary of", "SUBSIDIARY_OF"),
    # Leadership / Roles
    ("appointed", "APPOINTED"),
    ("appoint", "APPOINTED"),
    ("named", "APPOINTED"),
    ("elected", "ELECTED"),
    ("resigned from", "RESIGNED_FROM"),
    ("resign from", "RESIGNED_FROM"),
    ("resigned", "RESIGNED"),
    ("terminated", "TERMINATED"),
    ("employed by", "EMPLOYED_BY"),
    ("employs", "EMPLOYS"),
    ("employ", "EMPLOYS"),
    ("works at", "WORKS_AT"),
    ("worked at", "WORKS_AT"),
    ("served as", "SERVED_AS"),
    ("is CEO of", "CEO_OF"),
    ("founded", "FOUNDED"),
    ("established", "FOUNDED"),
    # Statements / Assertions / Negations
    ("announced", "ANNOUNCED"),
    ("announce", "ANNOUNCED"),
    ("launched", "LAUNCHED"),
    ("launch", "LAUNCHED"),
    ("released", "RELEASED"),
    ("release", "RELEASED"),
    ("deployed", "DEPLOYED"),
    ("deploy", "DEPLOYED"),
    ("scheduled for", "SCHEDULED_FOR"),
    ("delayed to", "DELAYED_TO"),
    ("postponed to", "DELAYED_TO"),
    ("cancelled", "CANCELLED"),
    ("canceled", "CANCELLED"),
    ("signed", "SIGNED"),
    ("sign", "SIGNED"),
    ("entered into", "ENTERED_INTO"),
    ("entered", "ENTERED"),
    ("stated", "STATED"),
    ("reported", "REPORTED"),
    ("disclosed", "DISCLOSED"),
    ("disclose", "DISCLOSED"),
    ("confirmed", "CONFIRMED"),
    ("confirm", "CONFIRMED"),
    ("verified", "CONFIRMED"),
    ("claimed", "CLAIMED"),
    ("alleged", "ALLEGED"),
    ("testified", "TESTIFIED"),
    ("denied", "DENIED"),
    ("deny", "DENIED"),
    ("refuted", "REFUTED"),
    ("refute", "REFUTED"),
    ("rejected", "REJECTED"),
    ("reject", "REJECTED"),
    ("disputed", "DISPUTED"),
    ("contradicted", "CONTRADICTED"),
    # Legal / Regulatory / Collaboration
    ("sued", "SUED"),
    ("sue", "SUED"),
    ("charged", "CHARGED"),
    ("indicted", "INDICTED"),
    ("convicted", "CONVICTED"),
    ("fined", "FINED"),
    ("sanctioned", "SANCTIONED"),
    ("settled with", "SETTLED_WITH"),
    ("investigated", "INVESTIGATED"),
    ("initiated", "INITIATED"),
    ("reviewed", "REVIEWED"),
    ("approved", "APPROVED"),
    ("approve", "APPROVED"),
    ("authorized", "AUTHORIZED"),
    ("authorize", "AUTHORIZED"),
    ("submitted", "SUBMITTED"),
    ("filed", "FILED"),
    ("published", "PUBLISHED"),
    ("developed", "DEVELOPED"),
    ("created", "CREATED"),
    ("built", "BUILT"),
    ("partnered with", "PARTNERED_WITH"),
    ("partner with", "PARTNERED_WITH"),
    ("collaborated with", "PARTNERED_WITH"),
    ("supplied", "SUPPLIED"),
    ("headquartered in", "HEADQUARTERED_IN"),
    ("located in", "LOCATED_IN"),
    ("based in", "LOCATED_IN"),
    ("cited", "CITED"),
    ("referenced", "CITED"),
]


def _classify_entity(name: str, context_before: str = "") -> str:
    low = name.lower()
    words = set(re.findall(r"[a-z]+", low))
    if words & _ORG_TERMS or (name.isupper() and 2 <= len(name) <= 6):
        return "ORGANIZATION"
    if low in _LOC_TERMS or words & {"city", "street", "avenue", "county", "state", "island", "river", "district"}:
        return "LOCATION"
    if any(low.startswith(p) for p in ("project ", "product ", "model ", "version ", "platform ", "system ")):
        return "PRODUCT"
    if re.search(r"(?:Dr|Mr|Mrs|Ms|Prof|CEO|CFO|COO|CTO|President|Chairman|Senator|Judge)\.?\s*$", context_before, re.IGNORECASE):
        return "PERSON"
    if len(name.split()) in (2, 3) and not re.search(r"\d", name):
        return "PERSON"
    return "OTHER"


def _strip_leading_stopwords(phrase: str) -> str:
    tokens = phrase.strip().split()
    while tokens and tokens[0].lower().rstrip(",.:;") in _SENTENCE_LEADING_STOPWORDS:
        tokens.pop(0)
    return " ".join(tokens).strip(" ,.;:\"'()[]")


def _clean_np(phrase: str, known_entities: List[str], prefer_non_date: bool = False) -> str:
    cleaned = _strip_leading_stopwords(phrase)
    # Strip trailing temporal/locative tail when resolving an object noun phrase
    if prefer_non_date:
        cleaned_no_tail = re.split(r"\s+(?:on|in|during|since|by|before|after)\s+(?:January|February|March|April|May|June|July|August|September|October|November|December|\d{4}|Q[1-4])", cleaned, maxsplit=1, flags=re.IGNORECASE)[0].strip(" ,.;:")
        if cleaned_no_tail:
            cleaned = cleaned_no_tail

    for ent in sorted(known_entities, key=len, reverse=True):
        if cleaned.lower() == ent.lower():
            return ent
    # Strip leading role prefixes like "CEO John Smith" -> "John Smith" if known
    no_title = re.sub(rf"^{_TITLE_PREFIXES}", "", cleaned, flags=re.IGNORECASE).strip()
    for ent in sorted(known_entities, key=len, reverse=True):
        if no_title.lower() == ent.lower():
            return ent
    # Find matching known entity contained in the phrase
    best_ent = None
    best_pos = len(cleaned) + 1
    for ent in sorted(known_entities, key=len, reverse=True):
        m = re.search(rf"\b{re.escape(ent)}\b", cleaned)
        if m and m.start() < best_pos:
            best_ent = ent
            best_pos = m.start()
    if best_ent and len(cleaned) <= len(best_ent) + 32:
        return best_ent
    return cleaned


def heuristic_extract(text: str) -> Dict[str, Any]:
    """
    Deterministic real-world NLP / regex extractor providing a robust fallback
    when Ollama is offline or unavailable. Handles multi-sentence prose, single-word
    and multi-word entities, acronyms, dates, monetary values, negation polarity,
    and broad relational predicates.
    """
    entities: List[Dict[str, Any]] = []
    claims: List[Dict[str, Any]] = []
    events: List[Dict[str, Any]] = []
    citations: List[str] = []

    seen_names: Dict[str, Dict[str, Any]] = {}

    def _add_entity(name: str, etype: str, aliases: Optional[List[str]] = None) -> None:
        clean = name.strip(" ,.;:\"'()[]")
        if not clean or len(clean) < 2:
            return
        if clean.lower() in _SENTENCE_LEADING_STOPWORDS:
            return
        key = clean.lower()
        if key in seen_names:
            if aliases:
                for a in aliases:
                    if a and a not in seen_names[key]["aliases"] and a.lower() != key:
                        seen_names[key]["aliases"].append(a)
            return
        ent_obj = {
            "name": clean,
            "type": etype,
            "aliases": [a for a in (aliases or []) if a and a.lower() != key],
        }
        seen_names[key] = ent_obj
        entities.append(ent_obj)

    # 1. Multi-word proper nouns (allowing internal connectors like "of", "&" only between capitalized tokens)
    multi_pattern = re.compile(
        r"\b(?:(?:Dr|Mr|Mrs|Ms|Prof)\.\s+)?([A-Z][A-Za-z0-9'&-]+(?:(?:\s+(?:of|and|the|for|&))?\s+[A-Z][A-Za-z0-9'&-]+){1,4})\b"
    )
    for m in multi_pattern.finditer(text):
        raw = m.group(0).strip()
        # Strip leading stopword if regex captured e.g. "However Acme Corporation"
        candidate = _strip_leading_stopwords(raw)
        if not candidate or len(candidate) < 3:
            continue
        # Strip leading honorific for alias mapping
        base = re.sub(r"^(?:Dr|Mr|Mrs|Ms|Prof)\.\s+", "", candidate).strip()
        aliases = [base] if base != candidate else []
        if " " in base and _classify_entity(base) == "PERSON":
            parts = base.split()
            if len(parts) >= 2:
                aliases.append(parts[-1])
        ctx_before = text[max(0, m.start() - 30) : m.start()]
        etype = _classify_entity(candidate, ctx_before)
        _add_entity(candidate, etype, aliases)

    # 2. Acronyms (e.g., FTC, NASA, SEC, FBI, IBM, WHO)
    for m in re.finditer(r"\b([A-Z]{2,6})\b", text):
        acr = m.group(1)
        if acr not in _ACRONYM_BLACKLIST:
            _add_entity(acr, "ORGANIZATION")

    # 3. Single capitalized / CamelCase proper nouns appearing mid-sentence (e.g. SpaceX, OpenAI, Google)
    for m in re.finditer(r"(?<=\s)([A-Z][A-Za-z0-9]{1,}(?:-[A-Z0-9][A-Za-z0-9]*)?)\b", text):
        word = m.group(1)
        if word.lower() in _SENTENCE_LEADING_STOPWORDS or word in _ACRONYM_BLACKLIST:
            continue
        # Skip if already part of an existing multi-word entity
        if any(word.lower() in existing_key.split() for existing_key in seen_names):
            continue
        ctx_before = text[max(0, m.start() - 25) : m.start()]
        etype = _classify_entity(word, ctx_before)
        if etype == "OTHER":
            # Mid-sentence capitalized/CamelCase word preceded by lowercase/space/punctuation is likely a named entity
            if re.search(r"[a-z,;]\s+$", ctx_before) or any(ch.isupper() for ch in word[1:]):
                etype = "LOCATION" if re.search(r"\b(?:in|at|from|to|near)\s+$", ctx_before, re.IGNORECASE) else "ORGANIZATION"
            else:
                continue
        _add_entity(word, etype)

    # 4. Dates
    for dm in _DATE_REGEX.finditer(text):
        dval = re.sub(r"^(?:in|during|since|by|before|after)\s+", "", dm.group(0).strip(), flags=re.IGNORECASE)
        _add_entity(dval, "DATE")

    # 5. Monetary / percentage literals
    for mm in _MONEY_OR_PCT_REGEX.finditer(text):
        _add_entity(mm.group(0).strip(), "OTHER")

    known_entity_names = [e["name"] for e in entities]

    # 6. Sentence-level relational claim extraction
    # Split cleanly into sentences while respecting abbreviations
    protected = re.sub(
        r"\b(Dr|Mr|Mrs|Ms|Prof|Inc|Corp|Ltd|LLC|Co|St|vs|No|Fig|Ref|Dept|Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec|U\.S|U\.K|E\.U)\.",
        r"\1<PRD>",
        text,
    )
    protected = re.sub(r"(\d)\.(\d)", r"\1<PRD>\2", protected)
    sentences = [s.replace("<PRD>", ".").strip() for s in re.split(r"(?<=[.!?])\s+|\n+", protected) if s.strip()]

    # Build sorted verb alternation (longest first so "headquartered in" beats "in", "entered into" beats "entered")
    sorted_verbs = sorted(_RELATION_VERBS, key=lambda x: len(x[0]), reverse=True)
    verb_map = {v.lower(): norm for v, norm in sorted_verbs}
    verb_alt = "|".join(re.escape(v) for v, _ in sorted_verbs)

    aux_group = r"(?:(?:has|have|had|was|were|is|are|will|would|did|does|do)\s+)?"
    neg_group = r"(?:(not|never|no\s+longer|failed\s+to|refused\s+to)\s+)?"
    adv_group = r"(?:[a-z]{3,}ly\s+)?"
    clause_re = re.compile(
        rf"([^,;\n]{{2,90}}?)\s+{aux_group}{neg_group}{adv_group}({verb_alt})\s+([^.;\n]{{2,140}})",
        re.IGNORECASE,
    )

    for sent in sentences:
        sent_dates = _DATE_REGEX.findall(sent)
        sent_date = None
        if sent_dates:
            sent_date = re.sub(r"^(?:in|during|since|by|before|after)\s+", "", sent_dates[0].strip(), flags=re.IGNORECASE)

        for cm in clause_re.finditer(sent):
            raw_subj = cm.group(1).strip()
            neg_marker = cm.group(2)
            raw_verb = cm.group(3).strip().lower()
            raw_obj = cm.group(4).strip()

            # Trim "that ..." intro in subject if nested reporting clause like "X stated that Y acquired Z"
            if " that " in raw_subj.lower():
                raw_subj = re.split(r"\bthat\b", raw_subj, flags=re.IGNORECASE)[-1].strip()
            if "," in raw_subj:
                # Prefer clause right after comma if the prefix is an adverbial phrase
                after_comma = raw_subj.split(",")[-1].strip()
                if len(after_comma) >= 2:
                    raw_subj = after_comma

            subj = _clean_np(raw_subj, known_entity_names)
            if not subj or len(subj) < 2:
                continue

            # Trim trailing relative clauses or secondary verbs from object
            obj_head = re.split(r"\s+(?:that|which|who|where|while|although|because)\s+", raw_obj, maxsplit=1, flags=re.IGNORECASE)[0]
            obj_head = re.split(r",\s+(?:stating|noting|confirming|claiming|and\s+)", obj_head, maxsplit=1, flags=re.IGNORECASE)[0]
            non_date_entities = [e["name"] for e in entities if e.get("type") != "DATE"]
            obj = _clean_np(obj_head, non_date_entities, prefer_non_date=True)
            if not obj or len(obj) < 2:
                continue

            pred = verb_map.get(raw_verb, raw_verb.upper().replace(" ", "_"))
            is_negative = bool(neg_marker) or pred in {"DENIED", "REFUTED", "REJECTED", "DISPUTED", "CANCELLED"}
            polarity = "NEGATIVE" if is_negative else "POSITIVE"

            # Ensure clean subject/object entities exist if they look like proper entities
            if subj[0].isupper() and subj.lower() not in seen_names and len(subj.split()) <= 5:
                _add_entity(subj, _classify_entity(subj))
                known_entity_names.append(subj)
            if obj[0].isupper() and obj.lower() not in seen_names and len(obj.split()) <= 5:
                _add_entity(obj, _classify_entity(obj))
                known_entity_names.append(obj)

            exact_span = cm.group(0).strip()
            claims.append({
                "subject": subj,
                "predicate": pred,
                "object": obj,
                "polarity": polarity,
                "date": sent_date,
                "exact_span": exact_span,
                "confidence": 0.78,
            })

            if sent_date:
                events.append({
                    "label": f"{subj} {pred.lower().replace('_', ' ')} {obj}",
                    "date": sent_date,
                    "participants": [subj, obj],
                })

    # 7. Citations (Document refs, Exhibits, Cases, DOIs, arXiv, URLs)
    cite_patterns = [
        r"\b(?:Doc(?:ument)?|Exhibit|Ref(?:erence)?|Report|Case|Docket|Filing|Appendix|Section)\s*(?:No\.?|#|:)?\s*([A-Za-z0-9][A-Za-z0-9\-_./]{1,40})",
        r"\bCiting\s*:\s*([^\n,;]+)",
        r"\b(?:Report|Exhibit|FTC-EXHIBIT|DOC)-[A-Za-z0-9\-]+\b",
    ]
    seen_cites = set()
    for pat in cite_patterns:
        for c in re.finditer(pat, text, re.IGNORECASE):
            val = c.group(0).strip()
            if val and val.lower() not in seen_cites:
                seen_cites.add(val.lower())
                citations.append(val)

    return {
        "entities": entities[:40],
        "claims": claims[:25],
        "events": events[:20],
        "citations": citations[:15],
    }
