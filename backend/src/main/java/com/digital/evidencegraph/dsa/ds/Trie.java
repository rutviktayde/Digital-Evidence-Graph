package com.digital.evidencegraph.dsa.ds;

import java.util.*;

/**
 * DSA Module: Trie (Prefix Tree) for entity alias resolution and instant prefix lookup.
 */
public class Trie {

    private static class TrieNode {
        final Map<Character, TrieNode> children = new HashMap<>();
        boolean isEndOfWord = false;
        String canonicalEntityId;
        String canonicalName;
    }

    private final TrieNode root = new TrieNode();

    public void insert(String phrase, String canonicalEntityId, String canonicalName) {
        if (phrase == null || phrase.isBlank()) return;
        TrieNode current = root;
        String normalized = phrase.toLowerCase().trim();
        for (char c : normalized.toCharArray()) {
            current = current.children.computeIfAbsent(c, k -> new TrieNode());
        }
        current.isEndOfWord = true;
        current.canonicalEntityId = canonicalEntityId;
        current.canonicalName = canonicalName;
    }

    public Optional<String> searchExact(String phrase) {
        if (phrase == null || phrase.isBlank()) return Optional.empty();
        TrieNode current = root;
        String normalized = phrase.toLowerCase().trim();
        for (char c : normalized.toCharArray()) {
            current = current.children.get(c);
            if (current == null) return Optional.empty();
        }
        return (current.isEndOfWord && current.canonicalEntityId != null)
                ? Optional.of(current.canonicalEntityId)
                : Optional.empty();
    }

    public List<String> autocomplete(String prefix, int limit) {
        List<String> results = new ArrayList<>();
        if (prefix == null) return results;
        TrieNode current = root;
        String normalized = prefix.toLowerCase().trim();
        for (char c : normalized.toCharArray()) {
            current = current.children.get(c);
            if (current == null) return results;
        }
        collectWords(current, results, limit);
        return results;
    }

    private void collectWords(TrieNode node, List<String> results, int limit) {
        if (node == null || results.size() >= limit) return;
        if (node.isEndOfWord && node.canonicalName != null) {
            results.add(node.canonicalName);
        }
        for (TrieNode child : node.children.values()) {
            collectWords(child, results, limit);
        }
    }
}
