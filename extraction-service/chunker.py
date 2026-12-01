import re
from typing import Dict, Any, List


def _split_sentences(text: str) -> List[str]:
    """Split text into sentences without breaking common abbreviations or decimals."""
    if not text:
        return []
    # Protect common abbreviations and initials from naive period splitting
    protected = re.sub(
        r"\b(Dr|Mr|Mrs|Ms|Prof|Inc|Corp|Ltd|LLC|Co|St|vs|No|Fig|Ref|Dept|Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec|U\.S|U\.K|E\.U)\.",
        r"\1<PRD>",
        text,
    )
    protected = re.sub(r"\b([A-Z])\.", r"\1<PRD>", protected)
    protected = re.sub(r"(\d)\.(\d)", r"\1<PRD>\2", protected)

    parts = re.split(r"(?<=[.!?])\s+(?=[A-Z0-9\"'(])|\n+", protected)
    return [p.replace("<PRD>", ".").strip() for p in parts if p.strip()]


def create_chunks(
    parsed_doc: Dict[str, Any],
    max_chunk_chars: int = 1800,
    overlap_chars: int = 180,
) -> List[Dict[str, Any]]:
    """
    Splits document text into coherent, sentence-aware, overlapping chunks while
    preserving page numbers, paragraph sequence, and merging short headings/lines
    so real-world multi-page documents do not produce dozens of tiny LLM calls.
    """
    chunks: List[Dict[str, Any]] = []
    seq = 1
    pages = parsed_doc.get("pages", [])

    if not pages:
        pages = [{"page_number": 1, "text": parsed_doc.get("raw_text", "")}]

    for p in pages:
        page_num = p.get("page_number", 1)
        page_text = p.get("text", "")
        paragraphs = [para.strip() for para in page_text.split("\n\n") if para.strip()]

        if not paragraphs and page_text.strip():
            paragraphs = [page_text.strip()]

        if not paragraphs:
            continue

        # Merge adjacent short paragraphs/headings on the same page up to max_chunk_chars
        merged_blocks: List[tuple[int, str]] = []
        current_buf: List[str] = []
        current_len = 0
        start_para_idx = 1

        for p_idx, para in enumerate(paragraphs):
            p_len = len(para)
            if p_len > max_chunk_chars:
                if current_buf:
                    merged_blocks.append((start_para_idx, "\n\n".join(current_buf)))
                    current_buf = []
                    current_len = 0
                merged_blocks.append((p_idx + 1, para))
                start_para_idx = p_idx + 2
                continue

            projected = current_len + (2 if current_buf else 0) + p_len
            if projected <= max_chunk_chars:
                if not current_buf:
                    start_para_idx = p_idx + 1
                current_buf.append(para)
                current_len = projected
            else:
                merged_blocks.append((start_para_idx, "\n\n".join(current_buf)))
                current_buf = [para]
                current_len = p_len
                start_para_idx = p_idx + 1

        if current_buf:
            merged_blocks.append((start_para_idx, "\n\n".join(current_buf)))

        for para_num, block in merged_blocks:
            if len(block) <= max_chunk_chars:
                kind = "HEADING" if len(block) < 80 and not block.endswith((".", ":", ";", "!", "?")) else "PARAGRAPH"
                chunks.append({
                    "seq": seq,
                    "kind": kind,
                    "text": block,
                    "charCount": len(block),
                    "location": {
                        "page": page_num,
                        "paragraph": para_num,
                    },
                })
                seq += 1
            else:
                # Sentence-aware sub-chunking for very long paragraphs
                sentences = _split_sentences(block)
                if not sentences:
                    sentences = [block]

                sub_idx = 1
                curr_sents: List[str] = []
                curr_len = 0

                def _emit_slice(sents: List[str], part_idx: int) -> None:
                    nonlocal seq
                    slice_text = " ".join(sents).strip()
                    if not slice_text:
                        return
                    chunks.append({
                        "seq": seq,
                        "kind": "PARAGRAPH",
                        "text": slice_text,
                        "charCount": len(slice_text),
                        "location": {
                            "page": page_num,
                            "paragraph": para_num,
                            "subPart": str(part_idx),
                        },
                    })
                    seq += 1

                for sent in sentences:
                    if len(sent) > max_chunk_chars:
                        # Flush current buffer first
                        if curr_sents:
                            _emit_slice(curr_sents, sub_idx)
                            sub_idx += 1
                            curr_sents = []
                            curr_len = 0
                        # Character split fallback for single mega-sentence (e.g. raw tables/logs)
                        start = 0
                        while start < len(sent):
                            end = min(start + max_chunk_chars, len(sent))
                            if end < len(sent):
                                last_space = sent.rfind(" ", start, end)
                                if last_space > start + max_chunk_chars // 2:
                                    end = last_space
                            piece = sent[start:end].strip()
                            if piece:
                                _emit_slice([piece], sub_idx)
                                sub_idx += 1
                            if end >= len(sent):
                                break
                            start = max(end - overlap_chars, start + 1)
                        continue

                    added = len(sent) + (1 if curr_sents else 0)
                    if curr_len + added <= max_chunk_chars:
                        curr_sents.append(sent)
                        curr_len += added
                    else:
                        _emit_slice(curr_sents, sub_idx)
                        sub_idx += 1
                        # Carry trailing overlap sentences up to overlap_chars
                        overlap_sents: List[str] = []
                        ov_len = 0
                        for prev_s in reversed(curr_sents):
                            if ov_len + len(prev_s) + 1 <= overlap_chars:
                                overlap_sents.insert(0, prev_s)
                                ov_len += len(prev_s) + 1
                            else:
                                break
                        curr_sents = overlap_sents + [sent]
                        curr_len = sum(len(s) for s in curr_sents) + max(0, len(curr_sents) - 1)

                if curr_sents:
                    _emit_slice(curr_sents, sub_idx)

    if not chunks:
        raw = parsed_doc.get("raw_text", "").strip()
        chunks.append({
            "seq": 1,
            "kind": "PARAGRAPH",
            "text": raw,
            "charCount": len(raw),
            "location": {"page": 1, "paragraph": 1},
        })

    return chunks
