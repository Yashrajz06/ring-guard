package com.ringwatch.graphcore.service;

import java.util.Map;
import java.util.Set;

/**
 * Generic disjoint-set (union-find) structure maintaining connected components incrementally.
 *
 * @param <T> comparable element type so tie-breaking on equal-size unions is deterministic
 */
public interface UnionFind<T extends Comparable<? super T>> {

    /** Registers {@code element} as a singleton component if not already present. */
    boolean add(T element);

    boolean contains(T element);

    /** Returns the canonical representative of {@code element}'s component (registering it if absent). */
    T find(T element);

    /** Merges the components containing {@code a} and {@code b} and returns the winning root. */
    T union(T a, T b);

    boolean connected(T a, T b);

    /** Returns an unmodifiable view of all members in {@code element}'s component in O(1) time. */
    Set<T> membersOf(T element);

    int elementCount();

    int componentCount();

    /** Snapshot of all components keyed by their current root. */
    Map<T, Set<T>> allComponents();

    /** Exports parent pointers for snapshot persistence (spec §8.8). */
    Map<T, T> exportParents();

    /** Replaces all state from a saved parent map. */
    void restoreFromParents(Map<T, T> parents);

    void clear();
}

