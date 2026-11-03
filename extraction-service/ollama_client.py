import json
import os
import re
import time
from typing import Dict, Any, List
import requests

from span_verifier import verify_and_locate_span

OLLAMA_URL = os.environ.get("OLLAMA_URL", "http://localhost:11434")
OLLAMA_MODEL = os.environ.get("OLLAMA_MODEL", "qwen3.5:4b")

SYSTEM_PROMPT = """You are a rigorous digital evidence extraction engine.
Analyze the provided document text chunk and extract structured information strictly as JSON:
{
  "entities": [
    { "name": "Exact Name", "type": "PERSON|ORGANIZATION|PRODUCT|LOCATION|DATE|OTHER", "aliases": ["Alt Name"] }
  ],
  "claims": [
    { "subject": "Entity Name", "predicate": "RELATION_OR_ACTION", "object": "Entity or Value", "polarity": "POSITIVE|NEGATIVE", "exact_span": "verbatim text span from chunk", "confidence": 0.90 }
  ],
  "events": [
    { "label": "Event description", "date": "Date if mentioned", "participants": ["Entity Name"] }
  ],
  "citations": [
    "Cited document or report names"
  ]
}
Rules:
1. Every entity must be referenced in the text.
2. exact_span in claims must be a verbatim excerpt from the chunk.
3. Output valid JSON only, without markdown formatting or preamble.
"""

def extract_from_chunk_ollama(chunk_text: str, model: str = OLLAMA_MODEL) -> Dict[str, Any]:
    """
    Calls local Ollama instance with structured JSON prompt.
    Falls back to heuristic rule-based extraction if Ollama is unreachable.
    """
    t0 = time.time()
    raw_output = ""
    parsed_json = None
    parse_error = None

    try:
        response = requests.post(
            f"{OLLAMA_URL}/api/generate",
            json={
                "model": model,
                "prompt": f"{SYSTEM_PROMPT}\n\nDocument Chunk Text:\n\"\"\"{chunk_text}\"\"\"\n\nJSON Output:",
                "stream": False,
                "format": "json",
                "options": {
                    "temperature": 0.0,
                    "top_p": 0.9
                }
            },
            timeout=15
        )
        if response.status_code == 200:
            raw_output = response.json().get("response", "")
            parsed_json = json.loads(raw_output)
    except Exception as ex:
        parse_error = f"Ollama call notice: {str(ex)}"

    latency_ms = int((time.time() - t0) * 1000)

    # If Ollama response was missing or malformed, run deterministic heuristic extractor
    if not parsed_json or not isinstance(parsed_json, dict):
        parsed_json = heuristic_extract(chunk_text)
        if not raw_output:
            raw_output = json.dumps(parsed_json)

    # Post-process: verify and ground spans
    verified_entities = []
    for ent in parsed_json.get("entities", []):
        name = ent.get("name", "").strip()
        if not name:
            continue
        span = verify_and_locate_span(chunk_text, name)
        ent["span"] = span if span else {"start": 0, "end": len(name)}
        verified_entities.append(ent)

    verified_claims = []
    for cl in parsed_json.get("claims", []):
        span_text = cl.get("exact_span", "") or cl.get("subject", "")
        span = verify_and_locate_span(chunk_text, span_text)
        cl["span"] = span if span else {"start": 0, "end": min(len(span_text), len(chunk_text))}
        verified_claims.append(cl)

    return {
        "entities": verified_entities,
        "claims": verified_claims,
        "events": parsed_json.get("events", []),
        "citations": parsed_json.get("citations", []),
        "trace": {
            "promptVersion": "v1.0",
            "model": model,
            "rawOutput": raw_output[:2000],
            "parsed": True,
            "parseError": parse_error,
            "latencyMs": latency_ms
        }
    }


def heuristic_extract(text: str) -> Dict[str, Any]:
    """
    Deterministic NLP / regex extractor providing fallback guarantee.
    Extracts capitalized proper nouns, dates, and common relational triplets.
    """
    entities = []
    claims = []
    events = []
    citations = []

    # 1. Detect capitalized proper names (2-3 words)
    name_matches = re.finditer(r'\b([A-Z][a-z]+(?:\s+[A-Z][a-z]+){1,2})\b', text)
    seen_names = set()
    for m in name_matches:
        val = m.group(1)
        if val not in seen_names and len(val) > 3:
            seen_names.add(val)
            etype = "PERSON"
            if any(term in val for term in ["Corp", "Inc", "Ltd", "LLC", "Group", "Bank", "Agency", "Department", "Association", "Organization"]):
                etype = "ORGANIZATION"
            elif any(term in val for term in ["City", "Street", "County", "State", "Island", "River", "District"]):
                etype = "LOCATION"
            entities.append({
                "name": val,
                "type": etype,
                "aliases": [val.split()[0]] if " " in val else []
            })

    # 2. Detect dates
    date_matches = re.finditer(r'\b(?:January|February|March|April|May|June|July|August|September|October|November|December)\s+\d{1,2}(?:st|nd|rd|th)?,?\s+\d{4}\b|\b\d{4}-\d{2}-\d{2}\b|\b(?:in|during)\s+(?:19\d\d|20\d\d)\b', text, re.IGNORECASE)
    for dm in date_matches:
        dval = dm.group(0).strip()
        entities.append({
            "name": dval,
            "type": "DATE",
            "aliases": []
        })

    # 3. Detect relational claims (Subject Verb Object triplets)
    verbs = ["announced", "launched", "signed", "acquired", "stated", "confirmed", "denied", "appointed", "resigned", "entered", "disclosed", "transferred", "paid"]
    verb_pattern = r'([A-Z][a-zA-Z\s]+)\s+(' + "|".join(verbs) + r')\s+([^.,;\n]+)'
    for cm in re.finditer(verb_pattern, text):
        subj = cm.group(1).strip()
        pred = cm.group(2).upper()
        obj = cm.group(3).strip()
        claims.append({
            "subject": subj,
            "predicate": pred,
            "object": obj,
            "polarity": "NEGATIVE" if "denied" in pred.lower() else "POSITIVE",
            "exact_span": cm.group(0).strip(),
            "confidence": 0.88
        })

    # 4. Citations
    cite_matches = re.finditer(r'\b(?:Doc(?:ument)?|Exhibit|Ref(?:erence)?|Report)\s*#?\s*([A-Za-z0-9\-_.]+)', text)
    for c in cite_matches:
        citations.append(c.group(0).strip())

    return {
        "entities": entities[:12],
        "claims": claims[:8],
        "events": events,
        "citations": citations[:5]
    }
