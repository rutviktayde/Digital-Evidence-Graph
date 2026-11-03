import json
import base64
import os
import sys
from http.server import HTTPServer, BaseHTTPRequestHandler
from socketserver import ThreadingMixIn
from urllib.parse import urlparse

from parser import extract_content
from chunker import create_chunks
from ollama_client import extract_from_chunk_ollama, OLLAMA_MODEL, OLLAMA_URL
from sqlite_mirror import init_sqlite_db

PORT = int(os.environ.get("EXTRACTION_PORT", 8000))

class ThreadedHTTPServer(ThreadingMixIn, HTTPServer):
    daemon_threads = True

class ExtractionHandler(BaseHTTPRequestHandler):

    def do_OPTIONS(self):
        self.send_response(200)
        self.send_cors_headers()
        self.end_headers()

    def send_cors_headers(self):
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type, Authorization")

    def send_json(self, status: int, data: dict):
        body = json.dumps(data).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.send_cors_headers()
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        parsed = urlparse(self.path)
        if parsed.path in ["/", "/api/health"]:
            self.send_json(200, {
                "status": "UP",
                "service": "Digital Evidence Graph Extraction Service (Python)",
                "port": PORT,
                "model": OLLAMA_MODEL,
                "ollamaUrl": OLLAMA_URL,
                "supportedFormats": ["PDF", "DOCX", "TXT", "IMAGE (OCR)"],
                "endpoints": {
                    "health": "/api/health",
                    "extract": "POST /api/extract",
                    "processChunks": "POST /api/process-chunks"
                },
                "uiUrl": "http://localhost:8080/"
            })
        else:
            self.send_json(404, {"error": "Endpoint not found"})

    def do_POST(self):
        parsed = urlparse(self.path)
        content_length = int(self.headers.get("Content-Length", 0))
        post_data = self.rfile.read(content_length)

        if parsed.path == "/api/extract":
            try:
                # Accepts JSON: { "filename": "...", "content_base64": "...", "mime": "..." }
                # OR raw text in { "filename": "...", "text": "..." }
                req_json = json.loads(post_data.decode("utf-8"))
                filename = req_json.get("filename", "document.txt")
                mime = req_json.get("mime", "")

                if "content_base64" in req_json:
                    file_bytes = base64.b64decode(req_json["content_base64"])
                elif "text" in req_json:
                    file_bytes = req_json["text"].encode("utf-8")
                else:
                    self.send_json(400, {"error": "Missing 'content_base64' or 'text'"})
                    return

                # 1. Parse content
                parsed_doc = extract_content(file_bytes, filename, mime)

                # 2. Chunk text
                chunks = create_chunks(parsed_doc)

                # 3. Extract entities, claims, events from chunks
                chunk_extractions = []
                for ch in chunks:
                    extraction = extract_from_chunk_ollama(ch["text"])
                    chunk_extractions.append({
                        "seq": ch["seq"],
                        "entities": extraction["entities"],
                        "claims": extraction["claims"],
                        "events": extraction["events"],
                        "citations": extraction["citations"],
                        "trace": extraction["trace"]
                    })

                response_payload = {
                    "filename": filename,
                    "format": parsed_doc["format"],
                    "pageCount": parsed_doc["page_count"],
                    "meta": parsed_doc["meta"],
                    "chunks": chunks,
                    "extractions": chunk_extractions
                }

                self.send_json(200, response_payload)

            except Exception as e:
                self.send_json(500, {"error": str(e)})

        elif parsed.path == "/api/process-chunks":
            try:
                req_json = json.loads(post_data.decode("utf-8"))
                chunks = req_json.get("chunks", [])
                results = []
                for ch in chunks:
                    text = ch.get("text", "")
                    ext = extract_from_chunk_ollama(text)
                    results.append({
                        "seq": ch.get("seq", 1),
                        "entities": ext["entities"],
                        "claims": ext["claims"],
                        "events": ext["events"],
                        "citations": ext["citations"],
                        "trace": ext["trace"]
                    })
                self.send_json(200, {"extractions": results})
            except Exception as e:
                self.send_json(500, {"error": str(e)})
        else:
            self.send_json(404, {"error": "Endpoint not found"})

def run_server():
    init_sqlite_db()
    server = ThreadedHTTPServer(("0.0.0.0", PORT), ExtractionHandler)
    print(f"Extraction Service running on http://localhost:{PORT}")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()

if __name__ == "__main__":
    run_server()
