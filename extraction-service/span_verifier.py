"""
Exact span verification utility.
Only accepts case‑sensitive exact substring matches.
Returns {"start": int, "end": int} or None.
"""

from typing import Dict, Optional

def verify_and_locate_span(chunk_text: str, surface_text: str) -> Optional[Dict[str, int]]:
    """Return the start/end offsets of *surface_text* within *chunk_text*.

    * Returns None for empty inputs, whitespace‑only inputs, or when the exact
      case‑sensitive substring is not found.
    * If the exact text occurs multiple times, returns None to avoid guessing.
    """
    if not chunk_text or not surface_text:
        return None
    if not surface_text.strip():
        return None
    idx = chunk_text.find(surface_text)
    if idx == -1:
        return None
    # check for additional occurrences
    if chunk_text.find(surface_text, idx + 1) != -1:
        return None
    return {"start": idx, "end": idx + len(surface_text)}
