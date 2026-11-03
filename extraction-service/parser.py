import io
import os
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
    PIL_AVAILABLE = True
except ImportError:
    PIL_AVAILABLE = False


def extract_content(file_bytes: bytes, filename: str, mime: str = "") -> Dict[str, Any]:
    """
    Extracts text, pages, and format-specific metadata from any file format:
    PDF, DOCX, TXT, or Image (OCR).
    """
    lower = filename.lower()
    result = {
        "filename": filename,
        "format": "TXT",
        "page_count": 1,
        "pages": [],
        "raw_text": "",
        "meta": {}
    }

    if lower.endswith(".pdf") or "pdf" in mime.lower():
        result["format"] = "PDF"
        if PYPDF_AVAILABLE:
            reader = PdfReader(io.BytesIO(file_bytes))
            result["page_count"] = len(reader.pages)
            pages_data = []
            full_text = []
            for idx, page in enumerate(reader.pages):
                page_text = page.extract_text() or ""
                pages_data.append({
                    "page_number": idx + 1,
                    "text": page_text
                })
                full_text.append(page_text)
            result["pages"] = pages_data
            result["raw_text"] = "\n\n".join(full_text)
            result["meta"] = {
                "producer": reader.metadata.producer if reader.metadata else "Unknown",
                "is_encrypted": reader.is_encrypted
            }
        else:
            result["raw_text"] = file_bytes.decode("utf-8", errors="replace")

    elif lower.endswith(".docx") or lower.endswith(".doc"):
        result["format"] = "DOCX"
        if DOCX_AVAILABLE:
            doc = docx.Document(io.BytesIO(file_bytes))
            paragraphs = [p.text for p in doc.paragraphs if p.text.strip()]
            for table in doc.tables:
                for row in table.rows:
                    row_text = " | ".join(cell.text.strip() for cell in row.cells)
                    if row_text:
                        paragraphs.append(row_text)
            result["raw_text"] = "\n\n".join(paragraphs)
            result["page_count"] = max(1, len(paragraphs) // 5)
            result["pages"] = [{"page_number": 1, "text": result["raw_text"]}]
            result["meta"] = {"paragraph_count": len(paragraphs)}
        else:
            result["raw_text"] = file_bytes.decode("utf-8", errors="replace")

    elif any(lower.endswith(ext) for ext in [".png", ".jpg", ".jpeg", ".webp", ".tiff", ".bmp"]):
        result["format"] = "IMAGE"
        ocr_text = ""
        meta = {"engine": "none"}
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
        result["raw_text"] = ocr_text
        result["pages"] = [{"page_number": 1, "text": ocr_text}]
        result["meta"] = meta

    else:
        # Default text/markdown/csv
        result["format"] = "TXT"
        try:
            text = file_bytes.decode("utf-8")
        except UnicodeDecodeError:
            text = file_bytes.decode("latin-1", errors="replace")
        result["raw_text"] = text
        result["pages"] = [{"page_number": 1, "text": text}]
        result["meta"] = {"encoding": "utf-8"}

    return result
