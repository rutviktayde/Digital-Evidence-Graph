from typing import Dict, Any, List

def create_chunks(parsed_doc: Dict[str, Any], max_chunk_chars: int = 600, overlap_chars: int = 80) -> List[Dict[str, Any]]:
    """
    Splits document text into manageable, overlapping chunks while preserving page numbers and paragraph sequence.
    """
    chunks = []
    seq = 1
    pages = parsed_doc.get("pages", [])

    if not pages:
        pages = [{"page_number": 1, "text": parsed_doc.get("raw_text", "")}]

    for p in pages:
        page_num = p.get("page_number", 1)
        page_text = p.get("text", "")
        paragraphs = [para.strip() for para in page_text.split("\n\n") if para.strip()]

        if not paragraphs:
            if page_text.strip():
                paragraphs = [page_text.strip()]

        for p_idx, para in enumerate(paragraphs):
            if len(para) <= max_chunk_chars:
                kind = "HEADING" if len(para) < 80 and not para.endswith((".", ":", ";")) else "PARAGRAPH"
                chunks.append({
                    "seq": seq,
                    "kind": kind,
                    "text": para,
                    "charCount": len(para),
                    "location": {
                        "page": page_num,
                        "paragraph": p_idx + 1
                    }
                })
                seq += 1
            else:
                # Sub-chunk long paragraph with overlap
                start = 0
                sub_idx = 1
                while start < len(para):
                    end = min(start + max_chunk_chars, len(para))
                    # Avoid breaking in the middle of a word if possible
                    if end < len(para):
                        last_space = para.rfind(" ", start, end)
                        if last_space > start + max_chunk_chars // 2:
                            end = last_space

                    slice_text = para[start:end].strip()
                    if slice_text:
                        chunks.append({
                            "seq": seq,
                            "kind": "PARAGRAPH",
                            "text": slice_text,
                            "charCount": len(slice_text),
                            "location": {
                                "page": page_num,
                                "paragraph": p_idx + 1,
                                "sub_part": sub_idx
                            }
                        })
                        seq += 1
                        sub_idx += 1

                    if end >= len(para):
                        break
                    start = max(end - overlap_chars, start + 1)

    if not chunks:
        # Fallback empty chunk
        chunks.append({
            "seq": 1,
            "kind": "PARAGRAPH",
            "text": parsed_doc.get("raw_text", "").strip(),
            "charCount": len(parsed_doc.get("raw_text", "").strip()),
            "location": {"page": 1, "paragraph": 1}
        })

    return chunks
