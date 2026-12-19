package com.ringwatch.graphcore.service;

import com.ringwatch.graphcore.service.impl.DisjointSetUnionFind;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class DisjointSetUnionFindTest {

    @Test
    void tracksComponentsAndMembersInConstantTime() {
        var uf = new DisjointSetUnionFind<String>();
        uf.union("acc_1", "dev_a");
        uf.union("acc_2", "dev_a");
        uf.union("acc_3", "card_x");

        assertThat(uf.connected("acc_1", "acc_2")).isTrue();
        assertThat(uf.connected("acc_1", "acc_3")).isFalse();
        assertThat(uf.componentCount()).isEqualTo(2);
        assertThat(uf.membersOf("acc_1")).containsExactlyInAnyOrder("acc_1", "acc_2", "dev_a");
    }

    @Test
    void unionIsCommutativeOnEqualSizes() {
        var leftFirst = new DisjointSetUnionFind<String>();
        var rightFirst = new DisjointSetUnionFind<String>();

        String r1 = leftFirst.union("a", "b");
        String r2 = rightFirst.union("b", "a");

        assertThat(r1).isEqualTo(r2).isEqualTo("a");
        assertThat(leftFirst.allComponents()).isEqualTo(rightFirst.allComponents());
    }

    @Test
    void exportsAndRestoresParentPointers() {
        var original = new DisjointSetUnionFind<String>();
        original.union("acc_1", "dev_1");
        original.union("acc_2", "dev_1");
        original.add("isolated");

        Map<String, String> exported = original.exportParents();

        var restored = new DisjointSetUnionFind<String>();
        restored.restoreFromParents(exported);

        assertThat(restored.componentCount()).isEqualTo(2);
        assertThat(restored.membersOf("acc_2")).isEqualTo(Set.of("acc_1", "acc_2", "dev_1"));
        assertThat(restored.membersOf("isolated")).isEqualTo(Set.of("isolated"));
    }
}

