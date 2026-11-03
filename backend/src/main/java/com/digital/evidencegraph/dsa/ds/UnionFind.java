package com.digital.evidencegraph.dsa.ds;

import java.util.HashMap;
import java.util.Map;

/**
 * DSA Module: Union-Find (Disjoint Set Union) with Path Compression and Union by Rank.
 * Merges duplicate entities discovered across multiple documents.
 */
public class UnionFind<T> {

    private final Map<T, T> parent = new HashMap<>();
    private final Map<T, Integer> rank = new HashMap<>();

    public void add(T element) {
        if (!parent.containsKey(element)) {
            parent.put(element, element);
            rank.put(element, 0);
        }
    }

    public T find(T element) {
        if (!parent.containsKey(element)) {
            add(element);
            return element;
        }

        // Path compression
        if (!element.equals(parent.get(element))) {
            parent.put(element, find(parent.get(element)));
        }
        return parent.get(element);
    }

    public boolean union(T x, T y) {
        T rootX = find(x);
        T rootY = find(y);

        if (rootX.equals(rootY)) {
            return false; // Already in same set
        }

        // Union by rank
        int rankX = rank.get(rootX);
        int rankY = rank.get(rootY);

        if (rankX < rankY) {
            parent.put(rootX, rootY);
        } else if (rankX > rankY) {
            parent.put(rootY, rootX);
        } else {
            parent.put(rootY, rootX);
            rank.put(rootX, rankX + 1);
        }
        return true;
    }

    public boolean connected(T x, T y) {
        return find(x).equals(find(y));
    }
}
