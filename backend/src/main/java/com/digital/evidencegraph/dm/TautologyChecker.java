package com.digital.evidencegraph.dm;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * DM Module (Logic Lab): Propositional Logic Engine.
 * Evaluates truth tables and verifies whether arguments are Tautologies, Contradictions, or Contingencies.
 */
@Service
public class TautologyChecker {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TruthTableResult {
        private String expression;
        private List<String> variables;
        private List<Map<String, Boolean>> truthAssignments;
        private List<Boolean> results;
        private String classification; // TAUTOLOGY | CONTRADICTION | CONTINGENCY
        private double satisfactionRatio;
    }

    public TruthTableResult evaluateExpression(String rawExpression) {
        if (rawExpression == null || rawExpression.isBlank()) {
            return TruthTableResult.builder()
                    .expression("")
                    .classification("EMPTY")
                    .build();
        }

        // Clean expression and discover variables (single letters A-Z)
        String cleaned = rawExpression.trim();
        TreeSet<String> variableSet = new TreeSet<>();
        for (char c : cleaned.toCharArray()) {
            if (Character.isUpperCase(c) && c >= 'A' && c <= 'Z') {
                variableSet.add(String.valueOf(c));
            }
        }
        List<String> variables = new ArrayList<>(variableSet);

        int n = variables.size();
        int totalRows = 1 << n; // 2^n
        List<Map<String, Boolean>> assignments = new ArrayList<>();
        List<Boolean> results = new ArrayList<>();

        int trueCount = 0;

        for (int i = 0; i < totalRows; i++) {
            Map<String, Boolean> row = new LinkedHashMap<>();
            for (int j = 0; j < n; j++) {
                // MSB first
                boolean val = ((i >> (n - 1 - j)) & 1) == 1;
                row.put(variables.get(j), val);
            }
            assignments.add(row);

            boolean result = evaluateRow(cleaned, row);
            results.add(result);
            if (result) trueCount++;
        }

        String classification;
        if (trueCount == totalRows) {
            classification = "TAUTOLOGY";
        } else if (trueCount == 0) {
            classification = "CONTRADICTION";
        } else {
            classification = "CONTINGENCY";
        }

        return TruthTableResult.builder()
                .expression(cleaned)
                .variables(variables)
                .truthAssignments(assignments)
                .results(results)
                .classification(classification)
                .satisfactionRatio((double) trueCount / totalRows)
                .build();
    }

    private boolean evaluateRow(String expr, Map<String, Boolean> env) {
        // Normalize logical operators
        String s = expr;
        for (Map.Entry<String, Boolean> entry : env.entrySet()) {
            s = s.replaceAll("\\b" + entry.getKey() + "\\b", entry.getValue() ? "1" : "0");
        }

        s = s.replace("AND", "&").replace("^", "&")
             .replace("OR", "|").replace("v", "|")
             .replace("NOT", "!").replace("~", "!")
             .replace("<->", "=").replace("<=>", "=")
             .replace("->", ">").replace("=>", ">");

        s = s.replaceAll("\\s+", "");

        try {
            return evalFormula(s);
        } catch (Exception e) {
            return false;
        }
    }

    private boolean evalFormula(String s) {
        // Recursive descent evaluator for propositional logic
        // Precedence: NOT (!) > AND (&) > OR (|) > IMPLIES (>) > IFF (=)
        return parseIff(new StringScanner(s));
    }

    private static class StringScanner {
        final String str;
        int pos = 0;
        StringScanner(String s) { this.str = s; }
        char peek() { return pos < str.length() ? str.charAt(pos) : '\0'; }
        char next() { return pos < str.length() ? str.charAt(pos++) : '\0'; }
        boolean hasNext() { return pos < str.length(); }
    }

    private boolean parseIff(StringScanner sc) {
        boolean left = parseImplies(sc);
        while (sc.peek() == '=') {
            sc.next();
            boolean right = parseImplies(sc);
            left = (left == right);
        }
        return left;
    }

    private boolean parseImplies(StringScanner sc) {
        boolean left = parseOr(sc);
        if (sc.peek() == '>') {
            sc.next();
            boolean right = parseImplies(sc); // right-associative
            left = (!left || right); // p -> q === !p || q
        }
        return left;
    }

    private boolean parseOr(StringScanner sc) {
        boolean left = parseAnd(sc);
        while (sc.peek() == '|') {
            sc.next();
            boolean right = parseAnd(sc);
            left = left || right;
        }
        return left;
    }

    private boolean parseAnd(StringScanner sc) {
        boolean left = parseNot(sc);
        while (sc.peek() == '&') {
            sc.next();
            boolean right = parseNot(sc);
            left = left && right;
        }
        return left;
    }

    private boolean parseNot(StringScanner sc) {
        if (sc.peek() == '!') {
            sc.next();
            return !parseNot(sc);
        }
        return parsePrimary(sc);
    }

    private boolean parsePrimary(StringScanner sc) {
        char c = sc.next();
        if (c == '(') {
            boolean val = parseIff(sc);
            if (sc.peek() == ')') sc.next();
            return val;
        }
        if (c == '1') return true;
        if (c == '0') return false;
        return false;
    }
}
