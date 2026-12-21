package com.vodianoy.pgvc.environment;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/** Content of pgvc-environments.json. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class EnvironmentsFile {

    /** Workspace tab currently open; missing in files of versions before 1.10.1 = the default workspace. */
    private String activeWorkspaceId;

    /** Workspaces (tabs) with their own remembered active environment. */
    private List<Workspace> workspaces = new ArrayList<>();

    private String activeEnvironmentId;

    private List<Environment> environments = new ArrayList<>();
}
