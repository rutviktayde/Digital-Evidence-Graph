package com.digital.evidencegraph.dm;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;

/**
 * DM Module (Logic Lab): Combinatorics Engine for hypothesis space evaluation.
 * Computes combinations nCr, permutations nPr, and generates sample subsets.
 */
@Service
public class CombinatoricsEngine {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CombinatoricsResult {
        private int n;
        private int r;
        private BigInteger combinationsCount; // nCr
        private BigInteger permutationsCount; // nPr
        private List<List<String>> sampleCombinations;
        private List<List<String>> samplePermutations;
    }

    public BigInteger factorial(int n) {
        BigInteger result = BigInteger.ONE;
        for (int i = 2; i <= n; i++) {
            result = result.multiply(BigInteger.valueOf(i));
        }
        return result;
    }

    public BigInteger calculateCombinations(int n, int r) {
        if (r < 0 || r > n) return BigInteger.ZERO;
        if (r == 0 || r == n) return BigInteger.ONE;
        BigInteger num = factorial(n);
        BigInteger den = factorial(r).multiply(factorial(n - r));
        return num.divide(den);
    }

    public BigInteger calculatePermutations(int n, int r) {
        if (r < 0 || r > n) return BigInteger.ZERO;
        if (r == 0) return BigInteger.ONE;
        return factorial(n).divide(factorial(n - r));
    }

    public CombinatoricsResult evaluate(List<String> items, int r, int sampleLimit) {
        int n = items.size();
        r = Math.min(r, n);

        BigInteger nCr = calculateCombinations(n, r);
        BigInteger nPr = calculatePermutations(n, r);

        List<List<String>> combinations = new ArrayList<>();
        generateCombinations(items, r, 0, new ArrayList<>(), combinations, sampleLimit);

        List<List<String>> permutations = new ArrayList<>();
        generatePermutations(items, r, new boolean[n], new ArrayList<>(), permutations, sampleLimit);

        return CombinatoricsResult.builder()
                .n(n)
                .r(r)
                .combinationsCount(nCr)
                .permutationsCount(nPr)
                .sampleCombinations(combinations)
                .samplePermutations(permutations)
                .build();
    }

    private void generateCombinations(List<String> items, int r, int start, List<String> current,
                                     List<List<String>> result, int limit) {
        if (result.size() >= limit) return;
        if (current.size() == r) {
            result.add(new ArrayList<>(current));
            return;
        }
        for (int i = start; i < items.size(); i++) {
            current.add(items.get(i));
            generateCombinations(items, r, i + 1, current, result, limit);
            current.remove(current.size() - 1);
        }
    }

    private void generatePermutations(List<String> items, int r, boolean[] used, List<String> current,
                                     List<List<String>> result, int limit) {
        if (result.size() >= limit) return;
        if (current.size() == r) {
            result.add(new ArrayList<>(current));
            return;
        }
        for (int i = 0; i < items.size(); i++) {
            if (!used[i]) {
                used[i] = true;
                current.add(items.get(i));
                generatePermutations(items, r, used, current, result, limit);
                current.remove(current.size() - 1);
                used[i] = false;
            }
        }
    }
}
