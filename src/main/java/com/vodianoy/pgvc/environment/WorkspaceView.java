package com.vodianoy.pgvc.environment;

/** Workspace as returned by the REST API. */
public record WorkspaceView(String id, String name, boolean active, int environmentCount,
                            String activeEnvironmentId) {

    static WorkspaceView of(Workspace workspace, boolean active, int environmentCount) {
        return new WorkspaceView(workspace.getId(), workspace.getName(), active, environmentCount,
                workspace.getActiveEnvironmentId());
    }
}
