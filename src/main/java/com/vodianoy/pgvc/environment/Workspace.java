package com.vodianoy.pgvc.environment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * A named tab that groups environments of one database / project. The commit graph, change list and all
 * environment pickers show only environments of the active workspace; other workspaces keep their own active
 * environment. Stored in pgvc-environments.json.
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class Workspace {

    /** Stable identifier derived from the name (e.g. "scada"). */
    private String id;

    /** Display name shown on the tab. */
    private String name;

    /** The environment restored when this workspace tab is opened again. */
    private String activeEnvironmentId;
}
