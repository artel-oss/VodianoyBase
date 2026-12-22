package com.vodianoy.pgvc.vcs;

/**
 * Links an environment whose schema already exists to the history of another environment (a "baseline"): the target
 * gets the source commits up to {@code commitHash} and its HEAD is set to that commit. No migration SQL is executed.
 *
 * @param commitHash             commit of the source the target schema corresponds to; blank = the newest source commit
 *                               whose snapshot equals the live target schema
 * @param allowSchemaDifferences link even if the live target schema differs from the snapshot of the commit
 *                               (e.g. view text formatted differently by another PostgreSQL major version)
 * @param keepTargetCommits      kept for API compatibility. A diverged target line always stays reachable through
 *                               the merge commit's first parent; unrelated commits of a fast-forward target are
 *                               deleted when this is false.
 */
public record LinkRequest(String sourceEnvironmentId, String targetEnvironmentId, String commitHash,
                          boolean allowSchemaDifferences, boolean keepTargetCommits) {
}
