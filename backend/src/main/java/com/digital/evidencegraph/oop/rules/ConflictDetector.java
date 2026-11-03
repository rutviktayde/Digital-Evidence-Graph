package com.digital.evidencegraph.oop.rules;

import com.digital.evidencegraph.model.Claim;
import com.digital.evidencegraph.model.Conflict;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * OOP Module: Polymorphic Conflict Detector.
 * Executes all registered ConflictRule beans dynamically without modifying detector logic.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConflictDetector {

    private final List<ConflictRule> rules;

    public List<Conflict> detectConflicts(List<Claim> claims, Map<String, Object> context) {
        List<Conflict> conflicts = new ArrayList<>();
        if (claims == null || claims.size() < 2) {
            return conflicts;
        }

        // Compare all pairs
        for (int i = 0; i < claims.size(); i++) {
            Claim claimA = claims.get(i);
            for (int j = i + 1; j < claims.size(); j++) {
                Claim claimB = claims.get(j);

                for (ConflictRule rule : rules) {
                    try {
                        Optional<Conflict> conflictOpt = rule.evaluate(claimA, claimB, context);
                        conflictOpt.ifPresent(conflicts::add);
                    } catch (Exception ex) {
                        log.warn("Rule {} threw exception during evaluation: {}", rule.getRuleId(), ex.getMessage());
                    }
                }
            }
        }

        log.info("Polymorphic Conflict Detection complete. Evaluated {} claims against {} rules; identified {} conflicts.",
                claims.size(), rules.size(), conflicts.size());
        return conflicts;
    }
}
