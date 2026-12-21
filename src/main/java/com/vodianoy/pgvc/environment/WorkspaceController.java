package com.vodianoy.pgvc.environment;

import com.vodianoy.pgvc.common.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Workspace tabs: list, create, rename, delete an empty one, switch the active one. A workspace groups environments
 * of one database / project, isolating the commit graph and all environment pickers from other workspaces.
 */
@RestController
@RequestMapping("/api/workspaces")
@RequiredArgsConstructor
public class WorkspaceController {

    private final EnvironmentManagerService environments;

    @GetMapping
    public List<WorkspaceView> list() {
        return environments.listWorkspaceViews();
    }

    @GetMapping("/active")
    public ResponseEntity<WorkspaceView> active() {
        return environments.getActiveWorkspace()
                .map(w -> ResponseEntity.ok(environments.getWorkspaceView(w.getId())))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping
    public ResponseEntity<WorkspaceView> add(@RequestBody(required = false) WorkspaceRequest request) {
        Workspace saved = environments.addWorkspace(request == null ? null : request.name());
        return ResponseEntity.status(HttpStatus.CREATED).body(environments.getWorkspaceView(saved.getId()));
    }

    @PutMapping("/active")
    public WorkspaceView activate(@RequestBody(required = false) ActivateWorkspaceRequest request) {
        if (request == null || request.workspaceId() == null || request.workspaceId().isBlank()) {
            throw ApiException.badRequest("workspace.idRequired");
        }
        environments.activateWorkspace(request.workspaceId());
        return environments.getWorkspaceView(request.workspaceId());
    }

    @PutMapping("/{id}")
    public WorkspaceView rename(@PathVariable String id, @RequestBody(required = false) WorkspaceRequest request) {
        environments.renameWorkspace(id, request == null ? null : request.name());
        return environments.getWorkspaceView(id);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        environments.deleteWorkspace(id);
        return ResponseEntity.noContent().build();
    }
}
