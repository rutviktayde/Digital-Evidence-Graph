package com.digital.evidencegraph.oop.rules;

import com.digital.evidencegraph.model.Claim;
import com.digital.evidencegraph.model.Conflict;

import java.util.Map;
import java.util.Optional;

/**
 * OOP Module: Polymorphic Conflict Rule Interface.
 * Open-Closed Principle: New rules can be plugged in without changing the detection engine.
 */
public interface ConflictRule {

    String getRuleId();
    String getDescription();
    Optional<Conflict> evaluate(Claim claimA, Claim claimB, Map<String, Object> context);
}
