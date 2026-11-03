import os
import json
from parser import extract_content
from chunker import create_chunks
from span_verifier import verify_and_locate_span
from ollama_client import extract_from_chunk_ollama
from sqlite_mirror import init_sqlite_db

def test_full_pipeline():
    sample_text = """
    Acme Corporation officially announced the launch of Project Titan on January 15, 2024.
    CEO John Smith confirmed that Acme Corporation acquired Nexus Tech for $50 Million in Delaware.
    According to Document Ref: Exhibit-A, the product release was scheduled for March 2024.
    However, Dr. Alice Vance denied that Nexus Tech had received the authorization.
    """

    print("--- 1. Testing Parser ---")
    parsed = extract_content(sample_text.encode("utf-8"), "investigation_report.txt", "text/plain")
    assert parsed["format"] == "TXT"
    assert len(parsed["raw_text"]) > 100
    print(f"Parser OK: {parsed['filename']} parsed successfully.")

    print("--- 2. Testing Chunker ---")
    chunks = create_chunks(parsed, max_chunk_chars=300)
    assert len(chunks) >= 1
    print(f"Chunker OK: Created {len(chunks)} chunks.")

    print("--- 3. Testing Span Verifier ---")
    span = verify_and_locate_span(sample_text, "Acme Corporation")
    assert span is not None
    assert span["start"] >= 0
    print(f"Span Verifier OK: Located span {span}")

    print("--- 4. Testing Extractor (LLM & Heuristic Guardrail) ---")
    extracted = extract_from_chunk_ollama(chunks[0]["text"])
    entities = extracted["entities"]
    claims = extracted["claims"]
    print(f"Extractor OK: Discovered {len(entities)} entities, {len(claims)} claims.")
    for e in entities:
        print(f"  Entity: {e.get('name')} [{e.get('type')}] - Span: {e.get('span')}")
    for c in claims:
        print(f"  Claim: {c.get('subject')} -> {c.get('predicate')} -> {c.get('object')} ({c.get('polarity')})")

    print("--- 5. Testing SQLite DBMS Mirror ---")
    db_path = init_sqlite_db()
    assert os.path.exists(db_path)
    print(f"SQLite DBMS Mirror OK: Verified at {db_path}")

    print("\n ALL EXTRACTION & DATA PIPELINE TESTS PASSED!")

if __name__ == "__main__":
    test_full_pipeline()
