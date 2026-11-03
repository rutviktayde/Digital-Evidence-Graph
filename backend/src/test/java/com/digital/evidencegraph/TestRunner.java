package com.digital.evidencegraph;

public class TestRunner {

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("   DIGITAL EVIDENCE GRAPH - ACADEMIC SUITE TESTS  ");
        System.out.println("==================================================");

        int passed = 0;
        int failed = 0;

        // 1. OOP Tests
        try {
            OopHierarchyAndRulesTest oopTest = new OopHierarchyAndRulesTest();
            oopTest.testDocumentInheritance();
            oopTest.testEvidencePolymorphism();
            oopTest.testPolymorphicConflictDetection();
            oopTest.testGenericResultAndSerialization();
            System.out.println(" [OOP MODULE] Hierarchy, Polymorphism & Rules: PASSED");
            passed++;
        } catch (Throwable t) {
            System.err.println("❌ [OOP MODULE] FAILED: " + t.getMessage());
            t.printStackTrace();
            failed++;
        }

        // 2. DSA Tests
        try {
            DsaGraphEngineTest dsaTest = new DsaGraphEngineTest();
            dsaTest.testCustomHashTable();
            dsaTest.testBinaryHeapPriorityQueue();
            dsaTest.testGraphBfsAndDijkstra();
            dsaTest.testCycleDetectorCircularSourcing();
            dsaTest.testTrieAliasLookup();
            dsaTest.testAvlTreeTimelineRange();
            dsaTest.testUnionFindEntityDeduplication();
            System.out.println(" [DSA MODULE] Custom Graph, Heap, Trie, AVL, DSU, Dijkstra: PASSED");
            passed++;
        } catch (Throwable t) {
            System.err.println("❌ [DSA MODULE] FAILED: " + t.getMessage());
            t.printStackTrace();
            failed++;
        }

        // 3. Discrete Math Tests
        try {
            DiscreteMathLogicLabTest dmTest = new DiscreteMathLogicLabTest();
            dmTest.testTransitivityClosureWarshall();
            dmTest.testRelationPropertiesAndEquivalence();
            dmTest.testHasseDiagramTransitiveReduction();
            dmTest.testTautologyChecker();
            dmTest.testCombinatorics();
            System.out.println(" [DM MODULE] Logic Lab (Warshall, Relations, Hasse, Tautology, nCr): PASSED");
            passed++;
        } catch (Throwable t) {
            System.err.println("❌ [DM MODULE] FAILED: " + t.getMessage());
            t.printStackTrace();
            failed++;
        }

        // 4. DBMS Tests
        try {
            DbmsRelationalMirrorTest dbmsTest = new DbmsRelationalMirrorTest();
            dbmsTest.testSqlMirrorAndReportGeneration();
            System.out.println(" [DBMS MODULE] 3NF Relational Mirror & SQL Reports: PASSED");
            passed++;
        } catch (Throwable t) {
            System.err.println("❌ [DBMS MODULE] FAILED: " + t.getMessage());
            t.printStackTrace();
            failed++;
        }

        System.out.println("==================================================");
        System.out.printf(" TOTAL SUITES: %d | PASSED: %d | FAILED: %d\n", (passed + failed), passed, failed);
        System.out.println("==================================================");

        if (failed > 0) {
            System.exit(1);
        }
    }
}
