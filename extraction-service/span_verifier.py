from typing import Dict, Any, Optional

def verify_and_locate_span(chunk_text: str, surface_text: str) -> Optional[Dict[str, int]]:
    """
    Anti-hallucination guardrail:
    Verifies that the extracted surface text or claim span exists verbatim in the chunk text.
    Returns { "start": int, "end": int } or None if missing.
    """
    if not chunk_text or not surface_text:
        return None

    # Exact match
    idx = chunk_text.find(surface_text)
    if idx != -1:
        return {"start": idx, "end": idx + len(surface_text)}

    # Case-insensitive match fallback
    idx_lower = chunk_text.lower().find(surface_text.lower())
    if idx_lower != -1:
        return {"start": idx_lower, "end": idx_lower + len(surface_text)}

    # Substring / trimmed token match fallback
    cleaned = surface_text.strip(".,;:\"'()[]{}")
    if cleaned and len(cleaned) > 2:
        idx_clean = chunk_text.lower().find(cleaned.lower())
        if idx_clean != -1:
            return {"start": idx_clean, "end": idx_clean + len(cleaned)}

    return None
