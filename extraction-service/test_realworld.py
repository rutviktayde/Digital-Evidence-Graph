import io
import json
import unittest
from unittest.mock import patch, Mock

from parser import extract_content, normalize_extracted_text
from chunker import create_chunks
from ollama_client import extract_from_chunk_ollama, heuristic_extract


class TestRealWorldExtraction(unittest.TestCase):

    def test_pdf_line_wrap_and_hyphenation_normalization(self):
        messy = (
            "Acme Corpora-\ntion announced on Jan. 15, 2024 that it\n"
            "acquired Nexus Tech for $50 Million.\r\n\r\n"
            "In addition, Dr. Alice Vance\u00a0confirmed the\ufb01ling in Delaware."
        )
        cleaned = normalize_extracted_text(messy)
        self.assertIn("Acme Corporation announced on Jan. 15, 2024 that it acquired Nexus Tech", cleaned)
        self.assertIn("confirmed thefiling" if "the\ufb01ling" in messy else "filing", cleaned)
        self.assertNotIn("Corpora-\ntion", cleaned)

    def test_utf8_bom_and_cp1252_text_decoding(self):
        bom_bytes = "\ufeffMicrosoft partnered with OpenAI in 2023.".encode("utf-8")
        parsed = extract_content(bom_bytes, "notes.txt", "text/plain")
        self.assertEqual(parsed["format"], "TXT")
        self.assertTrue(parsed["raw_text"].startswith("Microsoft partnered"))

        cp1252_bytes = "Apple\x92s acquisition of Beats".encode("latin-1")
        parsed_cp = extract_content(cp1252_bytes, "legacy.txt", "text/plain")
        self.assertIn("Apple", parsed_cp["raw_text"])

    def test_binary_file_rejected_cleanly(self):
        with self.assertRaises(RuntimeError):
            extract_content(b"\x00\x01\x02\x03\x00\x00binaryblob", "unknown.bin", "application/octet-stream")

    def test_chunker_merges_headings_and_preserves_sentences(self):
        text = (
            "1. Executive Summary\n\n"
            "Google acquired DeepMind in 2014. Microsoft invested in OpenAI in 2019.\n\n"
            + ("Amazon expanded AWS operations in Europe. " * 60)
        )
        parsed = extract_content(text.encode("utf-8"), "report.txt", "text/plain")
        chunks = create_chunks(parsed, max_chunk_chars=600, overlap_chars=100)
        self.assertGreaterEqual(len(chunks), 3)
        # First chunk should merge short heading with first paragraph rather than isolating a 20-char chunk
        self.assertIn("1. Executive Summary", chunks[0]["text"])
        self.assertIn("Google acquired DeepMind in 2014.", chunks[0]["text"])
        # Sequential numbering
        self.assertEqual([c["seq"] for c in chunks], list(range(1, len(chunks) + 1)))

    def test_heuristic_real_world_prose_extraction(self):
        prose = (
            "However, Microsoft did not acquire Discord in 2021. "
            "Meanwhile, NASA partnered with SpaceX on March 14, 2024 in Florida. "
            "Dr. Elena Rostova was appointed Director at CERN."
        )
        res = heuristic_extract(prose)
        names = {e["name"] for e in res["entities"]}
        self.assertIn("Microsoft", names)
        self.assertIn("Discord", names)
        self.assertIn("NASA", names)
        self.assertIn("SpaceX", names)
        self.assertNotIn("However", names)
        self.assertNotIn("Meanwhile", names)

        preds = {(c["subject"], c["predicate"], c["polarity"]) for c in res["claims"]}
        self.assertIn(("Microsoft", "ACQUIRED", "NEGATIVE"), preds)
        self.assertTrue(any(c["predicate"] == "PARTNERED_WITH" and c["date"] == "March 14, 2024" for c in res["claims"]))

    @patch("requests.post")
    def test_ollama_code_fence_and_multiline_span_recovery(self, mock_post):
        chunk = "Acme Corporation acquired\nNexus Tech on January 15, 2024."
        llm_payload = {
            "entities": [
                {"name": "Acme Corporation", "type": "ORGANIZATION", "aliases": ["Acme"]},
                {"name": "Nexus Tech", "type": "ORGANIZATION", "aliases": []}
            ],
            "claims": [
                {
                    "subject": "Acme Corporation",
                    "predicate": "ACQUIRED",
                    "object": "Nexus Tech",
                    "polarity": "POSITIVE",
                    "exact_span": "Acme Corporation acquired Nexus Tech",
                    "confidence": 0.92
                }
            ]
        }
        mock_resp = Mock()
        mock_resp.status_code = 200
        mock_resp.json.return_value = {"response": "<think>reasoning</think>\n```json\n" + json.dumps(llm_payload) + "\n```"}
        mock_post.return_value = mock_resp

        result = extract_from_chunk_ollama(chunk)
        self.assertEqual(result["trace"]["extractionMethod"], "OLLAMA")
        self.assertTrue(result["trace"]["parsed"])
        claim = result["claims"][0]
        self.assertIsNotNone(claim["span"])
        self.assertEqual(chunk[claim["span"]["start"]:claim["span"]["end"]], claim["exact_span"])


if __name__ == "__main__":
    unittest.main()
