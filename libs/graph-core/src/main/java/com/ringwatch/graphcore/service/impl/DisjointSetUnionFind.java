package com.ringwatch.graphcore.service.impl;

import com.ringwatch.graphcore.service.UnionFind;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Union-by-size + path-compression disjoint-set implementation.
 * <p>
 * Maintains explicit member sets per root (moving the smaller set into the larger set on merge)
 * so {@link #membersOf(Comparable)} is O(1) without scanning all vertices in the graph, while
 * deterministic tie-breaking on {@link Comparable} makes {@code union(a, b)} commutative.
 */
public final class DisjointSetUnionFind<T extends Comparable<? super T>> implements UnionFind<T> {

    private final Map<T, T> parent = new LinkedHashMap<>();
    private final Map<T, Set<T>> membersByRoot = new LinkedHashMap<>();

    @Override
    public boolean add(T element) {
        Objects.requireNonNull(element, "element");
        if (parent.containsKey(element)) {
            return false;
        }
        parent.put(element, element);
        Set<T> singleton = new LinkedHashSet<>();
        singleton.add(element);
        membersByRoot.put(element, singleton);
        return true;
    }

    @Override
    public boolean contains(T element) {
        return parent.containsKey(element);
    }

    @Override
    public T find(T element) {
        Objects.requireNonNull(element, "element");
        if (!parent.containsKey(element)) {
            add(element);
            return element;
        }
        return compress(element);
    }

    private T compress(T element) {
        T root = element;
        while (!root.equals(parent.get(root))) {
            root = parent.get(root);
        }
        T curr = element;
        while (!curr.equals(root)) {
            T next = parent.get(curr);
            parent.put(curr, root);
            curr = next;
        }
        return root;
    }

    @Override
    public T union(T a, T b) {
        T rootA = find(a);
        T rootB = find(b);
        if (rootA.equals(rootB)) {
            return rootA;
        }

        Set<T> setA = membersByRoot.get(rootA);
        Set<T> setB = membersByRoot.get(rootB);

        // Larger component wins; break ties deterministically by natural order so union(a,b) == union(b,a).
        boolean aWins = setA.size() > setB.size()
                || (setA.size() == setB.size() && rootA.compareTo(rootB) <= 0);

        T winner = aWins ? rootA : rootB;
        T loser = aWins ? rootB : rootA;
        Set<T> winnerSet = aWins ? setA : setB;
        Set<T> loserSet = aWins ? setB : setA;

        parent.put(loser, winner);
        winnerSet.addAll(loserSet);
        membersByRoot.remove(loser);
        return winner;
    }

    @Override
    public boolean connected(T a, T b) {
        if (!contains(a) || !contains(b)) {
            return false;
        }
        return find(a).equals(find(b));
    }

    @Override
    public Set<T> membersOf(T element) {
        if (!contains(element)) {
            return Set.of();
        }
        T root = find(element);
        return Collections.unmodifiableSet(membersByRoot.get(root));
    }

    @Override
    public int elementCount() {
        return parent.size();
    }

    @Override
    public int componentCount() {
        return membersByRoot.size();
    }

    @Override
    public Map<T, Set<T>> allComponents() {
        Map<T, Set<T>> copy = new LinkedHashMap<>(membersByRoot.size());
        for (Map.Entry<T, Set<T>> entry : membersByRoot.entrySet()) {
            copy.put(entry.getKey(), Set.copyOf(entry.getValue()));
        }
        return Collections.unmodifiableMap(copy);
    }

    @Override
    public Map<T, T> exportParents() {
        Map<T, T> flattened = new LinkedHashMap<>(parent.size());
        for (T key : parent.keySet()) {
            flattened.put(key, compress(key));
        }
        return Collections.unmodifiableMap(flattened);
    }

    @Override
    public void restoreFromParents(Map<T, T> savedParents) {
        Objects.requireNonNull(savedParents, "savedParents");
        clear();
        parent.putAll(savedParents);
        for (T element : savedParents.keySet()) {
            T root = compress(element);
            membersByRoot.computeIfAbsent(root, k -> new LinkedHashSet<>()).add(element);
        }
    }

    @Override
    public void clear() {
        parent.clear();
        membersByRoot.clear();
    }
}

