import sqlite3
import os
from typing import Dict, Any, List

DB_PATH = os.path.join(os.path.dirname(__file__), "evidence_graph.db")

def init_sqlite_db(db_path: str = DB_PATH):
    """
    Initializes 3NF normalized tables in SQLite matching the DBMS module schema.
    """
    conn = sqlite3.connect(db_path)
    cur = conn.cursor()

    cur.executescript("""
    CREATE TABLE IF NOT EXISTS sql_projects (
        id TEXT PRIMARY KEY,
        name TEXT NOT NULL,
        status TEXT DEFAULT 'ACTIVE',
        graph_version INTEGER DEFAULT 1,
        created_at TEXT DEFAULT CURRENT_TIMESTAMP
    );

    CREATE TABLE IF NOT EXISTS sql_documents (
        id TEXT PRIMARY KEY,
        project_id TEXT NOT NULL,
        title TEXT NOT NULL,
        format TEXT NOT NULL,
        size_bytes INTEGER NOT NULL,
        sha256 TEXT NOT NULL,
        user_weight REAL DEFAULT 0.5,
        created_at TEXT DEFAULT CURRENT_TIMESTAMP,
        FOREIGN KEY (project_id) REFERENCES sql_projects(id) ON DELETE CASCADE
    );

    CREATE TABLE IF NOT EXISTS sql_entities (
        id TEXT PRIMARY KEY,
        project_id TEXT NOT NULL,
        canonical_name TEXT NOT NULL,
        entity_type TEXT NOT NULL,
        mention_count INTEGER DEFAULT 0,
        avg_confidence REAL DEFAULT 0.0,
        degree INTEGER DEFAULT 0,
        FOREIGN KEY (project_id) REFERENCES sql_projects(id) ON DELETE CASCADE
    );

    CREATE TABLE IF NOT EXISTS sql_claims (
        id TEXT PRIMARY KEY,
        project_id TEXT NOT NULL,
        document_id TEXT NOT NULL,
        subject_id TEXT NOT NULL,
        predicate TEXT NOT NULL,
        object_id TEXT,
        polarity TEXT DEFAULT 'POSITIVE',
        confidence REAL DEFAULT 0.8,
        FOREIGN KEY (project_id) REFERENCES sql_projects(id) ON DELETE CASCADE,
        FOREIGN KEY (document_id) REFERENCES sql_documents(id) ON DELETE CASCADE
    );

    CREATE TABLE IF NOT EXISTS sql_conflicts (
        id TEXT PRIMARY KEY,
        project_id TEXT NOT NULL,
        claim_a_id TEXT NOT NULL,
        claim_b_id TEXT NOT NULL,
        rule_id TEXT NOT NULL,
        severity TEXT DEFAULT 'MEDIUM',
        status TEXT DEFAULT 'OPEN',
        FOREIGN KEY (project_id) REFERENCES sql_projects(id) ON DELETE CASCADE
    );
    """)

    conn.commit()
    conn.close()
    return db_path

if __name__ == "__main__":
    path = init_sqlite_db()
    print(f"Initialized SQLite DBMS Mirror at {path}")
