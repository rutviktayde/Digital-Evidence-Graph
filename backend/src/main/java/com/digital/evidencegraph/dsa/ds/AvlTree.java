package com.digital.evidencegraph.dsa.ds;

import java.util.ArrayList;
import java.util.List;

/**
 * DSA Module: Self-Balancing AVL Tree for indexing chronological events and claims.
 * Supports efficient range queries O(log n + k).
 */
public class AvlTree<K extends Comparable<K>, V> {

    private static class Node<K, V> {
        K key;
        List<V> values = new ArrayList<>();
        int height = 1;
        Node<K, V> left;
        Node<K, V> right;

        Node(K key, V value) {
            this.key = key;
            this.values.add(value);
        }
    }

    private Node<K, V> root;

    private int height(Node<K, V> n) {
        return n == null ? 0 : n.height;
    }

    private int getBalance(Node<K, V> n) {
        return n == null ? 0 : height(n.left) - height(n.right);
    }

    private Node<K, V> rotateRight(Node<K, V> y) {
        Node<K, V> x = y.left;
        Node<K, V> T2 = x.right;

        x.right = y;
        y.left = T2;

        y.height = Math.max(height(y.left), height(y.right)) + 1;
        x.height = Math.max(height(x.left), height(x.right)) + 1;

        return x;
    }

    private Node<K, V> rotateLeft(Node<K, V> x) {
        Node<K, V> y = x.right;
        Node<K, V> T2 = y.left;

        y.left = x;
        x.right = T2;

        x.height = Math.max(height(x.left), height(x.right)) + 1;
        y.height = Math.max(height(y.left), height(y.right)) + 1;

        return y;
    }

    public void insert(K key, V value) {
        root = insertRec(root, key, value);
    }

    private Node<K, V> insertRec(Node<K, V> node, K key, V value) {
        if (node == null) {
            return new Node<>(key, value);
        }

        int cmp = key.compareTo(node.key);
        if (cmp < 0) {
            node.left = insertRec(node.left, key, value);
        } else if (cmp > 0) {
            node.right = insertRec(node.right, key, value);
        } else {
            node.values.add(value);
            return node;
        }

        node.height = 1 + Math.max(height(node.left), height(node.right));
        int balance = getBalance(node);

        // Left Left Case
        if (balance > 1 && key.compareTo(node.left.key) < 0) {
            return rotateRight(node);
        }
        // Right Right Case
        if (balance < -1 && key.compareTo(node.right.key) > 0) {
            return rotateLeft(node);
        }
        // Left Right Case
        if (balance > 1 && key.compareTo(node.left.key) > 0) {
            node.left = rotateLeft(node.left);
            return rotateRight(node);
        }
        // Right Left Case
        if (balance < -1 && key.compareTo(node.right.key) < 0) {
            node.right = rotateRight(node.right);
            return rotateLeft(node);
        }

        return node;
    }

    public List<V> findRange(K startKey, K endKey) {
        List<V> results = new ArrayList<>();
        findRangeRec(root, startKey, endKey, results);
        return results;
    }

    private void findRangeRec(Node<K, V> node, K start, K end, List<V> results) {
        if (node == null) return;

        if (start.compareTo(node.key) < 0) {
            findRangeRec(node.left, start, end, results);
        }

        if (start.compareTo(node.key) <= 0 && end.compareTo(node.key) >= 0) {
            results.addAll(node.values);
        }

        if (end.compareTo(node.key) > 0) {
            findRangeRec(node.right, start, end, results);
        }
    }
}
