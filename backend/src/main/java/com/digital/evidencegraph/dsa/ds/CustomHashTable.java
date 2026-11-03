package com.digital.evidencegraph.dsa.ds;

/**
 * DSA Module: Custom Hash Table with Separate Chaining for O(1) entity lookups.
 */
public class CustomHashTable<K, V> {

    private static class Entry<K, V> {
        final K key;
        V value;
        Entry<K, V> next;

        Entry(K key, V value, Entry<K, V> next) {
            this.key = key;
            this.value = value;
            this.next = next;
        }
    }

    private Entry<K, V>[] table;
    private int capacity;
    private int size;
    private static final double LOAD_FACTOR_THRESHOLD = 0.75;

    @SuppressWarnings("unchecked")
    public CustomHashTable(int initialCapacity) {
        this.capacity = Math.max(16, initialCapacity);
        this.table = new Entry[this.capacity];
        this.size = 0;
    }

    public CustomHashTable() {
        this(16);
    }

    private int hash(K key) {
        if (key == null) return 0;
        return (key.hashCode() & 0x7fffffff) % capacity;
    }

    public void put(K key, V value) {
        if (key == null) return;
        if ((double) (size + 1) / capacity >= LOAD_FACTOR_THRESHOLD) {
            resize();
        }
        int index = hash(key);
        Entry<K, V> head = table[index];
        while (head != null) {
            if (head.key.equals(key)) {
                head.value = value;
                return;
            }
            head = head.next;
        }
        table[index] = new Entry<>(key, value, table[index]);
        size++;
    }

    public V get(K key) {
        if (key == null) return null;
        int index = hash(key);
        Entry<K, V> head = table[index];
        while (head != null) {
            if (head.key.equals(key)) {
                return head.value;
            }
            head = head.next;
        }
        return null;
    }

    public boolean containsKey(K key) {
        return get(key) != null;
    }

    public int size() {
        return size;
    }

    @SuppressWarnings("unchecked")
    private void resize() {
        int newCapacity = capacity * 2;
        Entry<K, V>[] newTable = new Entry[newCapacity];
        for (int i = 0; i < capacity; i++) {
            Entry<K, V> curr = table[i];
            while (curr != null) {
                Entry<K, V> next = curr.next;
                int newIndex = (curr.key.hashCode() & 0x7fffffff) % newCapacity;
                curr.next = newTable[newIndex];
                newTable[newIndex] = curr;
                curr = next;
            }
        }
        this.capacity = newCapacity;
        this.table = newTable;
    }
}
