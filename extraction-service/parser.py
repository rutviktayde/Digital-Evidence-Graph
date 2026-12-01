import io
import os
import re
import shutil
import unicodedata
from typing import Dict, Any, List

try:
    from pypdf import PdfReader
    PYPDF_AVAILABLE = True
except ImportError:
    PYPDF_AVAILABLE = False

try:
    import docx
    DOCX_AVAILABLE = True
except ImportError:
    DOCX_AVAILABLE = False

try:
    from PIL import Image
    import pytesseract
    # Auto-detect Tesseract on common Windows install paths if not on PATH
    if not shutil.which("tesseract"):
        for candidate in [
            r"C:\Program Files\Tesseract-OCR\tesseract.exe",
            r"C:\Program Files (x86)\Tesseract-OCR\tesseract.exe",
        ]:
            if os.path.exists(candidate):
                pytesseract.pytesseract.tesseract_cmd = candidate
                break
    PIL_AVAILABLE = True
except ImportError:
    PIL_AVAILABLE = False


_LIGATURES = {
    "\ufb00": "ff",
    "\ufb01": "fi",
    "\ufb02": "fl",
    "\ufb03": "ffi",
    "\ufb04": "ffl",
    "\u2018": "'",
    "\u2019": "'",
    "\u201c": '"',
    "\u201d": '"',
    "\u2013": "-",
    "\u2014": "-",
    "\u00a0": " ",
    "\u200b": "",
    "\ufeff": "",
}
_LIGATURE_RE = re.compile("|".join(re.escape(k) for k in _LIGATURES))


def normalize_extracted_text(text: str) -> str:
    """Clean PDF/DOCX/OCR extraction artifacts while preserving real paragraph breaks."""
    if not text:
        return ""
    text = unicodedata.normalize("NFKC", text)
    text = _LIGATURE_RE.sub(lambda m: _LIGATURES[m.group(0)], text)
    text = text.replace("\r\n", "\n").replace("\r", "\n").replace("\x0c", "\n\n")

    # Fix hyphenated line-wraps common in multi-column PDFs: "corpora-\ntion" -> "corporation"
    text = re.sub(r"([A-Za-z]{2,})-\n([a-z]{2,})", r"\1\2", text)

    # Collapse excessive blank lines to double newline
    text = re.sub(r"\n{3,}", "\n\n", text)

    # Rejoin single line breaks inside prose paragraphs (common in PDFs/emails),
    # while keeping headings, bullets, numbered items, and metadata lines intact.
    raw_blocks = text.split("\n\n")
    cleaned_blocks: List[str] = []
    for block in raw_blocks:
        lines = [re.sub(r"[ \t]+", " ", ln).strip() for ln in block.split("\n")]
        lines = [ln for ln in lines if ln]
        if not lines:
            continue

        merged_lines: List[str] = []
        for ln in lines:
            is_structural = bool(
                re.match(r"^(?:[-*•●▪]|#+\s|\d+[.)]\s|[A-Za-z][A-Za-z\s]{1,25}:\s)", ln)
            )
            if not merged_lines:
                merged_lines.append(ln)
                continue
            prev = merged_lines[-1]
            prev_is_heading = (
                len(prev) < 70
                and not prev.endswith((".", "!", "?", ",", ";", ":"))
                and prev == prev.title()
            )
            if is_structural or prev_is_heading:
                merged_lines.append(ln)
            elif prev.endswith((".", "!", "?")) and re.match(r"^[A-Z0-9\"'(]", ln):
                # Sentence ended cleanly at line end; keep space join so paragraph stays coherent
                merged_lines[-1] = prev + " " + ln
            else:
                merged_lines[-1] = prev + " " + ln

        cleaned_blocks.append("\n".join(merged_lines))

    return "\n\n".join(cleaned_blocks).strip()


def _decode_text_bytes(file_bytes: bytes) -> tuple[str, str]:
    """Decode text bytes with BOM / UTF-16 / UTF-8 / Windows-1252 detection."""
    if file_bytes.startswith(b"\xff\xfe") or file_bytes.startswith(b"\xfe\xff"):
        return file_bytes.decode("utf-16", errors="replace"), "utf-16"
    if file_bytes.startswith(b"\xef\xbb\xbf"):
        return file_bytes.decode("utf-8-sig", errors="replace"), "utf-8-sig"
    for enc in ("utf-8", "cp1252", "latin-1"):
        try:
            return file_bytes.decode(enc), enc
        except UnicodeDecodeError:
            continue
    return file_bytes.decode("utf-8", errors="replace"), "utf-8-replace"


def _ocr_pdf_page(page) -> str:
    """Attempt OCR on embedded images inside a scanned PDF page."""
    if not PIL_AVAILABLE:
        return ""
    texts: List[str] = []
    try:
        for img_obj in getattr(page, "images", []):
            try:
                img = Image.open(io.BytesIO(img_obj.data))
                t = pytesseract.image_to_string(img)
                if t and t.strip():
                    texts.append(t.strip())
            except Exception:
                continue
    except Exception:
        return ""
    return "\n".join(texts)


