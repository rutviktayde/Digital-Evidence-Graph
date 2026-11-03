package com.digital.evidencegraph.dm;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * DM Module (Logic Lab): Evaluates binary relation properties:
 * Reflexivity, Symmetry, Antisymmetry, Transitivity, Equivalence Classes.
 */
@Service
public class RelationAnalyzer {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RelationAnalysisResult {
        private boolean isReflexive;
        private boolean isSymmetric;
        private boolean isAntisymmetric;
        private boolean isTransitive;
        private boolean isEquivalenceRelation;
        private boolean isPartialOrder;
        private List<List<String>> equivalenceClasses;
        private List<String> propertyDetails;
    }

    public RelationAnalysisResult analyzeRelation(List<String> elements, Set<String> relationPairs) {
        // relationPairs are encoded as "elemA->elemB"
        List<String> details = new ArrayList<>();
        int n = elements.size();

        // 1. Reflexivity: (x, x) in R for all x
        boolean reflexive = true;
        for (String elem : elements) {
            if (!relationPairs.contains(elem + "->" + elem)) {
                reflexive = false;
                break;
            }
        }
        details.add(reflexive ? "Reflexive: All elements (x, x) are related to themselves."
                              : "Not Reflexive: Missing at least one self-pair (x, x).");

        // 2. Symmetry: (x, y) in R => (y, x) in R
        boolean symmetric = true;
        for (String pair : relationPairs) {
            String[] parts = pair.split("->");
            if (parts.length == 2) {
                String reverse = parts[1] + "->" + parts[0];
                if (!relationPairs.contains(reverse)) {
                    symmetric = false;
                    break;
                }
            }
        }
        details.add(symmetric ? "Symmetric: For every (x, y), (y, x) is also present."
                              : "Not Symmetric: Contains directed pairs without reverse counter-pairs.");

        // 3. Antisymmetry: (x, y) in R and (y, x) in R => x == y
        boolean antisymmetric = true;
        for (String pair : relationPairs) {
            String[] parts = pair.split("->");
            if (parts.length == 2 && !parts[0].equals(parts[1])) {
                String reverse = parts[1] + "->" + parts[0];
                if (relationPairs.contains(reverse)) {
                    antisymmetric = false;
                    break;
                }
            }
        }
        details.add(antisymmetric ? "Antisymmetric: No distinct pairs (x, y) and (y, x) exist."
                                  : "Not Antisymmetric: Found distinct bidirectional pairs.");

        // 4. Transitivity: (x, y) and (y, z) => (x, z)
        boolean transitive = true;
        for (String p1 : relationPairs) {
            String[] s1 = p1.split("->");
            if (s1.length == 2) {
                String x = s1[0];
                String y = s1[1];
                for (String p2 : relationPairs) {
                    String[] s2 = p2.split("->");
                    if (s2.length == 2 && s2[0].equals(y)) {
                        String z = s2[1];
                        if (!relationPairs.contains(x + "->" + z)) {
                            transitive = false;
                            break;
                        }
                    }
                }
            }
            if (!transitive) break;
        }
        details.add(transitive ? "Transitive: For all (x, y) and (y, z), (x, z) is present."
                               : "Not Transitive: Missing transitive completions.");

        boolean isEquivalence = reflexive && symmetric && transitive;
        boolean isPartialOrder = reflexive && antisymmetric && transitive;

        // Equivalence Classes (if equivalence relation)
        List<List<String>> eqClasses = new ArrayList<>();
        if (isEquivalence) {
            Set<String> visited = new HashSet<>();
            for (String elem : elements) {
                if (!visited.contains(elem)) {
                    List<String> currentClass = new ArrayList<>();
                    for (String other : elements) {
                        if (relationPairs.contains(elem + "->" + other)) {
                            currentClass.add(other);
                            visited.add(other);
                        }
                    }
                    eqClasses.add(currentClass);
                }
            }
        }

        return RelationAnalysisResult.builder()
                .isReflexive(reflexive)
                .isSymmetric(symmetric)
                .isAntisymmetric(antisymmetric)
                .isTransitive(transitive)
                .isEquivalenceRelation(isEquivalence)
                .isPartialOrder(isPartialOrder)
                .equivalenceClasses(eqClasses)
                .propertyDetails(details)
                .build();
    }
}
