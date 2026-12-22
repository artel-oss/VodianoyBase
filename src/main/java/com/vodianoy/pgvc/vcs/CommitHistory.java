package com.vodianoy.pgvc.vcs;

import com.vodianoy.pgvc.common.ApiException;
import com.vodianoy.pgvc.storage.CommitRecord;
import com.vodianoy.pgvc.storage.PgVcStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Set;

/** Walks the commit DAG of one environment along first-parent and merge-parent links. */
@Component
@RequiredArgsConstructor
public class CommitHistory {

    private final PgVcStorageService storage;

    /**
     * Commits reachable from {@code toInclusive} and not reachable from {@code fromExclusive}, parents before children.
     * For a linear history this is the same as the old chain {@code from..to}; for a merge history it includes both
     * merged branches. {@code fromExclusive == null} means the whole history of {@code toInclusive}.
     *
     * @throws ApiException CONFLICT when {@code fromExclusive} is not an ancestor of {@code toInclusive}
     */
    public List<CommitRecord> range(String envId, String fromExclusive, String toInclusive) {
        if (toInclusive == null || toInclusive.isBlank()) {
            throw ApiException.badRequest("history.targetRequired");
        }
        if (toInclusive.equals(fromExclusive)) {
            return List.of();
        }
        Set<String> toAncestors = ancestors(envId, toInclusive);
        Set<String> excluded = Set.of();
        if (fromExclusive != null) {
            storage.requireCommit(envId, fromExclusive);
            if (!toAncestors.contains(fromExclusive)) {
                throw ApiException.conflict("history.notAncestor", shortHash(fromExclusive), shortHash(toInclusive), envId);
            }
            excluded = ancestors(envId, fromExclusive);
        }
        Set<String> remaining = new LinkedHashSet<>(toAncestors);
        remaining.removeAll(excluded);
        if (remaining.isEmpty()) {
            return List.of();
        }

        Map<String, CommitRecord> records = new LinkedHashMap<>();
        for (String hash : remaining) {
            records.put(hash, storage.requireCommit(envId, hash));
        }
        Map<String, List<String>> children = new HashMap<>();
        Map<String, Integer> pendingParents = new HashMap<>();
        for (CommitRecord commit : records.values()) {
            int count = 0;
            for (String parent : parents(commit)) {
                if (remaining.contains(parent)) {
                    children.computeIfAbsent(parent, k -> new ArrayList<>()).add(commit.getHash());
                    count++;
                }
            }
            pendingParents.put(commit.getHash(), count);
        }
        Comparator<String> oldestFirst = Comparator
                .comparing((String hash) -> records.get(hash).getCreatedAt(),
                        Comparator.nullsLast(Comparator.<java.time.OffsetDateTime>naturalOrder()))
                .thenComparing(hash -> hash);
        PriorityQueue<String> ready = new PriorityQueue<>(oldestFirst);
        pendingParents.forEach((hash, count) -> {
            if (count == 0) {
                ready.add(hash);
            }
        });
        List<CommitRecord> chain = new ArrayList<>();
        while (!ready.isEmpty()) {
            String hash = ready.poll();
            chain.add(records.get(hash));
            for (String child : children.getOrDefault(hash, List.of())) {
                int left = pendingParents.merge(child, -1, Integer::sum);
                if (left == 0) {
                    ready.add(child);
                }
            }
        }
        if (chain.size() != remaining.size()) {
            throw ApiException.conflict("history.cycle", shortHash(toInclusive));
        }
        return chain;
    }

    /** {@code hash} and all its ancestors (first-parent ancestry first, then merged branches). */
    public Set<String> ancestors(String envId, String hash) {
        Set<String> result = new LinkedHashSet<>();
        if (hash == null || hash.isBlank()) {
            return result;
        }
        Deque<String> stack = new ArrayDeque<>();
        stack.push(hash);
        while (!stack.isEmpty()) {
            String current = stack.pop();
            if (!result.add(current)) {
                continue;
            }
            Optional<CommitRecord> record = storage.findCommit(envId, current);
            if (record.isEmpty()) {
                continue;
            }
            List<String> parents = parents(record.get());
            for (int i = parents.size() - 1; i >= 0; i--) {
                String parent = parents.get(i);
                if (parent != null && !result.contains(parent)) {
                    stack.push(parent);
                }
            }
        }
        return result;
    }

    /** First parent, then the second parent of a merge commit (never duplicates). */
    static List<String> parents(CommitRecord commit) {
        List<String> parents = new ArrayList<>(2);
        if (commit.getParentHash() != null && !commit.getParentHash().isBlank()) {
            parents.add(commit.getParentHash());
        }
        if (commit.getSecondParentHash() != null && !commit.getSecondParentHash().isBlank()
                && !parents.contains(commit.getSecondParentHash())) {
            parents.add(commit.getSecondParentHash());
        }
        return parents;
    }

    static String shortHash(String hash) {
        return hash == null ? "<none>" : hash.substring(0, Math.min(10, hash.length()));
    }
}