def extract_content(file_bytes: bytes, filename: str, mime: str = "") -> Dict[str, Any]:
    """
    Extracts text, pages, and format-specific metadata from any file format:
    PDF, DOCX, TXT/CSV/MD/JSON/EML/HTML, or Image (OCR).
    """
    lower = (filename or "document.txt").lower()
    mime_lower = (mime or "").lower()
    result: Dict[str, Any] = {
        "filename": filename,
        "format": "TXT",
        "page_count": 1,
        "pages": [],
        "raw_text": "",
        "meta": {},
    }

    is_pdf = lower.endswith(".pdf") or "pdf" in mime_lower or file_bytes[:4] == b"%PDF"
    is_docx = lower.endswith(".docx") or "wordprocessingml" in mime_lower
    is_legacy_doc = lower.endswith(".doc") and not is_docx
    is_image = any(lower.endswith(ext) for ext in (".png", ".jpg", ".jpeg", ".webp", ".tiff", ".tif", ".bmp")) or mime_lower.startswith("image/")

    if is_pdf:
        result["format"] = "PDF"
        if not PYPDF_AVAILABLE:
            raise RuntimeError("PDF parser library 'pypdf' is not installed. Run: pip install pypdf")

        reader = PdfReader(io.BytesIO(file_bytes))
        if reader.is_encrypted:
            try:
                dec_res = reader.decrypt("")
                if dec_res == 0:
                    raise RuntimeError(f"PDF '{filename}' is password-protected and cannot be decrypted.")
            except Exception as dec_err:
                raise RuntimeError(f"PDF '{filename}' is encrypted: {dec_err}") from dec_err

        result["page_count"] = max(1, len(reader.pages))
        pages_data = []
        full_text = []
        ocr_pages = 0
        for idx, page in enumerate(reader.pages):
            try:
                page_text = page.extract_text() or ""
            except Exception:
                page_text = ""

            if not page_text.strip():
                ocr_text = _ocr_pdf_page(page)
                if ocr_text.strip():
                    page_text = ocr_text
                    ocr_pages += 1

            cleaned_page = normalize_extracted_text(page_text)
            pages_data.append({
                "page_number": idx + 1,
                "text": cleaned_page,
            })
            if cleaned_page:
                full_text.append(cleaned_page)

        result["pages"] = pages_data
        result["raw_text"] = "\n\n".join(full_text)
        result["meta"] = {
            "producer": str(reader.metadata.producer) if reader.metadata and reader.metadata.producer else "Unknown",
            "is_encrypted": bool(reader.is_encrypted),
            "ocr_pages": ocr_pages,
        }

    elif is_docx:
        result["format"] = "DOCX"
        if not DOCX_AVAILABLE:
            raise RuntimeError("DOCX parser library 'python-docx' is not installed. Run: pip install python-docx")

        doc = docx.Document(io.BytesIO(file_bytes))
        paragraphs: List[str] = []

        # Include headers/footers if non-empty
        seen_hf = set()
        for section in doc.sections:
            for hf in (section.header, section.footer):
                for p in hf.paragraphs:
                    txt = p.text.strip()
                    if txt and txt not in seen_hf:
                        seen_hf.add(txt)
                        paragraphs.append(txt)

        for p in doc.paragraphs:
            if p.text and p.text.strip():
                paragraphs.append(p.text.strip())

        for table in doc.tables:
            for row in table.rows:
                # Deduplicate horizontally merged cells referencing the same _tc element
                seen_cells = set()
                row_vals = []
                for cell in row.cells:
                    if id(cell._tc) in seen_cells:
                        continue
                    seen_cells.add(id(cell._tc))
                    cell_txt = re.sub(r"\s+", " ", cell.text.strip())
                    if cell_txt:
                        row_vals.append(cell_txt)
                if row_vals:
                    paragraphs.append(" | ".join(row_vals))

        cleaned = normalize_extracted_text("\n\n".join(paragraphs))
        result["raw_text"] = cleaned
        result["page_count"] = max(1, len(paragraphs) // 12)
        result["pages"] = [{"page_number": 1, "text": cleaned}]
        result["meta"] = {"paragraph_count": len(paragraphs)}

    elif is_legacy_doc:
        result["format"] = "DOC"
        if file_bytes[:2] == b"PK":
            # Actually a .docx misnamed as .doc
            return extract_content(file_bytes, filename + "x", mime)
        raise RuntimeError(f"Legacy binary .doc format ('{filename}') is not supported. Please convert to .docx or .pdf.")

    elif is_image:
        result["format"] = "IMAGE"
        ocr_text = ""
        meta: Dict[str, Any] = {"engine": "none"}
        if PIL_AVAILABLE:
            try:
                img = Image.open(io.BytesIO(file_bytes))
                meta["dimensions"] = f"{img.width}x{img.height}"
                meta["mode"] = img.mode
                try:
                    ocr_text = pytesseract.image_to_string(img)
                    meta["engine"] = "tesseract"
                except Exception as ocr_err:
                    meta["ocr_notice"] = f"OCR engine fallback: {str(ocr_err)}"
                    ocr_text = f"[Image Document: {filename} ({img.width}x{img.height})]"
            except Exception as e:
                meta["error"] = str(e)
                ocr_text = f"[Image Document: {filename}]"
        else:
            ocr_text = f"[Image Document: {filename}]"

        cleaned = normalize_extracted_text(ocr_text)
        result["raw_text"] = cleaned
        result["pages"] = [{"page_number": 1, "text": cleaned}]
        result["meta"] = meta

    else:
        # Guard against unrecognized binary uploads
        if b"\x00" in file_bytes[:4096] and not (file_bytes.startswith(b"\xff\xfe") or file_bytes.startswith(b"\xfe\xff")):
            raise RuntimeError(f"Unsupported binary file format for '{filename}'.")

        result["format"] = "TXT"
        text, enc = _decode_text_bytes(file_bytes)
        if lower.endswith((".html", ".htm")):
            text = re.sub(r"<(script|style)[^>]*>.*?</\1>", " ", text, flags=re.IGNORECASE | re.DOTALL)
            text = re.sub(r"<[^>]+>", "\n", text)
        cleaned = normalize_extracted_text(text)
        result["raw_text"] = cleaned
        result["pages"] = [{"page_number": 1, "text": cleaned}]
        result["meta"] = {"encoding": enc}

    return result
