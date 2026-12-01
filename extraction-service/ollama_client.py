import json
import os
import re
import time
from typing import Dict, Any, List, Optional
import requests

from span_verifier import verify_and_locate_span

OLLAMA_URL = os.environ.get("OLLAMA_URL", "http://localhost:11434")
DEFAULT_OLLAMA_MODEL = os.environ.get("OLLAMA_MODEL", "qwen3.5:4b")
OLLAMA_MODEL = DEFAULT_OLLAMA_MODEL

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
    except Exception as e:
        pass

    _active_model = DEFAULT_OLLAMA_MODEL
    return _active_model


def extract_from_chunk_ollama(chunk_text: str, model: Optional[str] = None) -> Dict[str, Any]:
    """
    Calls local Ollama instance with structured JSON prompt.
    Falls back to heuristic rule-based extraction if Ollama is unreachable.
    """
    target_model = model or get_best_available_model()
    t0 = time.time()
    raw_output = ""
    parsed_json = None
    parse_error = None

    try:
        # Build request payload – disable thinking and allocate a generous token budget
        print(f"[Ollama LLM] Sending {len(chunk_text)} chars to model '{target_model}' (think=False, num_predict=1500)...")
        payload = {
            "model": target_model,
            "prompt": f"{SYSTEM_PROMPT}\n\nDocument Chunk Text:\n\"\"\"{chunk_text}\"\"\"\n\nJSON Output:",
            "stream": False,
            "format": "json",
            "think": False,
            "options": {
                "temperature": 0.0,
                "top_p": 0.9,
                "num_predict": 1500
            }
        }
        response = requests.post(
            f"{OLLAMA_URL}/api/generate",
            json=payload,
            timeout=120
        )
        if response.status_code == 200:
            raw_output = response.json().get("response", "")
            if not raw_output:
                parse_error = "Empty response from Ollama"
                parsed_json = None
            else:
                try:
                    parsed_json = json.loads(raw_output)
                    print(f"[Ollama LLM] Model '{target_model}' responded in {int((time.time() - t0)*1000)}ms")
                except json.JSONDecodeError as je:
                    parse_error = f"JSON decode error: {je}"
                    parsed_json = None
        else:
            parse_error = f"Ollama HTTP {response.status_code}: {response.text[:200]}"
    except requests.exceptions.Timeout as toe:
        parse_error = f"Ollama timeout after 120s: {toe}"
    except requests.exceptions.ConnectionError as ce:
        parse_error = f"Ollama connection error: {ce}"
    except Exception as ex:
        parse_error = f"Ollama unexpected error: {ex}"

    latency_ms = int((time.time() - t0) * 1000)

    # Determine whether Ollama succeeded in returning a valid JSON dict without parse errors
    ollama_success = parsed_json is not None and isinstance(parsed_json, dict) and not parse_error
    # If Ollama response was missing or malformed, run deterministic heuristic extractor
    if not ollama_success:
        print(f"[Ollama Notice] {parse_error or 'No response'}. Using NLP extraction fallback.")
        parsed_json = heuristic_extract(chunk_text)
        # Do NOT fabricate raw output – keep raw_output as empty string if no Ollama response



    # Post-process: verify and ground spans
    verified_entities = []
    verified_claims = []
    if ollama_success:
        for ent in parsed_json.get("entities", []):
            name = ent.get("name", "")
            if not name:
                continue
            span = verify_and_locate_span(chunk_text, name)
            ent["span"] = span
            verified_entities.append(ent)
        for cl in parsed_json.get("claims", []):
            span_text = cl.get("exact_span", "")
            span = verify_and_locate_span(chunk_text, span_text) if span_text else None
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
        "events": parsed_json.get("events", []),
        "citations": parsed_json.get("citations", []),
        "trace": {
            "promptVersion": "v1.2",
            "model": target_model,
            "extractionMethod": "OLLAMA" if ollama_success else "HEURISTIC",
            "rawOutput": raw_output[:2000],
            "parsed": bool(ollama_success),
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
            "confidence": 0.90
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
