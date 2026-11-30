package ru.universitybooking.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import ru.universitybooking.dto.*;
import ru.universitybooking.graph.GraphSyncService;
import ru.universitybooking.graph.GraphTraversalService;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

@RestController
@RequestMapping("/graph")
@RequiredArgsConstructor
public class GraphController {

    private final GraphSyncService syncService;
    private final GraphTraversalService traversalService;

    @PostMapping("/sync")
    public GraphSyncResult sync() {
        return syncService.syncAll();
    }

    @GetMapping("/cycles")
    public List<CyclePathDto> cycles(@RequestParam(defaultValue = "4") int maxLength) {
        return traversalService.findCycles(maxLength);
    }

    @GetMapping("/betweenness")
    public List<BetweennessDto> betweenness() throws ExecutionException, InterruptedException {
        return traversalService.betweennessCentrality();
    }

    @GetMapping("/profile")
    public ProfileResult profile() throws ExecutionException, InterruptedException {
        return traversalService.profileQuery();
    }

    @PostMapping("/requires")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addRequires(@RequestParam Long fromServiceId, @RequestParam Long toServiceId) throws ExecutionException, InterruptedException {
        traversalService.addRequires(fromServiceId, toServiceId);
    }

    @DeleteMapping("/requires")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeRequires(@RequestParam Long fromServiceId, @RequestParam Long toServiceId)
            throws ExecutionException, InterruptedException {
        traversalService.removeRequires(fromServiceId, toServiceId);
    }

    @PostMapping("/import")
    public ImportResult batchImport(
            @RequestParam(defaultValue = "1000") int vertices,
            @RequestParam(defaultValue = "500") int edges) {
        return traversalService.batchImport(vertices, edges);
    }

    @GetMapping("/compute/pagerank")
    public List<PageRankDto> pageRank(@RequestParam(defaultValue = "10") int iterations)
            throws ExecutionException, InterruptedException {
        return traversalService.computePageRank(iterations);
    }

    @DeleteMapping("/perf")
    public Map<String, Long> cleanupPerf() throws ExecutionException, InterruptedException {
        return Map.of("dropped", traversalService.cleanupPerfVertices());
    }

    @GetMapping("/consistency")
    public Map<String, String> consistencyInfo() {
        return Map.of(
                "storage_backend", "ScyllaDB, 3-node cluster, NetworkTopologyStrategy RF=3",
                "read_consistency", "QUORUM",
                "write_consistency", "QUORUM"
        );
    }
}
