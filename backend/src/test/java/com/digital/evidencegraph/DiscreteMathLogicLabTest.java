package com.digital.evidencegraph;

import com.digital.evidencegraph.dm.*;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

public class DiscreteMathLogicLabTest {

    @Test
    public void testTransitivityClosureWarshall() {
        TransitivityEngine engine = new TransitivityEngine();
        List<String> nodes = List.of("Doc1", "Doc2", "Doc3");
        List<Map.Entry<String, String>> edges = List.of(
                Map.entry("Doc1", "Doc2"),
                Map.entry("Doc2", "Doc3")
        );

        TransitivityEngine.TransitivityResult result = engine.computeTransitiveClosure(nodes, edges);
        boolean[][] closure = result.getTransitiveClosureMatrix();

        // Doc1 (index 0) to Doc3 (index 2) must be true by transitivity
        assertTrue(closure[0][2], "Transitivity must infer Doc1 -> Doc3");
        assertEquals(1, result.getNewlyInferredEdges().size());
        assertEquals("Doc1", result.getNewlyInferredEdges().get(0).getFrom());
        assertEquals("Doc3", result.getNewlyInferredEdges().get(0).getTo());
    }

    @Test
    public void testRelationPropertiesAndEquivalence() {
        RelationAnalyzer analyzer = new RelationAnalyzer();
        List<String> elements = List.of("A", "B", "C");

        // Equivalence relation: reflexive, symmetric, transitive on {A, B} and {C}
        Set<String> relation = Set.of(
                "A->A", "B->B", "C->C",
                "A->B", "B->A"
        );

        RelationAnalyzer.RelationAnalysisResult res = analyzer.analyzeRelation(elements, relation);
        assertTrue(res.isReflexive());
        assertTrue(res.isSymmetric());
        assertTrue(res.isTransitive());
        assertTrue(res.isEquivalenceRelation());
        assertEquals(2, res.getEquivalenceClasses().size(), "Should partition elements into 2 equivalence classes");
    }

    @Test
    public void testHasseDiagramTransitiveReduction() {
        HasseDiagramGenerator generator = new HasseDiagramGenerator();
        List<String> elements = List.of("A", "B", "C");
        // Poset relation with shortcut A -> C
        Set<String> relation = Set.of(
                "A->A", "B->B", "C->C",
                "A->B", "B->C", "A->C"
        );

        HasseDiagramGenerator.HasseDiagramResult result = generator.generateHasseDiagram(elements, relation);
        assertEquals(2, result.getCoveringEdges().size(), "Hasse reduction must prune shortcut A -> C, leaving only A -> B and B -> C");
    }

    @Test
    public void testTautologyChecker() {
        TautologyChecker checker = new TautologyChecker();
        // Hypothetical Syllogism: ((P -> Q) & (Q -> R)) -> (P -> R)
        TautologyChecker.TruthTableResult tautology = checker.evaluateExpression("((P -> Q) & (Q -> R)) -> (P -> R)");
        assertEquals("TAUTOLOGY", tautology.getClassification(), "Hypothetical Syllogism must be a Tautology");
        assertEquals(8, tautology.getTruthAssignments().size());

        // Contradiction: P & !P
        TautologyChecker.TruthTableResult contradiction = checker.evaluateExpression("P & !P");
        assertEquals("CONTRADICTION", contradiction.getClassification());

        // Contingency: P & Q
        TautologyChecker.TruthTableResult contingency = checker.evaluateExpression("P & Q");
        assertEquals("CONTINGENCY", contingency.getClassification());
    }

    @Test
    public void testCombinatorics() {
        CombinatoricsEngine engine = new CombinatoricsEngine();
        // C(5, 2) = 10, P(5, 2) = 20
        assertEquals(BigInteger.valueOf(10), engine.calculateCombinations(5, 2));
        assertEquals(BigInteger.valueOf(20), engine.calculatePermutations(5, 2));

        CombinatoricsEngine.CombinatoricsResult eval = engine.evaluate(List.of("A", "B", "C", "D", "E"), 2, 20);
        assertEquals(10, eval.getSampleCombinations().size());
        assertEquals(20, eval.getSamplePermutations().size());
    }
}
