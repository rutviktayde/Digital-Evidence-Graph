import json
import unittest
from unittest.mock import patch, Mock
import requests

from ollama_client import extract_from_chunk_ollama

class TestExtractionProvenance(unittest.TestCase):

    def setUp(self):
        self.chunk_text = "Acme Corporation acquired Nexus Tech on May 12, 2023."
        self.valid_ollama_json = {
            "entities": [
                {"name": "Acme Corporation", "type": "ORGANIZATION", "aliases": []},
                {"name": "Nexus Tech", "type": "ORGANIZATION", "aliases": []}
            ],
            "claims": [
                {
                    "subject": "Acme Corporation",
                    "predicate": "ACQUIRED",
                    "object": "Nexus Tech",
                    "polarity": "POSITIVE",
                    "exact_span": "Acme Corporation acquired Nexus Tech",
                    "confidence": 0.95
                }
            ],
            "events": [],
            "citations": []
        }

    @patch('requests.post')
    def test_ollama_success_provenance(self, mock_post):
        mock_resp = Mock()
        mock_resp.status_code = 200
        mock_resp.json.return_value = {"response": json.dumps(self.valid_ollama_json)}
        mock_post.return_value = mock_resp

        result = extract_from_chunk_ollama(self.chunk_text)
        trace = result.get("trace", {})

        self.assertEqual(trace.get("extractionMethod"), "OLLAMA")
        self.assertTrue(trace.get("parsed"))
        self.assertIsNone(trace.get("parseError"))
        self.assertTrue(len(trace.get("rawOutput", "")) > 0)
        self.assertIn("Acme Corporation", trace.get("rawOutput", ""))

    @patch('requests.post')
    def test_heuristic_fallback_on_connection_error(self, mock_post):
        mock_post.side_effect = requests.exceptions.ConnectionError("Connection refused by Ollama daemon")

        result = extract_from_chunk_ollama(self.chunk_text)
        trace = result.get("trace", {})

        self.assertEqual(trace.get("extractionMethod"), "HEURISTIC")
        self.assertFalse(trace.get("parsed"))
        self.assertIsNotNone(trace.get("parseError"))
        self.assertIn("connection error", trace.get("parseError").lower())
        self.assertEqual(trace.get("rawOutput"), "")

    @patch('requests.post')
    def test_heuristic_fallback_on_timeout(self, mock_post):
        mock_post.side_effect = requests.exceptions.Timeout("Read timed out after 120s")

        result = extract_from_chunk_ollama(self.chunk_text)
        trace = result.get("trace", {})

        self.assertEqual(trace.get("extractionMethod"), "HEURISTIC")
        self.assertFalse(trace.get("parsed"))
        self.assertIsNotNone(trace.get("parseError"))
        self.assertIn("timeout", trace.get("parseError").lower())
        self.assertEqual(trace.get("rawOutput"), "")

    @patch('requests.post')
    def test_heuristic_fallback_on_malformed_json(self, mock_post):
        mock_resp = Mock()
        mock_resp.status_code = 200
        mock_resp.json.return_value = {"response": "This is raw unformatted text, not JSON."}
        mock_post.return_value = mock_resp

        result = extract_from_chunk_ollama(self.chunk_text)
        trace = result.get("trace", {})

        self.assertEqual(trace.get("extractionMethod"), "HEURISTIC")
        self.assertFalse(trace.get("parsed"))
        self.assertIsNotNone(trace.get("parseError"))
        self.assertIn("json decode error", trace.get("parseError").lower())

    @patch('requests.post')
    def test_heuristic_fallback_on_empty_response(self, mock_post):
        mock_resp = Mock()
        mock_resp.status_code = 200
        mock_resp.json.return_value = {"response": ""}
        mock_post.return_value = mock_resp

        result = extract_from_chunk_ollama(self.chunk_text)
        trace = result.get("trace", {})

        self.assertEqual(trace.get("extractionMethod"), "HEURISTIC")
        self.assertFalse(trace.get("parsed"))
        self.assertEqual(trace.get("parseError"), "Empty response from Ollama")
        self.assertEqual(trace.get("rawOutput"), "")

if __name__ == '__main__':
    unittest.main()
