# Digital Evidence Graph & Logic Lab

A multi-disciplinary intelligence extraction and evidence graph system built with **Spring Boot (Java 21)**, **Python**, **Ollama (`qwen3.5:4b`)**, and **MongoDB**.

---

## 🏛️ Academic Subject Architecture

| Subject | Module Path | Implemented Capabilities |
| :--- | :--- | :--- |
| **Object-Oriented Programming (OOP)** | `backend/src/main/java/.../oop` | • Document Hierarchy: `DocumentBase` (`PdfDocumentModel`, `DocxDocumentModel`, `TxtDocumentModel`, `ImageDocumentModel`)<br>• Evidence Polymorphism: `SupportingEvidenceModel`, `ContradictingEvidenceModel`<br>• Polymorphic Conflict Rules: `FunctionalPredicateConflictRule`, `TemporalContradictionRule`, `PolarityConflictRule`, `ConflictDetector`<br>• Custom Exception Hierarchy, Generic `Result<T>` template, and Java Object Serialization. |
| **Data Structures & Algorithms (DSA)** | `backend/src/main/java/.../dsa` | • `CustomGraph`: Adjacency list representation with weighted directed edges ($w = 1 - \text{conf}$)<br>• `CustomHashTable`: Separate chaining $O(1)$ lookups<br>• `BinaryHeap`: Min/Max Priority Queue for ranking evidence and Dijkstra<br>• `GraphAlgorithms`: BFS $k$-hop neighborhood & Dijkstra's Most Reliable Path<br>• `CycleDetector`: Directed DFS cycle detection for circular document citations<br>• `Trie`: Prefix tree for alias matching ("J. Smith" ➔ "John Smith")<br>• `AvlTree`: Self-balancing timeline index for range queries ($t_1 \le t \le t_2$)<br>• `UnionFind`: DSU with path compression and rank for merging duplicated entities. |
| **Discrete Mathematics (DM)** | `backend/src/main/java/.../dm`<br>(UI: **Logic Lab Tab**) | • `TransitivityEngine`: Warshall's Algorithm computing transitive closure $W^{(n)}$ over cross-document references<br>• `RelationAnalyzer`: Evaluates Reflexivity, Symmetry, Antisymmetry, Transitivity; identifies Equivalence Classes and Posets<br>• `HasseDiagramGenerator`: Transitive reduction (covering relations) and topological layer levels<br>• `TautologyChecker`: Propositional logic truth table evaluator ($2^n$ rows) classifying Tautologies, Contradictions, and Contingencies<br>• `CombinatoricsEngine`: Computes combinations $\binom{n}{r}$, permutations $P(n, r)$, and generates hypothesis subsets. |
| **Database Management Systems (DBMS)** | `backend/src/main/java/.../dbms` | • **MongoDB (Compass)**: Flat collections for direct CRUD and GridFS for arbitrary file formats and sizes<br>• **3NF Relational Mirror**: Normalized relational tables (`sql_projects`, `sql_documents`, `sql_entities`, `sql_claims`, `sql_relationships`, `sql_conflicts`)<br>• **SQL Report Queries**: Entity degree distributions (GROUP BY), Document claim metrics (Relational JOIN), Conflict summaries, and exportable ANSI SQL DDL/DML dumps. |

---

## 🗄️ MongoDB Storage & Compass CRUD Design

All data is structured into **flat collections** so that you can view and edit records directly in **MongoDB Compass** without risking document truncation or navigating nested arrays:

- `projects`: Investigation projects, status, and graph version.
- `documents`: Document metadata with pointers to raw files in **GridFS** (`file.gridfsId`).
- `chunks`: Segmented text chunks with page, paragraph, and character offsets.
- `entities`: Canonical project-wide entity registry with confidence and degree metrics.
- `mentions`: Links each entity occurrence back to its exact document and character span.
- `claims`: Structured Subject-Predicate-Object assertions.
- `conflicts`: Detected contradictions flagged by the polymorphic conflict rules.
- `runs`: Ingestion audit log for initial passes and **"Research More!"** runs.

### Manual Edit Protection
Any record created or modified directly in **MongoDB Compass** or via the Web UI is flagged with:
```json
{
  "origin": "MANUAL",
  "locked": true
}
```
Incremental extraction runs will **never overwrite** locked records.

---

## 🚀 Running the System

### Prerequisites
- **Java 21**
- **Python 3.10+**
- **MongoDB** running locally on port `27017`
- Scanned or image-based PDFs use the bundled `tesserocr` engine and English data from `extraction-service/requirements.txt`; a system Tesseract 5 installation is optional. If present, it can be discovered on `PATH` or configured through `TESSERACT_CMD`.
- *(Optional)* **Ollama** running `qwen3.5:4b` on port `11434` (an automatic NLP heuristic fallback runs if Ollama is offline)

### Step 1: Start Python Extraction Microservice
```powershell
python -m pip install -r extraction-service/requirements.txt
python extraction-service/server.py
```
Install the requirements with the same `python` command used to start the service. The health response at `http://localhost:8000/api/health` reports `pdfParserAvailable` and `ocrAvailable`.

### Step 2: Start Spring Boot Backend & UI
```powershell
cd backend
.\mvnw.cmd spring-boot:run
```
*Application & interactive UI will be live at `http://localhost:8080/`*

---

## 🧪 Running Automated Tests

Run the full academic test suite covering all 4 modules:
```powershell
# Python extraction & OCR tests
python extraction-service/test_extraction.py

# Java Academic Suite (OOP, DSA, DM, DBMS)
cd backend
.\mvnw.cmd test-compile
$cp = "target/test-classes;target/classes;C:\Users\Lenovo\.m2\repository\org\junit\jupiter\junit-jupiter-api\6.0.3\junit-jupiter-api-6.0.3.jar;C:\Users\Lenovo\.m2\repository\org\opentest4j\opentest4j\1.3.0\opentest4j-1.3.0.jar;C:\Users\Lenovo\.m2\repository\org\slf4j\slf4j-api\2.0.20\slf4j-api-2.0.20.jar"
& "$env:JAVA_HOME\bin\java.exe" -cp $cp com.digital.evidencegraph.TestRunner
```
